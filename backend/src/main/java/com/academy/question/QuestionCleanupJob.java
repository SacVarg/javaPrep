package com.academy.question;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

@Entity
@Table(name = "question_cleanup_jobs")
@Getter
@Setter
@NoArgsConstructor
public class QuestionCleanupJob {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "created_by")
    private Long createdBy;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    @Column(name = "started_at")
    private Instant startedAt;

    @Column(name = "analysis_completed_at")
    private Instant analysisCompletedAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    @Column(nullable = false, length = 30)
    private String status = "QUEUED";

    @Column(nullable = false, length = 30)
    private String phase = "SNAPSHOT";

    @Column(length = 80)
    private String fingerprint;

    @Column(name = "batch_size", nullable = false)
    private int batchSize = 25;

    @Column(name = "pair_batch_size", nullable = false)
    private int pairBatchSize = 500;

    @Column(name = "snapshot_cursor", nullable = false)
    private long snapshotCursor;

    @Column(name = "compare_i", nullable = false)
    private int compareI;

    @Column(name = "compare_j", nullable = false)
    private int compareJ = 1;

    @Column(name = "total_questions", nullable = false)
    private int totalQuestions;

    @Column(name = "processed_questions", nullable = false)
    private int processedQuestions;

    @Column(name = "progress_percent", nullable = false)
    private int progressPercent;

    @Column(name = "total_pairs", nullable = false)
    private long totalPairs;

    @Column(name = "pairs_scanned", nullable = false)
    private long pairsScanned;

    @Column(name = "duplicate_groups_count", nullable = false)
    private int duplicateGroupsCount;

    @Column(name = "duplicates_to_archive", nullable = false)
    private int duplicatesToArchive;

    @Column(name = "category_corrections_count", nullable = false)
    private int categoryCorrectionsCount;

    @Column(name = "needs_review_count", nullable = false)
    private int needsReviewCount;

    @Column(name = "error_count", nullable = false)
    private int errorCount;

    @Column(name = "last_error", columnDefinition = "text")
    private String lastError;

    @Column(name = "plan_json", columnDefinition = "text")
    private String planJson;

    @Column(name = "apply_phase", length = 30)
    private String applyPhase;

    @Column(name = "apply_total", nullable = false)
    private int applyTotal;

    @Column(name = "apply_processed", nullable = false)
    private int applyProcessed;

    @Column(name = "archived_applied_count", nullable = false)
    private int archivedAppliedCount;

    @Column(name = "category_changes_applied_count", nullable = false)
    private int categoryChangesAppliedCount;

    @Column(name = "run_id")
    private Long runId;

    @Column(name = "result_message", columnDefinition = "text")
    private String resultMessage;

    @Column(name = "lease_owner", length = 120)
    private String leaseOwner;

    @Column(name = "lease_until")
    private Instant leaseUntil;

    @Column(name = "auto_resume", nullable = false)
    private boolean autoResume;

    @PreUpdate
    void preUpdate() {
        updatedAt = Instant.now();
    }
}
