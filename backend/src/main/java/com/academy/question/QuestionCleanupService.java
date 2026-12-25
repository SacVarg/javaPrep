package com.academy.question;

import com.academy.common.ApiException;
import com.academy.common.AuditLog;
import com.academy.common.AuditLogRepository;
import com.academy.common.AuditService;
import com.academy.common.JsonUtils;
import com.academy.configuration.AppProperties;
import com.academy.question.QuestionCleanupDtos.*;
import com.fasterxml.jackson.core.type.TypeReference;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Deterministic question-bank cleanup. Analysis and apply are persistent background
 * jobs with batch checkpoints; this service manages job lifecycle, confirm/resume,
 * runs, restore/reverse and audit history. Confirmed cleanup archives duplicates
 * (never deletes them), updates only confident category recommendations, and records
 * every change so it can be restored or reversed later.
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

    private static final List<String> ACTIVE_JOB_STATUSES = List.of(
            "QUEUED", "ANALYZING", "ANALYSIS_COMPLETED", "READY_TO_APPLY", "APPLYING", "INTERRUPTED"
    );

    private final QuestionRepository questionRepository;
    private final SubjectRepository subjectRepository;
    private final TopicRepository topicRepository;
    private final QuestionCleanupRunRepository runRepository;
    private final QuestionCleanupJobRepository jobRepository;
    private final QuestionCleanupJobOperationRepository operationRepository;
    private final AuditService auditService;
    private final AuditLogRepository auditLogRepository;
    private final JsonUtils json;
    private final AppProperties properties;

    public QuestionCleanupService(QuestionRepository questionRepository,
                                  SubjectRepository subjectRepository,
                                  TopicRepository topicRepository,
                                  QuestionCleanupRunRepository runRepository,
                                  QuestionCleanupJobRepository jobRepository,
                                  QuestionCleanupJobOperationRepository operationRepository,
                                  AuditService auditService,
                                  AuditLogRepository auditLogRepository,
                                  JsonUtils json,
                                  AppProperties properties) {
        this.questionRepository = questionRepository;
        this.subjectRepository = subjectRepository;
        this.topicRepository = topicRepository;
        this.runRepository = runRepository;
        this.jobRepository = jobRepository;
        this.operationRepository = operationRepository;
        this.auditService = auditService;
        this.auditLogRepository = auditLogRepository;
        this.json = json;
        this.properties = properties;
    }

    // ------------------------------------------------------------------
    // Persistent cleanup jobs
    // ------------------------------------------------------------------

    @Transactional
    public CleanupJobView startJob(Long adminId, boolean refresh) {
        List<QuestionCleanupJob> active = jobRepository.findByStatusInOrderByIdAsc(ACTIVE_JOB_STATUSES);
        if (!active.isEmpty()) {
            QuestionCleanupJob existing = active.get(0);
            boolean applying = "APPLYING".equals(existing.getStatus())
                    || existing.getRunId() != null || existing.getApplyPhase() != null;
            if (applying) {
                if (refresh) {
                    throw ApiException.conflict("CLEANUP_APPLY_PENDING",
                            "Cleanup job #" + existing.getId() + " is applying changes. Resume or wait for it to finish before starting a new analysis.");
                }
                return toView(existing);
            }
            if ("QUEUED".equals(existing.getStatus()) || "ANALYZING".equals(existing.getStatus())
                    || "ANALYSIS_COMPLETED".equals(existing.getStatus())) {
                return toView(existing);
            }
            if ("READY_TO_APPLY".equals(existing.getStatus()) && !refresh) {
                return toView(existing);
            }
            if (("READY_TO_APPLY".equals(existing.getStatus()) || "INTERRUPTED".equals(existing.getStatus()))
                    && refresh) {
                QuestionCleanupJob locked = jobRepository.findByIdForUpdate(existing.getId()).orElse(existing);
                if (("READY_TO_APPLY".equals(locked.getStatus()) || "INTERRUPTED".equals(locked.getStatus()))
                        && locked.getRunId() == null && locked.getApplyPhase() == null) {
                    locked.setStatus("SUPERSEDED");
                    locked.setAutoResume(false);
                    locked.setLeaseOwner(null);
                    locked.setLeaseUntil(null);
                    locked.setUpdatedAt(Instant.now());
                    jobRepository.saveAndFlush(locked);
                } else {
                    return toView(locked);
                }
            } else if ("INTERRUPTED".equals(existing.getStatus())) {
                return toView(existing);
            }
        }

        List<QuestionCleanupJob> failed = jobRepository.findByStatusInOrderByIdAsc(List.of("FAILED"));
        Optional<QuestionCleanupJob> failedApply = failed.stream()
                .filter(job -> job.getRunId() != null || job.getApplyPhase() != null)
                .findFirst();
        if (failedApply.isPresent()) {
            throw ApiException.conflict("CLEANUP_APPLY_PENDING",
                    "Cleanup job #" + failedApply.get().getId() + " stopped while applying changes. Resume it before starting a new analysis.");
        }

        QuestionCleanupJob job = new QuestionCleanupJob();
        job.setCreatedBy(adminId);
        job.setStatus("QUEUED");
        job.setPhase("SNAPSHOT");
        job.setBatchSize(Math.max(1, properties.getCleanup().getBatchSize()));
        job.setPairBatchSize(Math.max(1, properties.getCleanup().getPairBatchSize()));
        job.setTotalQuestions((int) questionRepository.countActive());
        job.setProgressPercent(0);
        job = jobRepository.saveAndFlush(job);
        return toView(job);
    }

    @Transactional(readOnly = true)
    public CleanupJobView latestJob() {
        return jobRepository.findTopByOrderByIdDesc().map(this::toView).orElse(null);
    }

    @Transactional(readOnly = true)
    public List<CleanupJobView> listJobs(int requestedLimit) {
        int limit = Math.min(Math.max(requestedLimit, 1), 100);
        return jobRepository.findAllByOrderByIdDesc().stream().limit(limit).map(this::toView).toList();
    }

    @Transactional(readOnly = true)
    public CleanupJobView getJob(Long id) {
        return toView(jobRepository.findById(id).orElseThrow(() -> ApiException.notFound("Cleanup job")));
    }

    @Transactional
    public CleanupJobView resumeJob(Long adminId, Long id) {
        QuestionCleanupJob job = jobRepository.findByIdForUpdate(id)
                .orElseThrow(() -> ApiException.notFound("Cleanup job"));
        if ("COMPLETED".equals(job.getStatus()) || "SUPERSEDED".equals(job.getStatus())
                || "READY_TO_APPLY".equals(job.getStatus()) || "QUEUED".equals(job.getStatus())
                || "ANALYZING".equals(job.getStatus()) || "ANALYSIS_COMPLETED".equals(job.getStatus())
                || "APPLYING".equals(job.getStatus())) {
            return toView(job);
        }
        boolean applying = job.getRunId() != null || job.getApplyPhase() != null;
        Instant now = Instant.now();
        job.setStatus(applying ? "APPLYING" : "QUEUED");
        job.setAutoResume(true);
        job.setLeaseOwner(null);
        job.setLeaseUntil(null);
        job.setUpdatedAt(now);
        if (applying && job.getRunId() != null) {
            runRepository.findById(job.getRunId()).ifPresent(run -> {
                run.setStatus("APPLYING");
                run.setUpdatedAt(now);
                runRepository.save(run);
            });
        }
        jobRepository.save(job);
        return toView(job);
    }

    @Transactional
    public CleanupJobView applyJob(Long adminId, Long jobId, String fingerprint) {
        if (fingerprint == null || fingerprint.isBlank()) {
            throw ApiException.badRequest("CLEANUP_FINGERPRINT_REQUIRED",
                    "Run the cleanup analysis first and send its fingerprint to confirm the plan.");
        }
        QuestionCleanupJob job = jobRepository.findByIdForUpdate(jobId)
                .orElseThrow(() -> ApiException.notFound("Cleanup job"));
        if (job.getFingerprint() != null && !fingerprint.equals(job.getFingerprint())) {
            throw ApiException.conflict("CLEANUP_PLAN_CHANGED",
                    "The question bank changed after this preview was generated. Refresh the analysis and confirm the new plan.");
        }
        if ("APPLYING".equals(job.getStatus()) || "COMPLETED".equals(job.getStatus())) {
            return toView(job);
        }
        if ("SUPERSEDED".equals(job.getStatus())) {
            throw ApiException.conflict("CLEANUP_PLAN_CHANGED",
                    "This cleanup analysis was superseded by a newer job. Refresh the preview and confirm the new plan.");
        }
        if ("QUEUED".equals(job.getStatus()) || "ANALYZING".equals(job.getStatus())
                || "ANALYSIS_COMPLETED".equals(job.getStatus())) {
            throw ApiException.conflict("CLEANUP_ANALYSIS_NOT_READY",
                    "Cleanup analysis is still running. Wait for it to reach Ready to apply.");
        }
        boolean applying = job.getRunId() != null || job.getApplyPhase() != null;
        if ("FAILED".equals(job.getStatus()) || "INTERRUPTED".equals(job.getStatus())) {
            if (!applying) {
                throw ApiException.conflict("CLEANUP_ANALYSIS_NOT_READY",
                        "Cleanup analysis did not finish. Resume or refresh the analysis before applying.");
            }
            Instant now = Instant.now();
            job.setStatus("APPLYING");
            job.setAutoResume(true);
            job.setLeaseOwner(null);
            job.setLeaseUntil(null);
            job.setUpdatedAt(now);
            if (job.getRunId() != null) {
                runRepository.findById(job.getRunId()).ifPresent(run -> {
                    run.setStatus("APPLYING");
                    run.setUpdatedAt(now);
                    runRepository.save(run);
                });
            }
            jobRepository.save(job);
            return toView(job);
        }
        if (!"READY_TO_APPLY".equals(job.getStatus())) {
            throw ApiException.conflict("CLEANUP_ANALYSIS_NOT_READY",
                    "Cleanup analysis is not ready to apply in status " + job.getStatus() + ".");
        }

        CleanupPreview preview = parsePreview(job);
        if (preview == null) {
            throw ApiException.conflict("CLEANUP_ANALYSIS_NOT_READY",
                    "Cleanup analysis has no saved plan. Refresh the analysis.");
        }
        Instant now = Instant.now();
        if (preview.alreadyClean()) {
            job.setStatus("COMPLETED");
            job.setPhase("DONE");
            job.setProgressPercent(100);
            job.setCompletedAt(now);
            job.setResultMessage("The question bank is already clean. No duplicate questions were archived and no categories were changed.");
            job.setAutoResume(false);
            job.setLeaseOwner(null);
            job.setLeaseUntil(null);
            job.setUpdatedAt(now);
            jobRepository.save(job);
            return toView(job);
        }

        QuestionCleanupRun run = new QuestionCleanupRun();
        run.setCreatedBy(adminId);
        run.setJobId(job.getId());
        run.setCreatedAt(now);
        run.setUpdatedAt(now);
        run.setFingerprint(preview.fingerprint());
        run.setStatus("APPLYING");
        run.setArchivedCount(0);
        run.setCategoryChangeCount(0);
        run.setExactDuplicateCount(preview.exactDuplicatesToArchive());
        run.setSimilarDuplicateCount(preview.similarDuplicatesToArchive());
        run.setNeedsReviewCount(preview.needsReviewCount());
        run.setPlanJson(json.write(preview));
        run.setChangesJson(json.write(new AppliedChanges(List.of(), List.of())));
        run = runRepository.saveAndFlush(run);

        List<QuestionCleanupJobOperation> operations = new ArrayList<>();
        int opIndex = 0;
        List<DuplicateGroup> groups = new ArrayList<>(preview.exactDuplicateGroups());
        groups.addAll(preview.similarDuplicateGroups());
        for (DuplicateGroup group : groups) {
            for (QuestionRef duplicate : group.duplicates()) {
                AppliedArchive payload = new AppliedArchive(duplicate.id(), duplicate.slug(), duplicate.title(),
                        group.retained().id(), group.retained().title(), group.type(), group.maxScore(), group.reasons());
                operations.add(operation(job.getId(), opIndex++, "ARCHIVE", duplicate.id(), payload));
            }
        }
        for (CategoryChange change : preview.recommendedCategoryChanges()) {
            operations.add(operation(job.getId(), opIndex++, "CATEGORY", change.questionId(), change));
        }
        if (!operations.isEmpty()) {
            operationRepository.saveAllAndFlush(operations);
        }

        job.setRunId(run.getId());
        job.setStatus("APPLYING");
        job.setApplyPhase(operations.stream().anyMatch(op -> "ARCHIVE".equals(op.getOpType())) ? "ARCHIVE"
                : operations.stream().anyMatch(op -> "CATEGORY".equals(op.getOpType())) ? "CATEGORY" : "FINALIZE");
        job.setApplyTotal(operations.size());
        job.setApplyProcessed(0);
        job.setArchivedAppliedCount(0);
        job.setCategoryChangesAppliedCount(0);
        job.setProgressPercent(0);
        job.setResultMessage(null);
        job.setLastError(null);
        job.setAutoResume(false);
        job.setLeaseOwner(null);
        job.setLeaseUntil(null);
        job.setUpdatedAt(now);
        jobRepository.save(job);
        return toView(job);
    }

    private QuestionCleanupJobOperation operation(Long jobId, int index, String type, Long questionId, Object payload) {
        QuestionCleanupJobOperation op = new QuestionCleanupJobOperation();
        op.setJobId(jobId);
        op.setOpIndex(index);
        op.setOpType(type);
        op.setQuestionId(questionId);
        op.setPayloadJson(json.write(payload));
        op.setStatus("PENDING");
        return op;
    }

    @Transactional(readOnly = true)
    public CleanupPreview latestPreview() {
        QuestionCleanupJob job = jobRepository.findTopByOrderByIdDesc()
                .orElseThrow(() -> ApiException.conflict("CLEANUP_ANALYSIS_REQUIRED",
                        "Start a cleanup analysis job and wait for it to reach Ready to apply."));
        CleanupPreview preview = parsePreview(job);
        if (preview == null) {
            throw ApiException.conflict("CLEANUP_ANALYSIS_REQUIRED",
                    "Cleanup analysis #" + job.getId() + " has no saved preview yet. Check its progress.");
        }
        return preview;
    }

    private CleanupPreview parsePreview(QuestionCleanupJob job) {
        return json.read(job.getPlanJson(), new TypeReference<CleanupPreview>() {}, null);
    }

    private CleanupJobView toView(QuestionCleanupJob job) {
        CleanupPreview preview = parsePreview(job);
        CleanupRunView runView = null;
        if (job.getRunId() != null) {
            runView = runRepository.findById(job.getRunId())
                    .map(run -> toRunView(run, parseChanges(run.getChangesJson())))
                    .orElse(null);
        }
        return new CleanupJobView(job.getId(), job.getCreatedBy(), job.getCreatedAt(), job.getUpdatedAt(),
                job.getStartedAt(), job.getAnalysisCompletedAt(), job.getCompletedAt(), job.getStatus(), job.getPhase(),
                job.getFingerprint(), job.getTotalQuestions(), job.getProcessedQuestions(), job.getProgressPercent(),
                job.getDuplicateGroupsCount(), job.getDuplicatesToArchive(), job.getCategoryCorrectionsCount(),
                job.getNeedsReviewCount(), job.getErrorCount(), job.getLastError(), preview,
                job.getApplyTotal(), job.getApplyProcessed(), job.getArchivedAppliedCount(),
                job.getCategoryChangesAppliedCount(), job.getRunId(), runView, job.getResultMessage());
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
        if ("APPLYING".equals(run.getStatus()) || "FAILED".equals(run.getStatus())) {
            throw ApiException.conflict("CLEANUP_RUN_NOT_APPLIED",
                    "This cleanup run has not finished applying. Resume or wait for it to complete before reversing.");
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
        run.setUpdatedAt(now);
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

    private QuestionRef toRef(Question q, Map<Long, Subject> subjectById, Map<Long, Topic> topicById, int completeness) {
        Subject s = subjectById.get(q.getSubjectId());
        Topic t = topicById.get(q.getTopicId());
        return new QuestionRef(q.getId(), q.getSlug(), q.getTitle(), q.getSubjectId(),
                s == null ? null : s.getSlug(), s == null ? null : s.getTitle(),
                q.getTopicId(), t == null ? null : t.getSlug(), t == null ? null : t.getTitle(),
                q.getSubtopicId(), q.getPublicationStatus(), q.isFrequentlyAsked(), completeness,
                q.isArchived(), q.getArchivedAt(), q.getCreatedAt());
    }
}
