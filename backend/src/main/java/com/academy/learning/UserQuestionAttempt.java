package com.academy.learning;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

@Entity
@Table(name = "user_question_attempts")
@Getter
@Setter
@NoArgsConstructor
public class UserQuestionAttempt {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "question_id", nullable = false)
    private Long questionId;

    @Column(name = "attempt_type", nullable = false, length = 30)
    private String attemptType = "SELF_ASSESSMENT";

    @Column(name = "answer_text", columnDefinition = "text")
    private String answerText;

    @Column(name = "self_rating")
    private Integer selfRating;

    private Integer confidence;

    @Column(name = "is_correct")
    private Boolean isCorrect;

    @Column(name = "time_spent_seconds")
    private Integer timeSpentSeconds;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();
}
