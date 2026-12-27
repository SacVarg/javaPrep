package com.academy.question;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

@Entity
@Table(name = "answer_consolidation_items")
@Getter
@Setter
@NoArgsConstructor
public class AnswerConsolidationItem {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "run_id", nullable = false)
    private Long runId;

    @Column(name = "question_id", nullable = false)
    private Long questionId;

    @Column(name = "question_slug", nullable = false, length = 180)
    private String questionSlug;

    @Column(name = "question_title", nullable = false, length = 500)
    private String questionTitle;

    @Column(name = "original_quick", nullable = false, columnDefinition = "text")
    private String originalQuick = "";

    @Column(name = "original_detailed", nullable = false, columnDefinition = "text")
    private String originalDetailed = "";

    @Column(name = "original_real_world", nullable = false, columnDefinition = "text")
    private String originalRealWorld = "";

    @Column(name = "consolidated_quick", nullable = false, columnDefinition = "text")
    private String consolidatedQuick = "";

    @Column(name = "consolidated_detailed", nullable = false, columnDefinition = "text")
    private String consolidatedDetailed = "";

    @Column(name = "consolidated_real_world", nullable = false, columnDefinition = "text")
    private String consolidatedRealWorld = "";

    @Column(name = "removed_blocks", nullable = false)
    private int removedBlocks;

    @Column(columnDefinition = "text")
    private String reasons;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "rolled_back_at")
    private Instant rolledBackAt;
}
