package com.academy.question;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "question_cleanup_job_pairs")
@Getter
@Setter
@NoArgsConstructor
public class QuestionCleanupJobPair {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "job_id", nullable = false)
    private Long jobId;

    @Column(name = "pair_order", nullable = false)
    private long pairOrder;

    @Column(name = "first_id", nullable = false)
    private Long firstId;

    @Column(name = "second_id", nullable = false)
    private Long secondId;

    @Column(name = "exact_match", nullable = false)
    private boolean exact;

    @Column(name = "similar_match", nullable = false)
    private boolean similar;

    @Column(nullable = false)
    private double score;

    @Column(name = "reasons_json", columnDefinition = "text")
    private String reasonsJson;
}
