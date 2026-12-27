package com.academy.question;

import java.time.Instant;
import java.util.List;

/** Contracts for admin preview/apply/rollback of duplicate answer-section consolidation. */
public final class AnswerConsolidationDtos {

    private AnswerConsolidationDtos() {
    }

    public record AnswerSections(String quick, String detailed, String realWorld) {
    }

    public record ConsolidationItem(
            Long questionId, String slug, String title,
            String subjectSlug, String subjectTitle, String publicationStatus,
            AnswerSections before, AnswerSections after,
            int removedBlocks, List<String> reasons,
            int charsBefore, int charsAfter
    ) {
    }

    public record AnswerConsolidationPreview(
            Instant generatedAt, int totalQuestionsScanned, int questionsChanged,
            int duplicateBlocksRemoved, long charsBefore, long charsAfter,
            List<ConsolidationItem> items, String fingerprint, boolean alreadyConsolidated
    ) {
    }

    public record ApplyAnswerConsolidationRequest(String fingerprint) {
    }

    public record ConsolidationRunItem(
            Long questionId, String slug, String title,
            AnswerSections original, AnswerSections consolidated,
            int removedBlocks, List<String> reasons, Instant rolledBackAt
    ) {
    }

    public record AnswerConsolidationRunView(
            Long id, Long createdBy, Instant createdAt, Instant updatedAt,
            String fingerprint, String status,
            int questionsChanged, int sectionsBefore, int sectionsAfter,
            long charsBefore, long charsAfter,
            Instant rolledBackAt, Long rolledBackBy,
            List<ConsolidationRunItem> items
    ) {
    }

    public record AnswerConsolidationApplyResult(
            Long runId, Instant appliedAt, int questionsChanged, String message,
            AnswerConsolidationRunView run, AnswerConsolidationPreview refreshedPreview
    ) {
    }

    public record AnswerConsolidationRollbackResult(
            Long runId, boolean alreadyRolledBack, int restoredQuestions, int skipped,
            String message, AnswerConsolidationRunView run
    ) {
    }
}
