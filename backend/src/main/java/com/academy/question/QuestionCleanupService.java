package com.academy.question;

import com.academy.common.ApiException;
import com.academy.common.AuditLog;
import com.academy.common.AuditLogRepository;
import com.academy.common.AuditService;
import com.academy.common.JsonUtils;
import com.academy.common.PageResponse;
import com.academy.common.enums.AnswerFormat;
import com.academy.question.QuestionCleanupDtos.*;
import com.academy.question.QuestionDtos.ReferenceDto;
import com.fasterxml.jackson.core.type.TypeReference;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Deterministic question-bank cleanup. No AI or external services are used.
 * A preview is read-only; apply archives duplicate questions (never deletes them),
 * updates only confident category recommendations, records every change in the
 * audit log, and can be reversed or restored later.
 */
@Service
public class QuestionCleanupService {

    public static final String CLEANUP_AUDIT_PREFIX = "QUESTION_CLEANUP";

    private static final List<String> CLEANUP_AUDIT_ACTIONS = List.of(
            "QUESTION_ARCHIVED",
            "QUESTION_CLEANUP_CATEGORY_UPDATED",
            "QUESTION_CLEANUP_APPLIED",
            "QUESTION_CLEANUP_REVERSED",
            "QUESTION_CLEANUP_RESTORED",
            "QUESTION_CLEANUP_CATEGORY_REVERTED",
            "QUESTION_RESTORED"
    );

    private final QuestionRepository questionRepository;
    private final QuestionAnswerRepository answerRepository;
    private final FollowUpQuestionRepository followUpRepository;
    private final SubjectRepository subjectRepository;
    private final TopicRepository topicRepository;
    private final QuestionSimilarityAnalyzer similarityAnalyzer;
    private final QuestionTaxonomyClassifier taxonomyClassifier;
    private final QuestionCleanupRunRepository runRepository;
    private final AuditService auditService;
    private final AuditLogRepository auditLogRepository;
    private final JsonUtils json;

    public QuestionCleanupService(QuestionRepository questionRepository,
                                  QuestionAnswerRepository answerRepository,
                                  FollowUpQuestionRepository followUpRepository,
                                  SubjectRepository subjectRepository,
                                  TopicRepository topicRepository,
                                  QuestionSimilarityAnalyzer similarityAnalyzer,
                                  QuestionTaxonomyClassifier taxonomyClassifier,
                                  QuestionCleanupRunRepository runRepository,
                                  AuditService auditService,
                                  AuditLogRepository auditLogRepository,
                                  JsonUtils json) {
        this.questionRepository = questionRepository;
        this.answerRepository = answerRepository;
        this.followUpRepository = followUpRepository;
        this.subjectRepository = subjectRepository;
        this.topicRepository = topicRepository;
        this.similarityAnalyzer = similarityAnalyzer;
        this.taxonomyClassifier = taxonomyClassifier;
        this.runRepository = runRepository;
        this.auditService = auditService;
        this.auditLogRepository = auditLogRepository;
        this.json = json;
    }

    // ------------------------------------------------------------------
    // Preview
    // ------------------------------------------------------------------

    @Transactional(readOnly = true)
    public CleanupPreview preview() {
        return analyze().preview();
    }

    private record Analysis(CleanupPreview preview) {
    }

