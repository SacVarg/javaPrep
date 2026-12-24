package com.academy.interview;

import com.academy.common.enums.EvaluatorType;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

@Entity
@Table(name = "mock_interview_answers")
@Getter
@Setter
@NoArgsConstructor
public class MockInterviewAnswer {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "mock_question_id", nullable = false, unique = true)
    private Long mockQuestionId;

    @Column(name = "answer_text", nullable = false, columnDefinition = "text")
    private String answerText;

    @Column(name = "technical_accuracy", nullable = false)
    private double technicalAccuracy;

    @Column(nullable = false)
    private double depth;

    @Column(name = "practical_experience", nullable = false)
    private double practicalExperience;

    @Column(name = "problem_solving", nullable = false)
    private double problemSolving;

    @Column(nullable = false)
    private double communication;

    @Column(name = "overall_score", nullable = false)
    private double overallScore;

    @Column(columnDefinition = "text")
    private String feedback;

    @Column(name = "missing_concepts_json", columnDefinition = "text")
    private String missingConceptsJson;

    @Column(name = "model_answer", columnDefinition = "text")
    private String modelAnswer;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private EvaluatorType evaluator;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();
}
