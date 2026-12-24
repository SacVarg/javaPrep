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
            Instant createdAt, Instant updatedAt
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
            Instant createdAt, Instant updatedAt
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
            String publicationStatus
    ) {
    }
}
