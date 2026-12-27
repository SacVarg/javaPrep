package com.academy.question;

import com.academy.common.ApiException;
import com.academy.common.AuditLog;
import com.academy.common.AuditLogRepository;
import com.academy.common.AuditService;
import com.academy.common.JsonUtils;
import com.academy.common.enums.AnswerFormat;
import com.academy.question.AnswerConsolidationDtos.*;
import com.academy.question.QuestionCleanupDtos.AuditEntryView;
import com.fasterxml.jackson.core.type.TypeReference;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Reviewable consolidation of duplicate question-answer sections. Preview never mutates
 * data; apply snapshots every original section in answer_consolidation_items so a run
 * can be rolled back later without losing any original content.
 */
@Service
public class AnswerConsolidationService {

    public static final List<String> AUDIT_ACTIONS = List.of(
            "ANSWER_CONSOLIDATION_APPLIED",
            "ANSWER_CONSOLIDATION_ROLLED_BACK"
    );

    private final QuestionRepository questionRepository;
    private final QuestionAnswerRepository answerRepository;
    private final SubjectRepository subjectRepository;
    private final AnswerConsolidationRunRepository runRepository;
    private final AnswerConsolidationItemRepository itemRepository;
    private final AuditService auditService;
    private final AuditLogRepository auditLogRepository;
    private final JsonUtils json;

    public AnswerConsolidationService(QuestionRepository questionRepository,
                                      QuestionAnswerRepository answerRepository,
                                      SubjectRepository subjectRepository,
                                      AnswerConsolidationRunRepository runRepository,
                                      AnswerConsolidationItemRepository itemRepository,
                                      AuditService auditService,
                                      AuditLogRepository auditLogRepository,
                                      JsonUtils json) {
        this.questionRepository = questionRepository;
        this.answerRepository = answerRepository;
        this.subjectRepository = subjectRepository;
        this.runRepository = runRepository;
        this.itemRepository = itemRepository;
        this.auditService = auditService;
        this.auditLogRepository = auditLogRepository;
        this.json = json;
    }

    @Transactional(readOnly = true)
    public AnswerConsolidationPreview preview() {
        Instant generatedAt = Instant.now();
        List<Question> questions = questionRepository.findAll().stream()
                .filter(q -> !q.isArchived())
                .sorted(Comparator.comparingInt(Question::getSortOrder).thenComparing(Question::getId))
                .toList();
        Map<Long, List<QuestionAnswer>> answersByQuestion = answersByQuestion(questions);
        Map<Long, Subject> subjects = subjectRepository.findAll().stream()
                .collect(Collectors.toMap(Subject::getId, s -> s));

        List<ConsolidationItem> items = new ArrayList<>();
        int sectionsBefore = 0;
        int sectionsAfter = 0;
        long charsBefore = 0;
        long charsAfter = 0;
        int duplicateBlocksRemoved = 0;
        StringBuilder fingerprintSource = new StringBuilder();

        for (Question q : questions) {
            Map<AnswerFormat, String> answers = sections(answersByQuestion.getOrDefault(q.getId(), List.of()));
            String quick = answers.getOrDefault(AnswerFormat.QUICK, "");
            String detailed = answers.getOrDefault(AnswerFormat.DETAILED, "");
            String realWorld = answers.getOrDefault(AnswerFormat.REAL_WORLD, "");
            int beforeSections = nonEmptyCount(quick, detailed, realWorld);
            String allBefore = quick + detailed + realWorld;
            sectionsBefore += beforeSections;
            charsBefore += allBefore.length();

            AnswerConsolidator.Result result = AnswerConsolidator.consolidate(quick, detailed, realWorld);
            int afterSections = nonEmptyCount(result.quick(), result.detailed(), result.realWorld());
            String allAfter = result.quick() + result.detailed() + result.realWorld();
            sectionsAfter += afterSections;
            charsAfter += allAfter.length();

            if (result.changed()) {
                duplicateBlocksRemoved += result.removedBlocks();
                Subject subject = subjects.get(q.getSubjectId());
                items.add(new ConsolidationItem(
                        q.getId(), q.getSlug(), q.getTitle(),
                        subject == null ? null : subject.getSlug(),
                        subject == null ? null : subject.getTitle(),
                        q.getPublicationStatus(),
                        new AnswerSections(quick, detailed, realWorld),
                        new AnswerSections(result.quick(), result.detailed(), result.realWorld()),
                        result.removedBlocks(), result.reasons(),
                        allBefore.length(), allAfter.length()
                ));
                fingerprintSource.append(q.getId()).append('\u001f')
                        .append(quick).append('\u001e')
                        .append(detailed).append('\u001e')
                        .append(realWorld).append('\u001e')
                        .append(result.quick()).append('\u001e')
                        .append(result.detailed()).append('\u001e')
                        .append(result.realWorld()).append('\u001d');
            }
        }

        String fingerprint = sha256(fingerprintSource.toString());
        return new AnswerConsolidationPreview(generatedAt, questions.size(), items.size(),
                duplicateBlocksRemoved, charsBefore, charsAfter, items, fingerprint, items.isEmpty());
    }

