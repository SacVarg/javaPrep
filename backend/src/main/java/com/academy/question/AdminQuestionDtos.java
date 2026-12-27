package com.academy.question;

import java.time.Instant;
import java.util.List;

public final class AdminQuestionDtos {

    private AdminQuestionDtos() {
    }

    public record AdminQuestionSummary(
            Long id, String slug, String title, Long subjectId, String subjectTitle,
            Long topicId, String topicTitle, Long subtopicId, String subtopicTitle,
            String difficulty, String experienceLevel, String questionType, List<String> tags,
            String publicationStatus, boolean frequentlyAsked, Long sourceResourceId, Long ingestionJobId,
            Instant createdAt, Instant updatedAt, String similarityWarning,
            Instant archivedAt, Long archivedByRunId, String archiveReason
    ) {
    }

    public record AdminQuestionDetail(
            Long id, String slug, String title, Long subjectId, String subjectSlug, String subjectTitle,
            Long topicId, String topicSlug, String topicTitle, Long subtopicId, String subtopicTitle,
            String difficulty, String experienceLevel, String questionType, String javaVersion, String springVersion,
            List<String> tags, QuestionDtos.AnswerDto answers, String practicalExample, String codeExample,
            String commonMistakes, String interviewerExpectations,
            List<QuestionDtos.FollowUpDto> followUps, List<QuestionDtos.ReferenceDto> references,
            String publicationStatus, boolean frequentlyAsked, Long sourceResourceId, Long ingestionJobId,
            Instant createdAt, Instant updatedAt, String similarityWarning,
            Instant archivedAt, Long archivedByRunId, String archiveReason,
            Instant answersConsolidatedAt
    ) {
    }

    public record FollowUpInput(String prompt, String answer) {
    }

    public record QuestionUpdateRequest(
            String title,
            Long subjectId,
            Long topicId,
            Long subtopicId,
            String difficulty,
            String experienceLevel,
            String questionType,
            String javaVersion,
            String springVersion,
            List<String> tags,
            String quick,
            String detailed,
            String realWorld,
            String practicalExample,
            String codeExample,
            String commonMistakes,
            String interviewerExpectations,
            List<FollowUpInput> followUps,
            List<QuestionDtos.ReferenceDto> references,
            Boolean frequentlyAsked,
            String publicationStatus,
            Boolean acknowledgeSimilar
    ) {
    }

    public record SimilarQuestionMatch(
            Long id, String slug, String title, Long subjectId, String subjectTitle,
            Long topicId, String topicTitle, String publicationStatus,
            boolean exact, boolean similar, double score, double titleSimilarity,
            double contentSimilarity, double tfidfCosine, int sharedTokens, List<String> reasons
    ) {
    }

    public record ClassificationSuggestion(
            Long subjectId, String subjectSlug, String subjectTitle,
            Long topicId, String topicSlug, String topicTitle,
            String status, double confidence, int score, String reason, List<String> evidence
    ) {
    }

    public record QuestionSimilarityCheck(
            boolean hasWarnings, boolean exactMatch, String message,
            List<SimilarQuestionMatch> matches, ClassificationSuggestion suggestedCategory
    ) {
    }
}