    private Analysis analyze() {
        List<Question> active = questionRepository.findAll().stream()
                .filter(q -> !q.isArchived())
                .sorted(Comparator.comparing(Question::getId))
                .toList();
        List<Subject> subjects = subjectRepository.findAll();
        List<Topic> topics = topicRepository.findAll();
        Map<Long, Subject> subjectById = subjects.stream().collect(Collectors.toMap(Subject::getId, Function.identity()));
        Map<Long, Topic> topicById = topics.stream().collect(Collectors.toMap(Topic::getId, Function.identity()));
        Map<Long, Map<AnswerFormat, String>> answersByQuestion = answersByQuestion(active);
        Map<Long, List<FollowUpQuestion>> followUpsByQuestion = followUpsByQuestion(active);
        Map<Long, Integer> completeness = new HashMap<>();
        Map<Long, Question> questionById = active.stream().collect(Collectors.toMap(Question::getId, Function.identity()));

        List<QuestionSimilarityAnalyzer.QuestionText> texts = new ArrayList<>();
        for (Question q : active) {
            Map<AnswerFormat, String> a = answersByQuestion.getOrDefault(q.getId(), Map.of());
            List<String> tags = json.stringList(q.getTags());
            texts.add(new QuestionSimilarityAnalyzer.QuestionText(q.getId(), q.getTitle(),
                    a.get(AnswerFormat.QUICK), a.get(AnswerFormat.DETAILED), a.get(AnswerFormat.REAL_WORLD),
                    q.getPracticalExample(), q.getCodeExample(), tags));
            completeness.put(q.getId(), completenessScore(q, a, tags, followUpsByQuestion.get(q.getId())));
        }

        List<QuestionSimilarityAnalyzer.PairResult> pairs = similarityAnalyzer.compareAll(texts);
        Map<Long, Integer> indexById = new HashMap<>();
        for (int i = 0; i < active.size(); i++) indexById.put(active.get(i).getId(), i);

        UnionFind uf = new UnionFind(active.size());
        for (QuestionSimilarityAnalyzer.PairResult pair : pairs) {
            if (pair.exact() || pair.similar()) {
                uf.union(indexById.get(pair.firstId()), indexById.get(pair.secondId()));
            }
        }
        // Track clusters that contain at least one non-exact near-duplicate link.
        Set<Integer> mixedRoots = new HashSet<>();
        for (QuestionSimilarityAnalyzer.PairResult pair : pairs) {
            if (!pair.exact() && pair.similar()) {
                mixedRoots.add(uf.find(indexById.get(pair.firstId())));
            }
        }

        Map<Integer, List<Integer>> clusters = new HashMap<>();
        for (int i = 0; i < active.size(); i++) {
            clusters.computeIfAbsent(uf.find(i), k -> new ArrayList<>()).add(i);
        }

        List<DuplicateGroup> exactGroups = new ArrayList<>();
        List<DuplicateGroup> similarGroups = new ArrayList<>();
        Set<Long> archiveIds = new LinkedHashSet<>();
        for (Map.Entry<Integer, List<Integer>> entry : clusters.entrySet()) {
            if (entry.getValue().size() < 2) continue;
            List<Integer> members = entry.getValue();
            boolean mixed = mixedRoots.contains(entry.getKey());
            Question retained = pickRetained(members, active, completeness);
            List<Question> duplicates = members.stream().map(active::get)
                    .filter(q -> !q.getId().equals(retained.getId()))
                    .sorted(Comparator.comparing(Question::getId))
                    .toList();
            duplicates.forEach(q -> archiveIds.add(q.getId()));

            double maxScore = 0.0;
            LinkedHashSet<String> reasons = new LinkedHashSet<>();
            for (QuestionSimilarityAnalyzer.PairResult pair : pairs) {
                boolean inside = members.stream().anyMatch(i -> active.get(i).getId().equals(pair.firstId()))
                        && members.stream().anyMatch(i -> active.get(i).getId().equals(pair.secondId()));
                if (!inside) continue;
                boolean relevant = mixed ? pair.similar() : pair.exact();
                if (!relevant) continue;
                maxScore = Math.max(maxScore, pair.score());
                reasons.addAll(pair.reasons());
            }
            if (reasons.isEmpty()) reasons.add(mixed ? "Similar title and answer content" : "Exact normalized match");
            String type = mixed ? "SIMILAR" : "EXACT";
            DuplicateGroup group = new DuplicateGroup(
                    type.toLowerCase(Locale.ROOT) + "-" + retained.getId(),
                    type,
                    toRef(retained, subjectById, topicById, completeness.getOrDefault(retained.getId(), 0)),
                    duplicates.stream().map(q -> toRef(q, subjectById, topicById,
                            completeness.getOrDefault(q.getId(), 0))).toList(),
                    round(maxScore),
                    List.copyOf(reasons)
            );
            if (mixed) similarGroups.add(group);
            else exactGroups.add(group);
        }
        exactGroups.sort(Comparator.comparing(g -> g.retained().id()));
        similarGroups.sort(Comparator.comparing(g -> g.retained().id()));

        // Category analysis runs on questions that will remain active after duplicate archiving.
        List<CategoryChange> recommendedChanges = new ArrayList<>();
        List<NeedReview> needsReviewRaw = new ArrayList<>();
        for (Question q : active) {
            if (archiveIds.contains(q.getId())) continue;
            Map<AnswerFormat, String> a = answersByQuestion.getOrDefault(q.getId(), Map.of());
            QuestionTaxonomyClassifier.Classification classification = taxonomyClassifier.classify(
                    q.getTitle(), a.get(AnswerFormat.QUICK), a.get(AnswerFormat.DETAILED),
                    a.get(AnswerFormat.REAL_WORLD), q.getPracticalExample(), q.getCodeExample(),
                    json.stringList(q.getTags()), subjects, topics);
            if (classification.confident()) {
                boolean mismatch = !Objects.equals(q.getSubjectId(), classification.subjectId())
                        || !Objects.equals(q.getTopicId(), classification.topicId());
                if (!mismatch) continue;
                Subject currentSubject = subjectById.get(q.getSubjectId());
                Topic currentTopic = topicById.get(q.getTopicId());
                recommendedChanges.add(new CategoryChange(q.getId(), q.getTitle(),
                        q.getSubjectId(), currentSubject == null ? null : currentSubject.getSlug(),
                        currentSubject == null ? null : currentSubject.getTitle(),
                        q.getTopicId(), currentTopic == null ? null : currentTopic.getSlug(),
                        currentTopic == null ? null : currentTopic.getTitle(),
                        q.getSubtopicId(),
                        classification.subjectId(), classification.subjectSlug(), classification.subjectTitle(),
                        classification.topicId(), classification.topicSlug(), classification.topicTitle(),
                        classification.confidence(), classification.reason(), classification.evidence()));
            } else {
                Subject suggestedSubject = subjectById.get(classification.subjectId());
                Topic suggestedTopic = classification.topicId() == null ? null : topicById.get(classification.topicId());
                Subject currentSubject = subjectById.get(q.getSubjectId());
                Topic currentTopic = topicById.get(q.getTopicId());
                needsReviewRaw.add(new NeedReview(q.getId(), q.getTitle(), currentSubject, currentTopic,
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

        CleanupPreview preview = new CleanupPreview(Instant.now(), active.size(), duplicateGroups,
                exactToArchive + similarToArchive, exactGroups.size(), exactToArchive,
                similarGroups.size(), similarToArchive,
                recommendedChanges.size(), recommendedChanges.size(), needsReview.size(),
                exactGroups, similarGroups, recommendedChanges, recommendedChanges, needsReview,
                fingerprint, alreadyClean);
        return new Analysis(preview);
    }

    private record NeedReview(Long questionId, String title, Subject currentSubject, Topic currentTopic,
                              Subject suggestedSubject, Topic suggestedTopic,
                              QuestionTaxonomyClassifier.Classification classification) {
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
        // Prefer keeping the publicly useful question over an unapproved duplicate draft.
        if ("PUBLISHED".equals(q.getPublicationStatus())) score += 1000;
        return score;
    }

    private Question pickRetained(List<Integer> members, List<Question> active, Map<Long, Integer> completeness) {
        return members.stream().map(active::get)
                .sorted(Comparator
                        .comparingInt((Question q) -> completeness.getOrDefault(q.getId(), 0)).reversed()
                        .thenComparing(Question::getId))
                .findFirst().orElseThrow();
    }

    private QuestionRef toRef(Question q, Map<Long, Subject> subjectById, Map<Long, Topic> topicById, int completeness) {
        Subject s = subjectById.get(q.getSubjectId());
        Topic t = topicById.get(q.getTopicId());
        return new QuestionRef(q.getId(), q.getSlug(), q.getTitle(), q.getSubjectId(),
                s == null ? null : s.getSlug(), s == null ? null : s.getTitle(),
                q.getTopicId(), t == null ? null : t.getSlug(), t == null ? null : t.getTitle(),
                q.getSubtopicId(), q.getPublicationStatus(), q.isFrequentlyAsked(), completeness,
                q.isArchived(), q.getArchivedAt(), q.getCreatedAt());
    }

    private QuestionRef toRef(Question q) {
        Map<Long, Subject> subjects = subjectRepository.findAll().stream()
                .collect(Collectors.toMap(Subject::getId, Function.identity()));
        Map<Long, Topic> topics = topicRepository.findAll().stream()
                .collect(Collectors.toMap(Topic::getId, Function.identity()));
        return toRef(q, subjects, topics, 0);
    }

    // ------------------------------------------------------------------
    // Apply (preview -> confirm)
    // ------------------------------------------------------------------

    @Transactional
    public CleanupApplyResult apply(Long adminId, String fingerprint) {
        if (fingerprint == null || fingerprint.isBlank()) {
            throw ApiException.badRequest("CLEANUP_FINGERPRINT_REQUIRED",
                    "Generate a cleanup preview first and send its fingerprint to confirm the plan.");
        }
        Analysis analysis = analyze();
        CleanupPreview preview = analysis.preview();
        if (!fingerprint.equals(preview.fingerprint())) {
            throw ApiException.conflict("CLEANUP_PLAN_CHANGED",
                    "The question bank changed after this preview was generated. Refresh the preview and confirm the new plan.");
        }
        if (preview.alreadyClean()) {
            return new CleanupApplyResult(null, Instant.now(), 0, 0, preview.needsReviewCount(),
                    "The question bank is already clean. No duplicate questions were archived and no categories were changed.",
                    null, preview);
        }

        Instant now = Instant.now();
        QuestionCleanupRun run = new QuestionCleanupRun();
        run.setCreatedBy(adminId);
        run.setCreatedAt(now);
        run.setFingerprint(preview.fingerprint());
        run.setStatus("APPLIED");
        run.setArchivedCount(preview.duplicatesToArchive());
        run.setCategoryChangeCount(preview.recommendedCategoryChangesCount());
        run.setExactDuplicateCount(preview.exactDuplicatesToArchive());
        run.setSimilarDuplicateCount(preview.similarDuplicatesToArchive());
        run.setNeedsReviewCount(preview.needsReviewCount());
        run.setPlanJson(json.write(preview));
        run = runRepository.save(run);
        Long runId = run.getId();

        List<AppliedArchive> archived = new ArrayList<>();
        for (DuplicateGroup group : concat(preview.exactDuplicateGroups(), preview.similarDuplicateGroups())) {
            for (QuestionRef duplicate : group.duplicates()) {
                Question q = questionRepository.findById(duplicate.id()).orElse(null);
                if (q == null || q.isArchived()) continue;
                q.setArchivedAt(now);
                q.setArchivedBy(adminId);
                q.setArchivedByRunId(runId);
                q.setArchiveReason(limit("Duplicate of question #" + group.retained().id()
                        + " retained by cleanup run #" + runId, 120));
                q.setUpdatedAt(now);
                questionRepository.save(q);
                AppliedArchive applied = new AppliedArchive(q.getId(), q.getSlug(), q.getTitle(),
                        group.retained().id(), group.retained().title(), group.type(), group.maxScore(),
                        group.reasons());
                archived.add(applied);
                auditService.record(adminId, "QUESTION_ARCHIVED", "QUESTION", q.getId(),
                        "duplicateOf=" + group.retained().id() + ", runId=" + runId
                                + ", type=" + group.type() + ", score=" + group.maxScore());
            }
        }

        List<CategoryChange> appliedCategoryChanges = new ArrayList<>();
        for (CategoryChange change : preview.recommendedCategoryChanges()) {
            Question q = questionRepository.findById(change.questionId()).orElse(null);
            if (q == null || q.isArchived()) continue;
            if (!Objects.equals(q.getSubjectId(), change.currentSubjectId())
                    || !Objects.equals(q.getTopicId(), change.currentTopicId())) {
                continue;
            }
            q.setSubjectId(change.recommendedSubjectId());
            q.setTopicId(change.recommendedTopicId());
            q.setSubtopicId(null);
            q.setUpdatedAt(now);
            questionRepository.save(q);
            appliedCategoryChanges.add(change);
            auditService.record(adminId, "QUESTION_CLEANUP_CATEGORY_UPDATED", "QUESTION", q.getId(),
                    "from=" + change.currentSubjectSlug() + "/" + change.currentTopicSlug()
                            + ", to=" + change.recommendedSubjectSlug() + "/" + change.recommendedTopicSlug()
                            + ", confidence=" + change.confidence() + ", runId=" + runId);
        }

        AppliedChanges changes = new AppliedChanges(archived, appliedCategoryChanges);
        run.setChangesJson(json.write(changes));
        run = runRepository.save(run);
        auditService.record(adminId, "QUESTION_CLEANUP_APPLIED", "QUESTION_CLEANUP_RUN", run.getId(),
                "archived=" + archived.size() + ", categoryChanges=" + appliedCategoryChanges.size()
                        + ", needsReview=" + preview.needsReviewCount() + ", fingerprint=" + preview.fingerprint());

        CleanupPreview refreshed = analyze().preview();
        String message = "Archived " + archived.size() + " duplicate question" + (archived.size() == 1 ? "" : "s")
                + " (retained the most complete/useful copy in each group) and updated "
                + appliedCategoryChanges.size() + " categor" + (appliedCategoryChanges.size() == 1 ? "y" : "ies")
                + ". Archived questions and category changes can be restored or reversed."
                + (refreshed.needsReviewCount() > 0
                ? " " + refreshed.needsReviewCount() + " question" + (refreshed.needsReviewCount() == 1 ? "" : "s")
                + " still need manual review because classification confidence was low." : "");
        return new CleanupApplyResult(run.getId(), now, archived.size(), appliedCategoryChanges.size(),
                refreshed.needsReviewCount(), message, toRunView(run, changes), refreshed);
    }

    private List<DuplicateGroup> concat(List<DuplicateGroup> a, List<DuplicateGroup> b) {
        List<DuplicateGroup> all = new ArrayList<>(a);
        all.addAll(b);
        return all;
    }

    // ------------------------------------------------------------------
    // Runs, archived questions, restore and reverse
    // ------------------------------------------------------------------

    @Transactional(readOnly = true)
    public List<CleanupRunView> listRuns() {
        return runRepository.findAllByOrderByCreatedAtDescIdDesc().stream()
                .map(run -> toRunView(run, parseChanges(run.getChangesJson())))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<ArchivedQuestion> listArchived() {
        Map<Long, Subject> subjects = subjectRepository.findAll().stream()
                .collect(Collectors.toMap(Subject::getId, Function.identity()));
        Map<Long, Topic> topics = topicRepository.findAll().stream()
                .collect(Collectors.toMap(Topic::getId, Function.identity()));
        return questionRepository.findArchived().stream()
                .map(q -> new ArchivedQuestion(toRef(q, subjects, topics, 0), q.getArchivedByRunId(),
                        q.getArchiveReason(), q.getArchivedAt(), q.getArchivedBy()))
                .toList();
    }

    @Transactional
    public RestoreResult restore(Long adminId, Long questionId) {
        Question q = questionRepository.findById(questionId)
                .orElseThrow(() -> ApiException.notFound("Question"));
        if (!q.isArchived()) {
            return new RestoreResult(q.getId(), q.getSlug(), q.getTitle(), false,
                    "This question is already active; nothing was changed.");
        }
        Instant now = Instant.now();
        Long runId = q.getArchivedByRunId();
        q.setArchivedAt(null);
        q.setArchivedBy(null);
        q.setArchivedByRunId(null);
        q.setArchiveReason(null);
        q.setUpdatedAt(now);
        questionRepository.save(q);
        auditService.record(adminId, "QUESTION_RESTORED", "QUESTION", q.getId(),
                "restoredFromArchive" + (runId == null ? "" : ", runId=" + runId));
        return new RestoreResult(q.getId(), q.getSlug(), q.getTitle(), true,
                "Restored the question to the active bank. Its answers, code, references and metadata are unchanged.");
    }

    @Transactional
    public ReverseResult reverse(Long adminId, Long runId) {
        QuestionCleanupRun run = runRepository.findById(runId)
                .orElseThrow(() -> ApiException.notFound("Cleanup run"));
        AppliedChanges changes = parseChanges(run.getChangesJson());
        if ("REVERSED".equals(run.getStatus())) {
            return new ReverseResult(run.getId(), true, 0, 0, 0,
                    "This cleanup run was already reversed; no further changes were applied.",
                    toRunView(run, changes));
        }
        Instant now = Instant.now();
        int restored = 0;
        int revertedCategories = 0;
        int skipped = 0;

        List<Long> archivedIds = changes.archived() == null ? List.of()
                : changes.archived().stream().map(AppliedArchive::questionId).filter(Objects::nonNull).toList();
        Map<Long, Question> archivedQuestions = archivedIds.isEmpty() ? Map.of()
                : questionRepository.findByIdIn(archivedIds).stream()
                .collect(Collectors.toMap(Question::getId, Function.identity()));
        for (Long id : archivedIds) {
            Question q = archivedQuestions.get(id);
            if (q == null || !q.isArchived() || !Objects.equals(q.getArchivedByRunId(), runId)) {
                skipped++;
                continue;
            }
            q.setArchivedAt(null);
            q.setArchivedBy(null);
            q.setArchivedByRunId(null);
            q.setArchiveReason(null);
            q.setUpdatedAt(now);
            questionRepository.save(q);
            restored++;
            auditService.record(adminId, "QUESTION_CLEANUP_RESTORED", "QUESTION", q.getId(),
                    "restoredByReversingRun=" + runId);
        }

        List<CategoryChange> categoryChanges = changes.categoryChanges() == null ? List.of() : changes.categoryChanges();
        for (CategoryChange change : categoryChanges) {
            if (change.questionId() == null) {
                skipped++;
                continue;
            }
            Question q = questionRepository.findById(change.questionId()).orElse(null);
            if (q == null || !Objects.equals(q.getSubjectId(), change.recommendedSubjectId())
                    || !Objects.equals(q.getTopicId(), change.recommendedTopicId())) {
                skipped++;
                continue;
            }
            q.setSubjectId(change.currentSubjectId());
            q.setTopicId(change.currentTopicId());
            q.setSubtopicId(change.currentSubtopicId());
            q.setUpdatedAt(now);
            questionRepository.save(q);
            revertedCategories++;
            auditService.record(adminId, "QUESTION_CLEANUP_CATEGORY_REVERTED", "QUESTION", q.getId(),
                    "from=" + change.recommendedSubjectSlug() + "/" + change.recommendedTopicSlug()
                            + ", to=" + change.currentSubjectSlug() + "/" + change.currentTopicSlug()
                            + ", runId=" + runId);
        }

        run.setStatus("REVERSED");
        run.setReversedAt(now);
        run.setReversedBy(adminId);
        run = runRepository.save(run);
        auditService.record(adminId, "QUESTION_CLEANUP_REVERSED", "QUESTION_CLEANUP_RUN", run.getId(),
                "restoredQuestions=" + restored + ", revertedCategories=" + revertedCategories
                        + ", skipped=" + skipped);
        String message = "Reversed cleanup run #" + run.getId() + ": restored " + restored + " archived question"
                + (restored == 1 ? "" : "s") + " and reverted " + revertedCategories + " category change"
                + (revertedCategories == 1 ? "" : "s") + "."
                + (skipped > 0 ? " Skipped " + skipped + " item" + (skipped == 1 ? "" : "s")
                + " that were manually changed or already restored." : "");
        return new ReverseResult(run.getId(), false, restored, revertedCategories, skipped, message,
                toRunView(run, changes));
    }

    @Transactional(readOnly = true)
    public List<AuditEntryView> auditHistory(int requestedLimit) {
        int limit = Math.min(Math.max(requestedLimit, 1), 300);
        return auditLogRepository.findAuditHistory(CLEANUP_AUDIT_ACTIONS, PageRequest.of(0, limit)).stream()
                .map(this::toAuditView)
                .toList();
    }

    private AuditEntryView toAuditView(AuditLog log) {
        return new AuditEntryView(log.getId(), log.getUserId(), log.getAction(), log.getEntityType(),
                log.getEntityId(), log.getDetails(), log.getIpAddress(), log.getCreatedAt());
    }

    private CleanupRunView toRunView(QuestionCleanupRun run, AppliedChanges changes) {
        return new CleanupRunView(run.getId(), run.getCreatedBy(), run.getCreatedAt(), run.getFingerprint(),
                run.getStatus(), run.getArchivedCount(), run.getCategoryChangeCount(), run.getExactDuplicateCount(),
                run.getSimilarDuplicateCount(), run.getNeedsReviewCount(), run.getReversedAt(), run.getReversedBy(),
                changes.archived() == null ? List.of() : changes.archived(),
                changes.categoryChanges() == null ? List.of() : changes.categoryChanges());
    }

    private AppliedChanges parseChanges(String value) {
        return json.read(value, new TypeReference<AppliedChanges>() {},
                new AppliedChanges(List.of(), List.of()));
    }

    private String fingerprint(List<DuplicateGroup> exactGroups, List<DuplicateGroup> similarGroups,
                               List<CategoryChange> changes) {
        List<String> parts = new ArrayList<>();
        List<DuplicateGroup> groups = concat(exactGroups, similarGroups);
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

    private static int length(String value) {
        return value == null ? 0 : value.length();
    }

    private static String limit(String value, int max) {
        if (value == null) return null;
        return value.length() <= max ? value : value.substring(0, max);
    }

    private static double round(double value) {
        return Math.round(value * 1000.0) / 1000.0;
    }

    private static String sha256(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(value.getBytes(StandardCharsets.UTF_8));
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