    @Transactional
    public AnswerConsolidationApplyResult apply(Long adminId, String fingerprint) {
        if (fingerprint == null || fingerprint.isBlank()) {
            throw ApiException.badRequest("ANSWER_CONSOLIDATION_FINGERPRINT_REQUIRED",
                    "Load the preview and send its fingerprint to confirm answer consolidation.");
        }
        AnswerConsolidationPreview current = preview();
        if (!current.fingerprint().equals(fingerprint)) {
            throw ApiException.conflict("ANSWER_CONSOLIDATION_STALE",
                    "Question answers changed after this preview was generated. Refresh the preview and review the new plan.");
        }
        if (current.items().isEmpty()) {
            throw ApiException.conflict("ANSWER_CONSOLIDATION_EMPTY",
                    "No duplicate answer sections remain to consolidate.");
        }

        Instant now = Instant.now();
        AnswerConsolidationRun run = new AnswerConsolidationRun();
        run.setCreatedBy(adminId);
        run.setCreatedAt(now);
        run.setUpdatedAt(now);
        run.setFingerprint(fingerprint);
        run.setStatus("APPLIED");
        run.setQuestionsChanged(current.items().size());
        run.setSectionsBefore(current.items().stream().mapToInt(i -> nonEmptyCount(
                i.before().quick(), i.before().detailed(), i.before().realWorld())).sum());
        run.setSectionsAfter(current.items().stream().mapToInt(i -> nonEmptyCount(
                i.after().quick(), i.after().detailed(), i.after().realWorld())).sum());
        run.setContentCharsBefore(current.items().stream().mapToLong(ConsolidationItem::charsBefore).sum());
        run.setContentCharsAfter(current.items().stream().mapToLong(ConsolidationItem::charsAfter).sum());
        run = runRepository.saveAndFlush(run);

        List<AnswerConsolidationItem> savedItems = new ArrayList<>();
        for (ConsolidationItem item : current.items()) {
            Question question = questionRepository.findById(item.questionId()).orElse(null);
            if (question == null || question.isArchived()) continue;

            AnswerConsolidationItem stored = new AnswerConsolidationItem();
            stored.setRunId(run.getId());
            stored.setQuestionId(question.getId());
            stored.setQuestionSlug(question.getSlug());
            stored.setQuestionTitle(question.getTitle());
            stored.setOriginalQuick(nullToEmpty(item.before().quick()));
            stored.setOriginalDetailed(nullToEmpty(item.before().detailed()));
            stored.setOriginalRealWorld(nullToEmpty(item.before().realWorld()));
            stored.setConsolidatedQuick(nullToEmpty(item.after().quick()));
            stored.setConsolidatedDetailed(nullToEmpty(item.after().detailed()));
            stored.setConsolidatedRealWorld(nullToEmpty(item.after().realWorld()));
            stored.setRemovedBlocks(item.removedBlocks());
            stored.setReasons(json.write(item.reasons()));
            stored.setCreatedAt(now);
            itemRepository.save(stored);
            savedItems.add(stored);

            upsertAnswer(question.getId(), AnswerFormat.QUICK, stored.getConsolidatedQuick());
            upsertAnswer(question.getId(), AnswerFormat.DETAILED, stored.getConsolidatedDetailed());
            upsertAnswer(question.getId(), AnswerFormat.REAL_WORLD, stored.getConsolidatedRealWorld());
            question.setAnswersConsolidatedAt(now);
            question.setAnswersConsolidatedRunId(run.getId());
            question.setUpdatedAt(now);
            questionRepository.save(question);
        }
        itemRepository.flush();
        questionRepository.flush();

        auditService.record(adminId, "ANSWER_CONSOLIDATION_APPLIED", "ANSWER_CONSOLIDATION_RUN", run.getId(),
                "questions=" + run.getQuestionsChanged()
                        + ", blocksRemoved=" + current.duplicateBlocksRemoved()
                        + ", sections=" + run.getSectionsBefore() + "->" + run.getSectionsAfter());
        AnswerConsolidationRunView view = toRunView(run, savedItems);
        return new AnswerConsolidationApplyResult(run.getId(), now, run.getQuestionsChanged(),
                "Consolidated duplicate answer sections on " + run.getQuestionsChanged()
                        + " question" + (run.getQuestionsChanged() == 1 ? "" : "s")
                        + ". Originals were saved for rollback.",
                view, preview());
    }

