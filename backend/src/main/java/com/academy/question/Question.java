package com.academy.question;

import com.academy.common.enums.Difficulty;
import com.academy.common.enums.ExperienceLevel;
import com.academy.common.enums.QuestionType;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

@Entity
@Table(name = "questions")
@Getter
@Setter
@NoArgsConstructor
public class Question {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "subject_id", nullable = false)
    private Long subjectId;

    @Column(name = "topic_id", nullable = false)
    private Long topicId;

    @Column(name = "subtopic_id")
    private Long subtopicId;

    @Column(nullable = false, unique = true, length = 180)
    private String slug;

    @Column(nullable = false, length = 500)
    private String title;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Difficulty difficulty;

    @Enumerated(EnumType.STRING)
    @Column(name = "experience_level", nullable = false, length = 20)
    private ExperienceLevel experienceLevel;

    @Enumerated(EnumType.STRING)
    @Column(name = "question_type", nullable = false, length = 30)
    private QuestionType questionType;

    @Column(name = "java_version", length = 80)
    private String javaVersion;

    @Column(name = "spring_version", length = 80)
    private String springVersion;

    @Column(columnDefinition = "text")
    private String tags;

    @Column(name = "practical_example", columnDefinition = "text")
    private String practicalExample;

    @Column(name = "code_example", columnDefinition = "text")
    private String codeExample;

    @Column(name = "common_mistakes", columnDefinition = "text")
    private String commonMistakes;

    @Column(name = "interviewer_expectations", columnDefinition = "text")
    private String interviewerExpectations;

    @Column(name = "references_json", columnDefinition = "text")
    private String referencesJson;

    @Column(name = "publication_status", nullable = false, length = 20)
    private String publicationStatus = "PUBLISHED";

    @Column(name = "frequently_asked", nullable = false)
    private boolean frequentlyAsked;

    @Column(name = "source_resource_id")
    private Long sourceResourceId;

    @Column(name = "ingestion_job_id")
    private Long ingestionJobId;

    @Column(name = "sort_order", nullable = false)
    private int sortOrder;

    @Column(name = "archived_at")
    private Instant archivedAt;

    @Column(name = "archived_by")
    private Long archivedBy;

    @Column(name = "archived_by_run_id")
    private Long archivedByRunId;

    @Column(name = "archive_reason", length = 120)
    private String archiveReason;

    @Column(name = "similarity_warning", columnDefinition = "text")
    private String similarityWarning;

    @Column(name = "answers_consolidated_at")
    private Instant answersConsolidatedAt;

    @Column(name = "answers_consolidated_run_id")
    private Long answersConsolidatedRunId;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    @PreUpdate
    void preUpdate() {
        updatedAt = Instant.now();
    }

    public boolean isPublished() {
        return "PUBLISHED".equals(publicationStatus);
    }

    public boolean isArchived() {
        return archivedAt != null;
    }
}
