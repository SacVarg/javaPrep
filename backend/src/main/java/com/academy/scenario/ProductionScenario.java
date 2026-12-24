package com.academy.scenario;

import com.academy.common.enums.Difficulty;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

@Entity
@Table(name = "production_scenarios")
@Getter
@Setter
@NoArgsConstructor
public class ProductionScenario {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 180)
    private String slug;

    @Column(nullable = false, length = 260)
    private String title;

    @Column(nullable = false, length = 80)
    private String category;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Difficulty difficulty;

    @Column(columnDefinition = "text")
    private String summary;

    @Column(name = "problem_description", nullable = false, columnDefinition = "text")
    private String problemDescription;

    @Column(name = "symptoms_json", columnDefinition = "text")
    private String symptomsJson;

    @Column(name = "questions_to_ask_json", columnDefinition = "text")
    private String questionsToAskJson;

    @Column(name = "investigation_approach", columnDefinition = "text")
    private String investigationApproach;

    @Column(name = "tools_json", columnDefinition = "text")
    private String toolsJson;

    @Column(name = "root_causes_json", columnDefinition = "text")
    private String rootCausesJson;

    @Column(name = "troubleshooting_steps_json", columnDefinition = "text")
    private String troubleshootingStepsJson;

    @Column(columnDefinition = "text")
    private String resolution;

    @Column(columnDefinition = "text")
    private String prevention;

    @Column(name = "interview_answer", columnDefinition = "text")
    private String interviewAnswer;

    @Column(columnDefinition = "text")
    private String tags;

    @Column(name = "sort_order", nullable = false)
    private int sortOrder;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();
}