    @Transactional(readOnly = true)
    public List<AnswerConsolidationRunView> listRuns(int requestedLimit) {
        int limit = Math.min(Math.max(requestedLimit, 1), 50);
        return runRepository.findAllByOrderByCreatedAtDescIdDesc().stream()
                .limit(limit)
                .map(run -> toRunView(run, itemRepository.findByRunIdOrderByQuestionIdAsc(run.getId())))
                .toList();
    }

    @Transactional(readOnly = true)
    public AnswerConsolidationRunView getRun(Long id) {
        AnswerConsolidationRun run = runRepository.findById(id)
                .orElseThrow(() -> ApiException.notFound("Answer consolidation run"));
        return toRunView(run, itemRepository.findByRunIdOrderByQuestionIdAsc(id));
    }

    @Transactional
    public AnswerConsolidationRollbackResult rollback(Long adminId, Long runId) {
        AnswerConsolidationRun run = runRepository.findById(runId)
                .orElseThrow(() -> ApiException.notFound("Answer consolidation run"));
        List<AnswerConsolidationItem> items = itemRepository.findByRunIdOrderByQuestionIdAsc(runId);
        if ("ROLLED_BACK".equals(run.getStatus())) {
            return new AnswerConsolidationRollbackResult(run.getId(), true, 0, 0,
                    "This consolidation run was already rolled back.", toRunView(run, items));
        }

        Instant now = Instant.now();
        int restored = 0;
        int skipped = 0;
        for (AnswerConsolidationItem item : items) {
            Question question = questionRepository.findById(item.getQuestionId()).orElse(null);
            if (question == null) {
                skipped++;
                item.setRolledBackAt(now);
                itemRepository.save(item);
                continue;
            }
            if (question.getAnswersConsolidatedRunId() != null
                    && !question.getAnswersConsolidatedRunId().equals(runId)) {
                // A later consolidation run owns this question; do not overwrite it.
                skipped++;
                item.setRolledBackAt(now);
                itemRepository.save(item);
                continue;
            }
            upsertAnswer(question.getId(), AnswerFormat.QUICK, item.getOriginalQuick());
            upsertAnswer(question.getId(), AnswerFormat.DETAILED, item.getOriginalDetailed());
            upsertAnswer(question.getId(), AnswerFormat.REAL_WORLD, item.getOriginalRealWorld());
            question.setAnswersConsolidatedAt(null);
            question.setAnswersConsolidatedRunId(null);
            question.setUpdatedAt(now);
            questionRepository.save(question);
            item.setRolledBackAt(now);
            itemRepository.save(item);
            restored++;
        }
        run.setStatus("ROLLED_BACK");
        run.setRolledBackAt(now);
        run.setRolledBackBy(adminId);
        run.setUpdatedAt(now);
        runRepository.save(run);
        auditService.record(adminId, "ANSWER_CONSOLIDATION_ROLLED_BACK", "ANSWER_CONSOLIDATION_RUN", runId,
                "restored=" + restored + ", skipped=" + skipped);
        String message = "Rolled back consolidation run #" + runId + ": restored " + restored
                + " question" + (restored == 1 ? "" : "s")
                + (skipped > 0 ? "; skipped " + skipped + " question" + (skipped == 1 ? "" : "s") + " owned by a newer run or removed." : ".");
        return new AnswerConsolidationRollbackResult(run.getId(), false, restored, skipped, message,
                toRunView(run, itemRepository.findByRunIdOrderByQuestionIdAsc(runId)));
    }

