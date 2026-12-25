package com.academy.question;

import com.academy.common.AuditService;
import com.academy.common.JsonUtils;
import com.academy.common.enums.AnswerFormat;
import com.academy.configuration.AppProperties;
import com.academy.question.QuestionCleanupDtos.*;
import com.academy.question.QuestionDtos.ReferenceDto;
import com.fasterxml.jackson.core.type.TypeReference;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Runs persistent cleanup jobs one small batch at a time. Every batch is its own
 * transaction with a checkpoint, so a restart/outage resumes from the last committed
 * batch instead of repeating or duplicating work.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class QuestionCleanupJobProcessor {

    public record SnapshotItem(
            QuestionSimilarityAnalyzer.QuestionText text,
            Long subjectId,
            Long topicId,
            Long subtopicId,
            String slug,
            String publicationStatus,
            boolean frequentlyAsked,
            int completenessScore,
            Instant createdAt
    ) {
    }

    private final QuestionCleanupJobRepository jobRepository;
    private final QuestionCleanupJobItemRepository itemRepository;
    private final QuestionCleanupJobPairRepository pairRepository;
    private final QuestionCleanupJobOperationRepository operationRepository;
    private final QuestionCleanupRunRepository runRepository;
    private final QuestionRepository questionRepository;
    private final QuestionAnswerRepository answerRepository;
    private final FollowUpQuestionRepository followUpRepository;
    private final SubjectRepository subjectRepository;
    private final TopicRepository topicRepository;
    private final QuestionSimilarityAnalyzer similarityAnalyzer;
    private final QuestionTaxonomyClassifier taxonomyClassifier;
    private final AuditService auditService;
    private final JsonUtils json;
    private final AppProperties properties;
    private final Map<Long, QuestionSimilarityAnalyzer.PreparedCorpus> corpusCache = new ConcurrentHashMap<>();

    // ------------------------------------------------------------------
    // Worker-facing batch entry points
    // ------------------------------------------------------------------

    @Transactional
    public boolean processNextBatch(Long jobId, String owner) {
        QuestionCleanupJob job = jobRepository.findById(jobId).orElse(null);
        if (job == null || !Objects.equals(job.getLeaseOwner(), owner)) {
            return false;
        }
        Instant now = Instant.now();
        job.setLeaseUntil(now.plusSeconds(Math.max(1, properties.getCleanup().getLeaseSeconds())));
        job.setUpdatedAt(now);

        if ("INTERRUPTED".equals(job.getStatus()) && job.isAutoResume()) {
            job.setStatus(job.getRunId() != null || job.getApplyPhase() != null ? "APPLYING" : "ANALYZING");
            job.setAutoResume(false);
        }
        if ("QUEUED".equals(job.getStatus())) {
            job.setStatus("ANALYZING");
            if (job.getStartedAt() == null) {
                job.setStartedAt(now);
            }
        }

        if ("ANALYSIS_COMPLETED".equals(job.getStatus())) {
            job.setStatus("READY_TO_APPLY");
            job.setProgressPercent(100);
            jobRepository.save(job);
            return false;
        }
        if ("ANALYZING".equals(job.getStatus())) {
            return processAnalysisBatch(job, now);
        }
        if ("APPLYING".equals(job.getStatus())) {
            return processApplyBatch(job, now);
        }
        jobRepository.save(job);
        return false;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordFailure(Long jobId, String owner, String message) {
        QuestionCleanupJob job = jobRepository.findById(jobId).orElse(null);
        if (job == null) return;
        if (job.getLeaseOwner() != null && !Objects.equals(job.getLeaseOwner(), owner)) {
            return;
        }
        Instant now = Instant.now();
        String safeMessage = safeError(message);
        corpusCache.remove(jobId);
        job.setStatus("FAILED");
        job.setLastError(safeMessage);
        job.setErrorCount(job.getErrorCount() + 1);
        job.setAutoResume(false);
        job.setLeaseOwner(null);
        job.setLeaseUntil(null);
        job.setUpdatedAt(now);
        jobRepository.save(job);
        if (job.getRunId() != null) {
            runRepository.findById(job.getRunId()).ifPresent(run -> {
                run.setStatus("FAILED");
                runRepository.save(run);
            });
        }
        log.warn("Cleanup job {} failed at phase {}; progress is saved for resume", jobId, job.getPhase());
    }

    // ------------------------------------------------------------------
    // Analysis batches
    // ------------------------------------------------------------------

    private boolean processAnalysisBatch(QuestionCleanupJob job, Instant now) {
        String phase = job.getPhase() == null ? "SNAPSHOT" : job.getPhase();
        switch (phase) {
            case "SNAPSHOT" -> snapshotBatch(job, now);
            case "COMPARE" -> compareBatch(job, now);
            case "FINALIZE" -> finalizeAnalysis(job, now);
            default -> {
                job.setStatus("ANALYSIS_COMPLETED");
                job.setPhase("READY");
            }
        }
        jobRepository.save(job);
        return true;
    }

    private void snapshotBatch(QuestionCleanupJob job, Instant now) {
        int batchSize = Math.max(1, job.getBatchSize());
        List<Question> batch = questionRepository.findActiveAfterId(job.getSnapshotCursor(), PageRequest.of(0, batchSize));
        if (batch.isEmpty()) {
            long itemCount = itemRepository.countByJobId(job.getId());
            job.setTotalQuestions((int) itemCount);
            job.setProcessedQuestions((int) itemCount);
            job.setTotalPairs(itemCount < 2 ? 0 : itemCount * (itemCount - 1) / 2);
            job.setPairsScanned(0);
            job.setCompareI(0);
            job.setCompareJ(1);
            job.setPhase(itemCount < 2 ? "FINALIZE" : "COMPARE");
            job.setProgressPercent(itemCount < 2 ? 85 : 30);
            return;
        }

        Map<Long, Map<AnswerFormat, String>> answers = answersByQuestion(batch);
        Map<Long, List<FollowUpQuestion>> followUps = followUpsByQuestion(batch);
        List<QuestionCleanupJobItem> items = new ArrayList<>();
        int position = job.getProcessedQuestions();
        for (Question q : batch) {
            Map<AnswerFormat, String> a = answers.getOrDefault(q.getId(), Map.of());
            List<String> tags = json.stringList(q.getTags());
            QuestionSimilarityAnalyzer.QuestionText text = new QuestionSimilarityAnalyzer.QuestionText(
                    q.getId(), q.getTitle(), a.get(AnswerFormat.QUICK), a.get(AnswerFormat.DETAILED),
                    a.get(AnswerFormat.REAL_WORLD), q.getPracticalExample(), q.getCodeExample(), tags);
            int completeness = completenessScore(q, a, tags, followUps.get(q.getId()));
            SnapshotItem snapshot = new SnapshotItem(text, q.getSubjectId(), q.getTopicId(), q.getSubtopicId(),
                    q.getSlug(), q.getPublicationStatus(), q.isFrequentlyAsked(), completeness, q.getCreatedAt());
            QuestionCleanupJobItem item = new QuestionCleanupJobItem();
            item.setJobId(job.getId());
            item.setQuestionId(q.getId());
            item.setPosition(position++);
            item.setSnapshotJson(json.write(snapshot));
            items.add(item);
        }
        itemRepository.saveAllAndFlush(items);
        job.setSnapshotCursor(batch.get(batch.size() - 1).getId());
        job.setProcessedQuestions(position);
        int total = Math.max(job.getTotalQuestions(), position);
        job.setTotalQuestions(total);
        job.setProgressPercent((int) Math.min(30, Math.round(30.0 * position / Math.max(1, total))));
        job.setUpdatedAt(now);
    }

    private void compareBatch(QuestionCleanupJob job, Instant now) {
        List<QuestionCleanupJobItem> items = itemRepository.findByJobIdOrderByPositionAsc(job.getId());
        if (items.size() < 2) {
            job.setPhase("FINALIZE");
            job.setProgressPercent(85);
            return;
        }
        int n = items.size();
        long totalPairs = (long) n * (n - 1) / 2;
        if (job.getCompareI() >= n - 1) {
            job.setPhase("FINALIZE");
            job.setProgressPercent(85);
            return;
        }
        // Corpus features/IDF are immutable once snapshots are loaded. Cache them for this
        // job so paged checkpoints do not recompute the corpus on every pair batch; after a
        // restart they are rebuilt once and completed pair batches are still not repeated.
        QuestionSimilarityAnalyzer.PreparedCorpus corpus = corpusCache.computeIfAbsent(job.getId(), id -> {
            List<QuestionSimilarityAnalyzer.QuestionText> texts = items.stream()
                    .map(item -> readSnapshot(item).text())
                    .toList();
            return similarityAnalyzer.prepareCorpus(texts);
        });
        int pairBatchSize = Math.max(1, job.getPairBatchSize());
        QuestionSimilarityAnalyzer.PairBatch batch = similarityAnalyzer.compareNext(
                corpus, job.getCompareI(), job.getCompareJ(), pairBatchSize);
        long baseOrder = job.getPairsScanned();
        List<QuestionCleanupJobPair> matches = new ArrayList<>();
        for (int i = 0; i < batch.results().size(); i++) {
            QuestionSimilarityAnalyzer.PairResult pair = batch.results().get(i);
            if (!pair.exact() && !pair.similar()) continue;
            QuestionCleanupJobPair stored = new QuestionCleanupJobPair();
            stored.setJobId(job.getId());
            stored.setPairOrder(baseOrder + i);
            stored.setFirstId(pair.firstId());
            stored.setSecondId(pair.secondId());
            stored.setExact(pair.exact());
            stored.setSimilar(pair.similar());
            stored.setScore(pair.score());
            stored.setReasonsJson(json.write(pair.reasons()));
            matches.add(stored);
        }
        if (!matches.isEmpty()) {
            pairRepository.saveAllAndFlush(matches);
        }
        job.setPairsScanned(job.getPairsScanned() + batch.compared());
        job.setTotalPairs(totalPairs);
        job.setCompareI(batch.nextI());
        job.setCompareJ(batch.nextJ());
        job.setProgressPercent((int) Math.min(84, 30 + Math.round(50.0 * job.getPairsScanned() / Math.max(1, totalPairs))));
        job.setUpdatedAt(now);
        if (batch.done() || job.getPairsScanned() >= totalPairs) {
            job.setPhase("FINALIZE");
            job.setProgressPercent(85);
        }
    }

    private void finalizeAnalysis(QuestionCleanupJob job, Instant now) {
        List<QuestionCleanupJobItem> items = itemRepository.findByJobIdOrderByPositionAsc(job.getId());
        List<QuestionCleanupJobPair> pairs = pairRepository.findByJobIdOrderByPairOrderAsc(job.getId());
        CleanupPreview preview = buildPreview(items, pairs, now);
        job.setPlanJson(json.write(preview));
        job.setFingerprint(preview.fingerprint());
        job.setDuplicateGroupsCount(preview.duplicateGroupsCount());
        job.setDuplicatesToArchive(preview.duplicatesToArchive());
        job.setCategoryCorrectionsCount(preview.recommendedCategoryChangesCount());
        job.setNeedsReviewCount(preview.needsReviewCount());
        job.setTotalQuestions(preview.totalAnalyzed());
        job.setProcessedQuestions(preview.totalAnalyzed());
        job.setPhase("READY");
        job.setStatus("ANALYSIS_COMPLETED");
        job.setAnalysisCompletedAt(now);
        job.setProgressPercent(95);
        job.setUpdatedAt(now);
        corpusCache.remove(job.getId());
    }

    private CleanupPreview buildPreview(List<QuestionCleanupJobItem> itemEntities,
                                        List<QuestionCleanupJobPair> pairEntities, Instant generatedAt) {
        List<SnapshotItem> items = itemEntities.stream().map(this::readSnapshot).toList();
        List<QuestionSimilarityAnalyzer.PairResult> pairs = new ArrayList<>();
        for (QuestionCleanupJobPair stored : pairEntities) {
            List<String> reasons = json.read(stored.getReasonsJson(), new TypeReference<List<String>>() {}, List.of());
            pairs.add(new QuestionSimilarityAnalyzer.PairResult(stored.getFirstId(), stored.getSecondId(),
                    stored.isExact(), stored.isSimilar(), stored.getScore(), 0, 0, 0, 0, reasons));
        }
        List<Subject> subjects = subjectRepository.findAll();
        List<Topic> topics = topicRepository.findAll();
        Map<Long, Subject> subjectById = subjects.stream().collect(Collectors.toMap(Subject::getId, Function.identity()));
        Map<Long, Topic> topicById = topics.stream().collect(Collectors.toMap(Topic::getId, Function.identity()));
        Map<Long, SnapshotItem> itemById = items.stream().collect(Collectors.toMap(i -> i.text().id(), Function.identity()));

        Map<Long, Integer> indexById = new HashMap<>();
        for (int i = 0; i < items.size(); i++) indexById.put(items.get(i).text().id(), i);

        UnionFind uf = new UnionFind(items.size());
        for (QuestionSimilarityAnalyzer.PairResult pair : pairs) {
            if (pair.exact() || pair.similar()) {
                uf.union(indexById.get(pair.firstId()), indexById.get(pair.secondId()));
            }
        }
        Set<Integer> mixedRoots = new HashSet<>();
        for (QuestionSimilarityAnalyzer.PairResult pair : pairs) {
            if (!pair.exact() && pair.similar()) {
                mixedRoots.add(uf.find(indexById.get(pair.firstId())));
            }
        }
        Map<Integer, List<Integer>> clusters = new HashMap<>();
        for (int i = 0; i < items.size(); i++) {
            clusters.computeIfAbsent(uf.find(i), k -> new ArrayList<>()).add(i);
        }

        List<DuplicateGroup> exactGroups = new ArrayList<>();
        List<DuplicateGroup> similarGroups = new ArrayList<>();
        Set<Long> archiveIds = new LinkedHashSet<>();
        for (Map.Entry<Integer, List<Integer>> entry : clusters.entrySet()) {
            if (entry.getValue().size() < 2) continue;
            List<Integer> members = entry.getValue();
            boolean mixed = mixedRoots.contains(entry.getKey());
            SnapshotItem retained = pickRetained(members, items);
            List<SnapshotItem> duplicates = members.stream().map(items::get)
                    .filter(item -> !item.text().id().equals(retained.text().id()))
                    .sorted(Comparator.comparing(item -> item.text().id()))
                    .toList();
            duplicates.forEach(item -> archiveIds.add(item.text().id()));

            double maxScore = 0.0;
            LinkedHashSet<String> reasons = new LinkedHashSet<>();
            for (QuestionSimilarityAnalyzer.PairResult pair : pairs) {
                boolean firstInside = members.stream().anyMatch(i -> items.get(i).text().id().equals(pair.firstId()));
                boolean secondInside = members.stream().anyMatch(i -> items.get(i).text().id().equals(pair.secondId()));
                if (!firstInside || !secondInside) continue;
                boolean relevant = mixed ? pair.similar() : pair.exact();
                if (!relevant) continue;
                maxScore = Math.max(maxScore, pair.score());
                reasons.addAll(pair.reasons());
            }
            if (reasons.isEmpty()) reasons.add(mixed ? "Similar title and answer content" : "Exact normalized match");
            String type = mixed ? "SIMILAR" : "EXACT";
            DuplicateGroup group = new DuplicateGroup(
                    type.toLowerCase(Locale.ROOT) + "-" + retained.text().id(),
                    type,
                    toRef(retained, subjectById, topicById),
                    duplicates.stream().map(item -> toRef(item, subjectById, topicById)).toList(),
                    round(maxScore),
                    List.copyOf(reasons)
            );
            if (mixed) similarGroups.add(group);
            else exactGroups.add(group);
        }
        exactGroups.sort(Comparator.comparing(g -> g.retained().id()));
        similarGroups.sort(Comparator.comparing(g -> g.retained().id()));

        List<CategoryChange> recommendedChanges = new ArrayList<>();
        List<NeedReview> needsReviewRaw = new ArrayList<>();
        for (SnapshotItem item : items) {
            if (archiveIds.contains(item.text().id())) continue;
            QuestionSimilarityAnalyzer.QuestionText text = item.text();
            QuestionTaxonomyClassifier.Classification classification = taxonomyClassifier.classify(
                    text.title(), text.quick(), text.detailed(), text.realWorld(),
                    text.practicalExample(), text.codeExample(), text.tags(), subjects, topics);
            if (classification.confident()) {
                boolean mismatch = !Objects.equals(item.subjectId(), classification.subjectId())
                        || !Objects.equals(item.topicId(), classification.topicId());
                if (!mismatch) continue;
                Subject currentSubject = subjectById.get(item.subjectId());
                Topic currentTopic = topicById.get(item.topicId());
                recommendedChanges.add(new CategoryChange(item.text().id(), item.text().title(),
                        item.subjectId(), currentSubject == null ? null : currentSubject.getSlug(),
                        currentSubject == null ? null : currentSubject.getTitle(),
                        item.topicId(), currentTopic == null ? null : currentTopic.getSlug(),
                        currentTopic == null ? null : currentTopic.getTitle(),
                        item.subtopicId(),
                        classification.subjectId(), classification.subjectSlug(), classification.subjectTitle(),
                        classification.topicId(), classification.topicSlug(), classification.topicTitle(),
                        classification.confidence(), classification.reason(), classification.evidence()));
            } else {
                Subject suggestedSubject = subjectById.get(classification.subjectId());
                Topic suggestedTopic = classification.topicId() == null ? null : topicById.get(classification.topicId());
                Subject currentSubject = subjectById.get(item.subjectId());
                Topic currentTopic = topicById.get(item.topicId());
                needsReviewRaw.add(new NeedReview(item.text().id(), item.text().title(), currentSubject, currentTopic,
                        suggestedSubject, suggestedTopic, classification));
            }
        }
        recommendedChanges.sort(Comparator.comparing(CategoryChange::questionId));
        needsReviewRaw.sort(Comparator.comparing(NeedReview::questionId));
        List<NeedsReviewItem> needsReview = needsReviewRaw.stream().map(n -> new NeedsReviewItem(
                n.questionId(), n.title(),
                n.currentSubject() == null ? null : n.currentSubject().getId(),
                n.currentSubject() == null ? null : n.currentSubject().getTitle(),
                n.currentTopic() == null ? null : n.currentTopic().getId(),
                n.currentTopic() == null ? null : n.currentTopic().getTitle(),
                n.suggestedSubject() == null ? null : n.suggestedSubject().getId(),
                n.suggestedSubject() == null ? null : n.suggestedSubject().getTitle(),
                n.suggestedTopic() == null ? null : n.suggestedTopic().getId(),
                n.suggestedTopic() == null ? null : n.suggestedTopic().getTitle(),
                n.classification().confidence(), n.classification().reason(), n.classification().evidence()
        )).toList();

        int exactToArchive = exactGroups.stream().mapToInt(g -> g.duplicates().size()).sum();
        int similarToArchive = similarGroups.stream().mapToInt(g -> g.duplicates().size()).sum();
        String fingerprint = fingerprint(exactGroups, similarGroups, recommendedChanges);
        boolean alreadyClean = exactToArchive + similarToArchive == 0 && recommendedChanges.isEmpty();
        int duplicateGroups = exactGroups.size() + similarGroups.size();
        return new CleanupPreview(generatedAt, items.size(), duplicateGroups,
                exactToArchive + similarToArchive, exactGroups.size(), exactToArchive,
                similarGroups.size(), similarToArchive,
                recommendedChanges.size(), recommendedChanges.size(), needsReview.size(),
                exactGroups, similarGroups, recommendedChanges, recommendedChanges, needsReview,
                fingerprint, alreadyClean);
    }

    private record NeedReview(Long questionId, String title, Subject currentSubject, Topic currentTopic,
                              Subject suggestedSubject, Topic suggestedTopic,
                              QuestionTaxonomyClassifier.Classification classification) {
    }

    private SnapshotItem pickRetained(List<Integer> members, List<SnapshotItem> items) {
        return members.stream().map(items::get)
                .sorted(Comparator
                        .comparingInt(SnapshotItem::completenessScore).reversed()
                        .thenComparing(item -> item.text().id()))
                .findFirst().orElseThrow();
    }

    private QuestionRef toRef(SnapshotItem item, Map<Long, Subject> subjectById, Map<Long, Topic> topicById) {
        Subject s = subjectById.get(item.subjectId());
        Topic t = topicById.get(item.topicId());
        QuestionSimilarityAnalyzer.QuestionText text = item.text();
        return new QuestionRef(text.id(), item.slug(), text.title(), item.subjectId(),
                s == null ? null : s.getSlug(), s == null ? null : s.getTitle(),
                item.topicId(), t == null ? null : t.getSlug(), t == null ? null : t.getTitle(),
                item.subtopicId(), item.publicationStatus(), item.frequentlyAsked(), item.completenessScore(),
                false, null, item.createdAt());
    }

    private SnapshotItem readSnapshot(QuestionCleanupJobItem item) {
        SnapshotItem snapshot = json.read(item.getSnapshotJson(), new TypeReference<SnapshotItem>() {}, null);
        if (snapshot == null) {
            throw new IllegalStateException("Unable to read persisted cleanup snapshot for question #" + item.getQuestionId());
        }
        return snapshot;
    }

    private Map<Long, Map<AnswerFormat, String>> answersByQuestion(List<Question> active) {
        if (active.isEmpty()) return Map.of();
        List<Long> ids = active.stream().map(Question::getId).toList();
        Map<Long, Map<AnswerFormat, String>> result = new HashMap<>();
        for (QuestionAnswer answer : answerRepository.findByQuestionIdIn(ids)) {
            result.computeIfAbsent(answer.getQuestionId(), k -> new EnumMap<>(AnswerFormat.class))
                    .put(answer.getAnswerFormat(), answer.getContent());
        }
        return result;
    }

    private Map<Long, List<FollowUpQuestion>> followUpsByQuestion(List<Question> active) {
        if (active.isEmpty()) return Map.of();
        List<Long> ids = active.stream().map(Question::getId).toList();
        Map<Long, List<FollowUpQuestion>> result = new HashMap<>();
        for (FollowUpQuestion followUp : followUpRepository.findByQuestionIdInOrderBySortOrderAsc(ids)) {
            result.computeIfAbsent(followUp.getQuestionId(), k -> new ArrayList<>()).add(followUp);
        }
        return result;
    }

    private int completenessScore(Question q, Map<AnswerFormat, String> answers, List<String> tags,
                                  List<FollowUpQuestion> followUps) {
        int score = 0;
        score += Math.min(1200, length(answers.get(AnswerFormat.QUICK)));
        score += Math.min(4000, length(answers.get(AnswerFormat.DETAILED)));
        score += Math.min(2500, length(answers.get(AnswerFormat.REAL_WORLD)));
        score += Math.min(1200, length(q.getPracticalExample()));
        score += Math.min(2500, length(q.getCodeExample()));
        score += Math.min(1000, length(q.getCommonMistakes()));
        score += Math.min(1000, length(q.getInterviewerExpectations()));
        score += Math.min(tags.size(), 15) * 20;
        List<ReferenceDto> references = json.read(q.getReferencesJson(),
                new TypeReference<List<ReferenceDto>>() {}, List.of());
        score += Math.min(references.size(), 5) * 40;
        score += Math.min(followUps == null ? 0 : followUps.size(), 5) * 40;
        if (q.getCodeExample() != null && !q.getCodeExample().isBlank()) score += 60;
        if (q.isFrequentlyAsked()) score += 30;
        if (q.getJavaVersion() != null && !q.getJavaVersion().isBlank()) score += 5;
        if (q.getSpringVersion() != null && !q.getSpringVersion().isBlank()) score += 5;
        if ("PUBLISHED".equals(q.getPublicationStatus())) score += 1000;
        return score;
    }

    // ------------------------------------------------------------------
    // Apply batches (idempotent operation checkpoints)
    // ------------------------------------------------------------------

    private boolean processApplyBatch(QuestionCleanupJob job, Instant now) {
        QuestionCleanupRun run = job.getRunId() == null ? null
                : runRepository.findById(job.getRunId()).orElse(null);
        if (run == null) {
            throw new IllegalStateException("Cleanup job #" + job.getId() + " has no cleanup run to apply");
        }
        if (!"APPLYING".equals(run.getStatus())) {
            run.setStatus("APPLYING");
            runRepository.save(run);
        }
        String phase = job.getApplyPhase();
        if (phase == null) {
            phase = operationRepository.countByJobIdAndOpType(job.getId(), "ARCHIVE") > 0 ? "ARCHIVE"
                    : operationRepository.countByJobIdAndOpType(job.getId(), "CATEGORY") > 0 ? "CATEGORY" : "FINALIZE";
            job.setApplyPhase(phase);
        }
        switch (phase) {
            case "ARCHIVE" -> applyArchiveBatch(job, run, now);
            case "CATEGORY" -> applyCategoryBatch(job, run, now);
            case "FINALIZE" -> finalizeApply(job, run, now);
            default -> finalizeApply(job, run, now);
        }
        jobRepository.save(job);
        return !"COMPLETED".equals(job.getStatus());
    }

    private void applyArchiveBatch(QuestionCleanupJob job, QuestionCleanupRun run, Instant now) {
        int batchSize = Math.max(1, job.getBatchSize());
        List<QuestionCleanupJobOperation> pending = operationRepository
                .findByJobIdAndStatusAndOpTypeOrderByOpIndexAsc(job.getId(), "PENDING", "ARCHIVE", PageRequest.of(0, batchSize));
        if (pending.isEmpty()) {
            job.setApplyPhase(operationRepository.countByJobIdAndOpType(job.getId(), "CATEGORY") > 0
                    ? "CATEGORY" : "FINALIZE");
            return;
        }
        int done = 0;
        for (QuestionCleanupJobOperation op : pending) {
            AppliedArchive archive = json.read(op.getPayloadJson(), new TypeReference<AppliedArchive>() {}, null);
            Question q = archive == null ? null : questionRepository.findById(op.getQuestionId()).orElse(null);
            if (q == null) {
                op.setStatus("SKIPPED");
            } else if (q.isArchived()) {
                op.setStatus(Objects.equals(q.getArchivedByRunId(), run.getId()) ? "DONE" : "SKIPPED");
                if ("DONE".equals(op.getStatus())) done++;
            } else {
                q.setArchivedAt(now);
                q.setArchivedBy(job.getCreatedBy());
                q.setArchivedByRunId(run.getId());
                q.setArchiveReason(limit("Duplicate of question #" + archive.retainedQuestionId()
                        + " retained by cleanup run #" + run.getId(), 120));
                q.setUpdatedAt(now);
                questionRepository.save(q);
                auditService.record(job.getCreatedBy(), "QUESTION_ARCHIVED", "QUESTION", q.getId(),
                        "duplicateOf=" + archive.retainedQuestionId() + ", runId=" + run.getId()
                                + ", type=" + archive.groupType() + ", score=" + archive.score());
                op.setStatus("DONE");
                done++;
            }
            op.setProcessedAt(now);
        }
        operationRepository.saveAllAndFlush(pending);
        job.setApplyProcessed(job.getApplyProcessed() + pending.size());
        job.setArchivedAppliedCount(job.getArchivedAppliedCount() + done);
        updateApplyProgress(job);
        syncRun(job, run, now);
    }

    private void applyCategoryBatch(QuestionCleanupJob job, QuestionCleanupRun run, Instant now) {
        int batchSize = Math.max(1, job.getBatchSize());
        List<QuestionCleanupJobOperation> pending = operationRepository
                .findByJobIdAndStatusAndOpTypeOrderByOpIndexAsc(job.getId(), "PENDING", "CATEGORY", PageRequest.of(0, batchSize));
        if (pending.isEmpty()) {
            job.setApplyPhase("FINALIZE");
            return;
        }
        int done = 0;
        for (QuestionCleanupJobOperation op : pending) {
            CategoryChange change = json.read(op.getPayloadJson(), new TypeReference<CategoryChange>() {}, null);
            Question q = change == null ? null : questionRepository.findById(op.getQuestionId()).orElse(null);
            if (q == null || q.isArchived()) {
                op.setStatus("SKIPPED");
            } else if (!Objects.equals(q.getSubjectId(), change.currentSubjectId())
                    || !Objects.equals(q.getTopicId(), change.currentTopicId())) {
                op.setStatus("SKIPPED");
            } else {
                q.setSubjectId(change.recommendedSubjectId());
                q.setTopicId(change.recommendedTopicId());
                q.setSubtopicId(null);
                q.setUpdatedAt(now);
                questionRepository.save(q);
                auditService.record(job.getCreatedBy(), "QUESTION_CLEANUP_CATEGORY_UPDATED", "QUESTION", q.getId(),
                        "from=" + change.currentSubjectSlug() + "/" + change.currentTopicSlug()
                                + ", to=" + change.recommendedSubjectSlug() + "/" + change.recommendedTopicSlug()
                                + ", confidence=" + change.confidence() + ", runId=" + run.getId());
                op.setStatus("DONE");
                done++;
            }
            op.setProcessedAt(now);
        }
        operationRepository.saveAllAndFlush(pending);
        job.setApplyProcessed(job.getApplyProcessed() + pending.size());
        job.setCategoryChangesAppliedCount(job.getCategoryChangesAppliedCount() + done);
        updateApplyProgress(job);
        syncRun(job, run, now);
    }

    private void updateApplyProgress(QuestionCleanupJob job) {
        int total = Math.max(0, job.getApplyTotal());
        job.setProgressPercent(total == 0 ? 100
                : (int) Math.min(99, Math.round(100.0 * job.getApplyProcessed() / total)));
    }

    private void syncRun(QuestionCleanupJob job, QuestionCleanupRun run, Instant now) {
        List<QuestionCleanupJobOperation> all = operationRepository.findByJobIdOrderByOpIndexAsc(job.getId());
        List<AppliedArchive> archived = new ArrayList<>();
        List<CategoryChange> categories = new ArrayList<>();
        for (QuestionCleanupJobOperation op : all) {
            if (!"DONE".equals(op.getStatus())) continue;
            if ("ARCHIVE".equals(op.getOpType())) {
                AppliedArchive archive = json.read(op.getPayloadJson(), new TypeReference<AppliedArchive>() {}, null);
                if (archive != null) archived.add(archive);
            } else if ("CATEGORY".equals(op.getOpType())) {
                CategoryChange change = json.read(op.getPayloadJson(), new TypeReference<CategoryChange>() {}, null);
                if (change != null) categories.add(change);
            }
        }
        AppliedChanges changes = new AppliedChanges(archived, categories);
        run.setChangesJson(json.write(changes));
        run.setArchivedCount(archived.size());
        run.setCategoryChangeCount(categories.size());
        run.setStatus("APPLYING");
        run.setUpdatedAt(now);
        runRepository.save(run);
    }

    private void finalizeApply(QuestionCleanupJob job, QuestionCleanupRun run, Instant now) {
        syncRun(job, run, now);
        run.setStatus("APPLIED");
        run.setUpdatedAt(now);
        runRepository.save(run);

        job.setStatus("COMPLETED");
        job.setPhase("DONE");
        job.setApplyPhase("DONE");
        job.setCompletedAt(now);
        job.setProgressPercent(100);
        job.setAutoResume(false);
        job.setLeaseOwner(null);
        job.setLeaseUntil(null);
        job.setUpdatedAt(now);
        corpusCache.remove(job.getId());
        int archived = run.getArchivedCount();
        int categoryChanges = run.getCategoryChangeCount();
        String message = "Archived " + archived + " duplicate question" + (archived == 1 ? "" : "s")
                + " (retained the most complete/useful copy in each group) and updated "
                + categoryChanges + " categor" + (categoryChanges == 1 ? "y" : "ies")
                + ". Archived questions and category changes can be restored or reversed."
                + (job.getNeedsReviewCount() > 0
                ? " " + job.getNeedsReviewCount() + " question" + (job.getNeedsReviewCount() == 1 ? "" : "s")
                + " still need manual review because classification confidence was low." : "");
        job.setResultMessage(message);
        auditService.record(job.getCreatedBy(), "QUESTION_CLEANUP_APPLIED", "QUESTION_CLEANUP_RUN", run.getId(),
                "archived=" + archived + ", categoryChanges=" + categoryChanges
                        + ", needsReview=" + job.getNeedsReviewCount() + ", fingerprint=" + job.getFingerprint());
    }

    // ------------------------------------------------------------------
    // Helpers
    // ------------------------------------------------------------------

    private static String safeError(String message) {
        if (message == null || message.isBlank()) {
            return "Cleanup job was interrupted by a temporary error. Saved progress can be resumed.";
        }
        String value = message.replaceAll(
                "(?i)(password|passwd|pwd|token|secret|api[_-]?key|authorization)([\"']?\\s*[=:]\\s*[\"']?)(?:Bearer\\s+)?\\S+",
                "$1$2***");
        value = value.replaceAll("(?i)jdbc:[^\\s\"']+", "jdbc:***");
        value = value.replaceAll("(?i)(postgres(?:ql)?|https?)://[^\\s\"']+", "$1://***");
        value = value.replaceAll("\\s+", " ").trim();
        if (value.length() > 500) value = value.substring(0, 500);
        return value;
    }

    private static String limit(String value, int max) {
        if (value == null) return null;
        return value.length() <= max ? value : value.substring(0, max);
    }

    private static int length(String value) {
        return value == null ? 0 : value.length();
    }

    private static double round(double value) {
        return Math.round(value * 1000.0) / 1000.0;
    }

    private static String fingerprint(List<DuplicateGroup> exactGroups, List<DuplicateGroup> similarGroups,
                                      List<CategoryChange> changes) {
        List<String> parts = new ArrayList<>();
        List<DuplicateGroup> groups = new ArrayList<>(exactGroups);
        groups.addAll(similarGroups);
        groups.sort(Comparator.comparing(g -> g.retained().id()));
        for (DuplicateGroup g : groups) {
            String dupIds = g.duplicates().stream().map(q -> String.valueOf(q.id()))
                    .sorted().collect(Collectors.joining(","));
            parts.add("G|" + g.type() + "|" + g.retained().id() + "|" + dupIds);
        }
        changes.stream().sorted(Comparator.comparing(CategoryChange::questionId)).forEach(c ->
                parts.add("C|" + c.questionId() + "|" + c.currentSubjectId() + "|" + c.currentTopicId()
                        + "|" + c.recommendedSubjectId() + "|" + c.recommendedTopicId()));
        return sha256(String.join("\n", parts));
    }

    private static String sha256(String value) {
        try {
            java.security.MessageDigest digest = java.security.MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(value.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            StringBuilder builder = new StringBuilder();
            for (byte b : hash) builder.append(String.format("%02x", b));
            return builder.toString();
        } catch (Exception ex) {
            return Integer.toHexString(value.hashCode());
        }
    }

    private static final class UnionFind {
        private final int[] parent;
        private final int[] rank;

        private UnionFind(int size) {
            this.parent = new int[size];
            this.rank = new int[size];
            for (int i = 0; i < size; i++) parent[i] = i;
        }

        private int find(int x) {
            if (parent[x] != x) parent[x] = find(parent[x]);
            return parent[x];
        }

        private void union(int a, int b) {
            int ra = find(a);
            int rb = find(b);
            if (ra == rb) return;
            if (rank[ra] < rank[rb]) {
                parent[ra] = rb;
            } else if (rank[ra] > rank[rb]) {
                parent[rb] = ra;
            } else {
                parent[rb] = ra;
                rank[ra]++;
            }
        }
    }
}
