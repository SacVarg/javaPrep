package com.academy.question;

import java.time.Instant;
import java.util.List;

/** Request/response contracts for deterministic admin question-bank cleanup. */
public final class QuestionCleanupDtos {

    private QuestionCleanupDtos() {
    }

    public record QuestionRef(
            Long id, String slug, String title,
            Long subjectId, String subjectSlug, String subjectTitle,
            Long topicId, String topicSlug, String topicTitle,
            Long subtopicId, String publicationStatus, boolean frequentlyAsked,
            int completenessScore, boolean archived, Instant archivedAt, Instant createdAt
    ) {
    }

    public record DuplicateGroup(
            String key, String type, QuestionRef retained, List<QuestionRef> duplicates,
            double maxScore, List<String> reasons
    ) {
    }

    public record CategoryChange(
            Long questionId, String title,
            Long currentSubjectId, String currentSubjectSlug, String currentSubjectTitle,
            Long currentTopicId, String currentTopicSlug, String currentTopicTitle,
            Long currentSubtopicId,
            Long recommendedSubjectId, String recommendedSubjectSlug, String recommendedSubjectTitle,
            Long recommendedTopicId, String recommendedTopicSlug, String recommendedTopicTitle,
            double confidence, String reason, List<String> evidence
    ) {
    }

    public record NeedsReviewItem(
            Long questionId, String title,
            Long currentSubjectId, String currentSubjectTitle,
            Long currentTopicId, String currentTopicTitle,
            Long suggestedSubjectId, String suggestedSubjectTitle,
            Long suggestedTopicId, String suggestedTopicTitle,
            double confidence, String reason, List<String> evidence
    ) {
    }

    public record CleanupPreview(
            Instant generatedAt, int totalAnalyzed, int duplicateGroupsCount,
            int duplicatesToArchive, int exactDuplicateGroupsCount, int exactDuplicatesToArchive,
            int similarDuplicateGroupsCount, int similarDuplicatesToArchive,
            int incorrectCategoriesCount, int recommendedCategoryChangesCount, int needsReviewCount,
            List<DuplicateGroup> exactDuplicateGroups, List<DuplicateGroup> similarDuplicateGroups,
            List<CategoryChange> incorrectCategories, List<CategoryChange> recommendedCategoryChanges,
            List<NeedsReviewItem> needsReviewItems, String fingerprint, boolean alreadyClean
    ) {
    }

    public record ApplyCleanupRequest(String fingerprint) {
    }

    public record StartCleanupJobRequest(Boolean refresh) {
    }

    /**
     * Persistent cleanup job state. Progress and plan survive browser refreshes,
     * server restarts and temporary backend outages.
     */
    public record CleanupJobView(
            Long id, Long createdBy, Instant createdAt, Instant updatedAt, Instant startedAt,
            Instant analysisCompletedAt, Instant completedAt, String status, String phase,
            String fingerprint, int totalQuestions, int processedQuestions, int progressPercent,
            int duplicateGroupsCount, int duplicatesToArchive, int categoryCorrectionsCount,
            int needsReviewCount, int errorCount, String lastError, CleanupPreview preview,
            int applyTotal, int applyProcessed, int archivedAppliedCount,
            int categoryChangesAppliedCount, Long runId, CleanupRunView run, String resultMessage
    ) {
    }

    public record AppliedArchive(
            Long questionId, String slug, String title,
            Long retainedQuestionId, String retainedTitle,
            String groupType, double score, List<String> reasons
    ) {
    }

    public record AppliedChanges(
            List<AppliedArchive> archived,
            List<CategoryChange> categoryChanges
    ) {
    }

    public record CleanupRunView(
            Long id, Long createdBy, Instant createdAt, String fingerprint, String status,
            int archivedCount, int categoryChangeCount, int exactDuplicateCount,
            int similarDuplicateCount, int needsReviewCount, Instant reversedAt, Long reversedBy,
            List<AppliedArchive> archivedQuestions, List<CategoryChange> categoryChanges
    ) {
    }

    public record CleanupApplyResult(
            Long runId, Instant appliedAt, int archivedCount, int categoryChangeCount,
            int needsReviewCount, String message, CleanupRunView run, CleanupPreview refreshedPreview
    ) {
    }

    public record ArchivedQuestion(
            QuestionRef question, Long archivedByRunId, String archiveReason,
            Instant archivedAt, Long archivedBy
    ) {
    }

    public record RestoreResult(
            Long questionId, String slug, String title, boolean restored, String message
    ) {
    }

    public record ReverseResult(
            Long runId, boolean alreadyReversed, int restoredQuestions,
            int revertedCategoryChanges, int skipped, String message, CleanupRunView run
    ) {
    }

    public record AuditEntryView(
            Long id, Long userId, String action, String entityType, Long entityId,
            String details, String ipAddress, Instant createdAt
    ) {
    }
}
