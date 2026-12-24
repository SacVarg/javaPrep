package com.academy.resource;

import com.academy.common.enums.ResourceSourceType;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

@Entity
@Table(name = "learning_resources")
@Getter
@Setter
@NoArgsConstructor
public class LearningResource {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 768)
    private String url;

    @Column(nullable = false, length = 300)
    private String title;

    @Column(length = 160)
    private String publisher;

    @Column(length = 160)
    private String author;

    @Column(name = "publication_date", length = 60)
    private String publicationDate;

    @Column(name = "retrieved_at", nullable = false)
    private Instant retrievedAt = Instant.now();

    @Column(name = "subject_id")
    private Long subjectId;

    @Column(name = "topic_label", length = 140)
    private String topicLabel;

    @Column(columnDefinition = "text")
    private String summary;

    @Enumerated(EnumType.STRING)
    @Column(name = "source_type", nullable = false, length = 20)
    private ResourceSourceType sourceType = ResourceSourceType.EDUCATIONAL;

    @Column(name = "is_verified", nullable = false)
    private boolean verified = true;

    @Column(columnDefinition = "text")
    private String attribution;

    @Column(name = "created_by")
    private Long createdBy;

    @Column(name = "extracted_content", columnDefinition = "text")
    private String extractedContent;

    @Column(name = "publication_status", nullable = false, length = 20)
    private String publicationStatus = "PUBLISHED";

    @Column(name = "ingestion_job_id")
    private Long ingestionJobId;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    public boolean isPublished() {
        return "PUBLISHED".equals(publicationStatus);
    }
}
