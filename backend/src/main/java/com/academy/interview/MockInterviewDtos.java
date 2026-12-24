package com.academy.interview;

import com.academy.common.enums.*;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.List;

public final class MockInterviewDtos {

    private MockInterviewDtos() {
    }

    public record StartRequest(
            @NotNull MockMode mode,
            EvaluatorType evaluator,
            @Min(3) @Max(10) Integer questionCount
    ) {
    }

    public record SubmitAnswerRequest(
            @NotBlank @Size(max = 8000) String answerText
    ) {
    }

    public record ScoreDimensions(double technicalAccuracy, double depth, double practicalExperience,
                                  double problemSolving, double communication) {
    }

    public record MockQuestionView(Long mockQuestionId, int sequence, Long questionId, String title, String topic,
                                   String subject, Difficulty difficulty, ExperienceLevel experienceLevel,
                                   QuestionType questionType, String javaVersion, String springVersion) {
    }

    public record MockAnswerView(int sequence, Long mockQuestionId, Long questionId, String questionTitle,
                                 String answerText, ScoreDimensions scores, double overallScore, String feedback,
                                 List<String> missingConcepts, String modelAnswer, String evaluator, Instant answeredAt) {
    }

    public record MockInterviewDetail(Long id, MockMode mode, EvaluatorType evaluator, String title,
                                      MockInterviewStatus status, int questionCount, int currentIndex,
                                      int answeredCount, MockQuestionView currentQuestion, List<MockAnswerView> answers,
                                      Double totalScore, Instant createdAt, Instant completedAt) {
    }

    public record MockInterviewSummary(Long id, MockMode mode, EvaluatorType evaluator, String title,
                                       MockInterviewStatus status, int questionCount, int answeredCount,
                                       Double totalScore, Instant createdAt, Instant completedAt) {
    }

    public record SubmitAnswerResponse(MockAnswerView answer, MockQuestionView nextQuestion, boolean completed,
                                       Double totalScore, MockInterviewSummary summary) {
    }
}
