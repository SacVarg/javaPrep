package com.academy.resource;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

@Entity
@Table(name = "resource_ingestion_jobs")
@Getter
@Setter
@NoArgsConstructor
public class ResourceIngestionJob {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 1000)
    private String url;

    @Column(nullable = false, length = 20)
    private String status = "PENDING";

    @Column(name = "error_message", columnDefinition = "text")
    private String errorMessage;

    @Column(name = "http_status")
    private Integer httpStatus;

    @Column(name = "content_type", length = 160)
    private String contentType;

    @Column(length = 300)
    private String title;

    @Column(columnDefinition = "text")
    private String summary;

    @Column(name = "resource_id")
    private Long resourceId;

    @Column(name = "requested_by")
    private Long requestedBy;

    @Column(name = "subject_id")
    private Long subjectId;

    @Column(name = "topic_label", length = 140)
    private String topicLabel;

    @Column(name = "generation_status", nullable = false, length = 20)
    private String generationStatus = "NOT_STARTED";

    @Column(name = "generation_message", columnDefinition = "text")
    private String generationMessage;

    @Column(name = "question_count", nullable = false)
    private int questionCount;

    @Column(name = "approved_at")
    private Instant approvedAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "started_at")
    private Instant startedAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    @jakarta.persistence.PreUpdate
    void onUpdate() {
        updatedAt = Instant.now();
    }
}
