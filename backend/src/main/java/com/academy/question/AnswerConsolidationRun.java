package com.academy.question;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

@Entity
@Table(name = "answer_consolidation_runs")
@Getter
@Setter
@NoArgsConstructor
public class AnswerConsolidationRun {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "created_by")
    private Long createdBy;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    @Column(nullable = false, length = 80)
    private String fingerprint;

    @Column(nullable = false, length = 20)
    private String status = "APPLIED";

    @Column(name = "questions_changed", nullable = false)
    private int questionsChanged;

    @Column(name = "sections_before", nullable = false)
    private int sectionsBefore;

    @Column(name = "sections_after", nullable = false)
    private int sectionsAfter;

    @Column(name = "content_chars_before", nullable = false)
    private long contentCharsBefore;

    @Column(name = "content_chars_after", nullable = false)
    private long contentCharsAfter;

    @Column(name = "rolled_back_at")
    private Instant rolledBackAt;

    @Column(name = "rolled_back_by")
    private Long rolledBackBy;
}
