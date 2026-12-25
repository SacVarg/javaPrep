package com.academy.question;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "question_cleanup_job_items")
@Getter
@Setter
@NoArgsConstructor
public class QuestionCleanupJobItem {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "job_id", nullable = false)
    private Long jobId;

    @Column(name = "question_id", nullable = false)
    private Long questionId;

    @Column(nullable = false)
    private int position;

    @Column(name = "snapshot_json", nullable = false, columnDefinition = "text")
    private String snapshotJson;
}
