package com.academy.interview;

import com.academy.common.enums.EvaluatorType;
import com.academy.common.enums.MockInterviewStatus;
import com.academy.common.enums.MockMode;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

@Entity
@Table(name = "mock_interviews")
@Getter
@Setter
@NoArgsConstructor
public class MockInterview {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 40)
    private MockMode mode;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private EvaluatorType evaluator = EvaluatorType.RULE_BASED;

    @Column(nullable = false, length = 220)
    private String title;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private MockInterviewStatus status = MockInterviewStatus.IN_PROGRESS;

    @Column(name = "question_count", nullable = false)
    private int questionCount;

    @Column(name = "current_index", nullable = false)
    private int currentIndex;

    @Column(name = "total_score")
    private Double totalScore;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "completed_at")
    private Instant completedAt;
}