    @Transactional(readOnly = true)
    public List<AuditEntryView> auditHistory(int requestedLimit) {
        int limit = Math.min(Math.max(requestedLimit, 1), 300);
        return auditLogRepository.findAuditHistory(AUDIT_ACTIONS, PageRequest.of(0, limit)).stream()
                .map(this::toAuditView)
                .toList();
    }

    private AuditEntryView toAuditView(AuditLog log) {
        return new AuditEntryView(log.getId(), log.getUserId(), log.getAction(), log.getEntityType(),
                log.getEntityId(), log.getDetails(), log.getIpAddress(), log.getCreatedAt());
    }

    private AnswerConsolidationRunView toRunView(AnswerConsolidationRun run, List<AnswerConsolidationItem> items) {
        List<ConsolidationRunItem> mapped = items.stream().map(i -> new ConsolidationRunItem(
                i.getQuestionId(), i.getQuestionSlug(), i.getQuestionTitle(),
                new AnswerSections(i.getOriginalQuick(), i.getOriginalDetailed(), i.getOriginalRealWorld()),
                new AnswerSections(i.getConsolidatedQuick(), i.getConsolidatedDetailed(), i.getConsolidatedRealWorld()),
                i.getRemovedBlocks(), parseReasons(i.getReasons()), i.getRolledBackAt()
        )).toList();
        return new AnswerConsolidationRunView(run.getId(), run.getCreatedBy(), run.getCreatedAt(), run.getUpdatedAt(),
                run.getFingerprint(), run.getStatus(), run.getQuestionsChanged(), run.getSectionsBefore(),
                run.getSectionsAfter(), run.getContentCharsBefore(), run.getContentCharsAfter(),
                run.getRolledBackAt(), run.getRolledBackBy(), mapped);
    }

    private List<String> parseReasons(String value) {
        return json.read(value, new TypeReference<List<String>>() {}, List.of());
    }

    private Map<Long, List<QuestionAnswer>> answersByQuestion(List<Question> questions) {
        List<Long> ids = questions.stream().map(Question::getId).toList();
        if (ids.isEmpty()) return Map.of();
        return answerRepository.findByQuestionIdIn(ids).stream()
                .collect(Collectors.groupingBy(QuestionAnswer::getQuestionId));
    }

    private static Map<AnswerFormat, String> sections(List<QuestionAnswer> answers) {
        Map<AnswerFormat, String> map = new EnumMap<>(AnswerFormat.class);
        for (QuestionAnswer answer : answers) {
            if (answer.getAnswerFormat() != null && answer.getContent() != null) {
                map.put(answer.getAnswerFormat(), answer.getContent());
            }
        }
        return map;
    }

    private void upsertAnswer(Long questionId, AnswerFormat format, String content) {
        QuestionAnswer answer = answerRepository.findByQuestionIdAndAnswerFormat(questionId, format)
                .orElseGet(QuestionAnswer::new);
        answer.setQuestionId(questionId);
        answer.setAnswerFormat(format);
        answer.setContent(content == null ? "" : content);
        answerRepository.save(answer);
    }

    private static int nonEmptyCount(String quick, String detailed, String realWorld) {
        int count = 0;
        if (quick != null && !quick.isBlank()) count++;
        if (detailed != null && !detailed.isBlank()) count++;
        if (realWorld != null && !realWorld.isBlank()) count++;
        return count;
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }

    private static String sha256(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(value.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(hash.length * 2);
            for (byte b : hash) hex.append(String.format("%02x", b));
            return hex.toString();
        } catch (Exception ex) {
            throw new IllegalStateException("Unable to fingerprint answer consolidation preview", ex);
        }
    }
}
