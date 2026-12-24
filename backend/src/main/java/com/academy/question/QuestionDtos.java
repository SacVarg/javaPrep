package com.academy.question;

import com.academy.common.enums.Difficulty;
import com.academy.common.enums.ExperienceLevel;
import com.academy.common.enums.ProgressStatus;
import com.academy.common.enums.QuestionType;
import com.academy.learning.ProgressDto;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

import java.util.List;
import java.util.Map;

public final class QuestionDtos {

    private QuestionDtos() {
    }

    public record SubjectSummary(
            Long id, String slug, String title, String description, String category, String icon, String color,
            long topicCount, long questionCount, long attemptedCount, long masteredCount,
            long frequentlyAskedCount, Map<String, Long> difficultyCounts
    ) {
    }

    public record SubtopicDto(Long id, String slug, String title, String description,
                              long questionCount, long attemptedCount, long masteredCount) {
    }

    public record TopicDto(
            Long id, String slug, String title, String description, String level,
            long questionCount, long attemptedCount, long masteredCount,
            long frequentlyAskedCount, Map<String, Long> difficultyCounts, List<SubtopicDto> subtopics
    ) {
    }

    public record SubjectDetail(SubjectSummary subject, List<TopicDto> topics) {
    }

    public record AnswerDto(String quick, String detailed, String realWorld) {
    }

    public record FollowUpDto(String prompt, String answer) {
    }

    public record RelatedQuestionDto(Long id, String slug, String title, Difficulty difficulty) {
    }

    public record ReferenceDto(String title, String url) {
    }

    public record QuestionSummary(
            Long id, String slug, String title, String subjectSlug, String subjectTitle,
            Long topicId, String topicTitle, String subtopicTitle,
            Difficulty difficulty, ExperienceLevel experienceLevel, QuestionType questionType,
            List<String> tags, String javaVersion, String springVersion,
            ProgressStatus status, boolean bookmarked, boolean hasNote, boolean frequentlyAsked
    ) {
    }

    public record QuestionDetail(
            Long id, String slug, String title,
            Long subjectId, String subjectSlug, String subjectTitle,
            Long topicId, String topicSlug, String topicTitle, Long subtopicId, String subtopicTitle,
            Difficulty difficulty, ExperienceLevel experienceLevel, QuestionType questionType,
            String javaVersion, String springVersion, List<String> tags,
            AnswerDto answers, String practicalExample, String codeExample,
            String commonMistakes, String interviewerExpectations,
            List<FollowUpDto> followUps, List<RelatedQuestionDto> related,
            List<ReferenceDto> references,
            ProgressDto progress, boolean bookmarked, String note, boolean frequentlyAsked
    ) {
    }

    public record AttemptRequest(
            @NotNull @Min(1) @Max(5) Integer rating,
            @Min(1) @Max(5) Integer confidence,
            String answerText,
            @Min(0) @Max(7200) Integer timeSpentSeconds
    ) {
    }

    public record ProgressUpdateRequest(
            @NotNull ProgressStatus status,
            @Min(1) @Max(5) Integer confidence
    ) {
    }

    public record AdjacentQuestions(Long previousId, String previousSlug, Long nextId, String nextSlug) {
    }
}
