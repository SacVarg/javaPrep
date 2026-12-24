package com.academy.coding;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

@Entity
@Table(name = "coding_attempts")
@Getter
@Setter
@NoArgsConstructor
public class CodingAttempt {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "problem_id", nullable = false)
    private Long problemId;

    @Column(columnDefinition = "text")
    private String code;

    @Column(nullable = false, length = 20)
    private String language = "JAVA";

    @Column(name = "self_reported_passed", nullable = false)
    private boolean selfReportedPassed;

    @Column(columnDefinition = "text")
    private String notes;

    @Column(name = "time_spent_seconds")
    private Integer timeSpentSeconds;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();
}
