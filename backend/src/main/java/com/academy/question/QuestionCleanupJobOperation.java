package com.academy.question;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

@Entity
@Table(name = "question_cleanup_job_operations")
@Getter
@Setter
@NoArgsConstructor
public class QuestionCleanupJobOperation {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "job_id", nullable = false)
    private Long jobId;

    @Column(name = "op_index", nullable = false)
    private int opIndex;

    @Column(name = "op_type", nullable = false, length = 20)
    private String opType;

    @Column(name = "question_id", nullable = false)
    private Long questionId;

    @Column(name = "payload_json", nullable = false, columnDefinition = "text")
    private String payloadJson;

    @Column(nullable = false, length = 20)
    private String status = "PENDING";

    @Column(name = "processed_at")
    private Instant processedAt;
}
