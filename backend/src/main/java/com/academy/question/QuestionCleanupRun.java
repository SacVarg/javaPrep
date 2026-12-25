package com.academy.question;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

@Entity
@Table(name = "question_cleanup_runs")
@Getter
@Setter
@NoArgsConstructor
public class QuestionCleanupRun {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "created_by")
    private Long createdBy;

    @Column(name = "job_id")
    private Long jobId;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    @Column(nullable = false, length = 80)
    private String fingerprint;

    @Column(nullable = false, length = 20)
    private String status = "APPLIED";

    @Column(name = "archived_count", nullable = false)
    private int archivedCount;

    @Column(name = "category_change_count", nullable = false)
    private int categoryChangeCount;

    @Column(name = "exact_duplicate_count", nullable = false)
    private int exactDuplicateCount;

    @Column(name = "similar_duplicate_count", nullable = false)
    private int similarDuplicateCount;

    @Column(name = "needs_review_count", nullable = false)
    private int needsReviewCount;

    @Column(name = "plan_json", columnDefinition = "text")
    private String planJson;

    @Column(name = "changes_json", columnDefinition = "text")
    private String changesJson;

    @Column(name = "reversed_at")
    private Instant reversedAt;

    @Column(name = "reversed_by")
    private Long reversedBy;
}
