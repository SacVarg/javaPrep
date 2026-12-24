package com.academy.systemdesign;

import com.academy.common.enums.Difficulty;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

@Entity
@Table(name = "system_design_problems")
@Getter
@Setter
@NoArgsConstructor
public class SystemDesignProblem {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 180)
    private String slug;

    @Column(nullable = false, length = 220)
    private String title;

    @Column(nullable = false, length = 10)
    private String category;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Difficulty difficulty;

    @Column(columnDefinition = "text")
    private String summary;

    @Column(name = "requirements_json", columnDefinition = "text")
    private String requirementsJson;

    @Column(name = "non_functional_requirements_json", columnDefinition = "text")
    private String nonFunctionalRequirementsJson;

    @Column(name = "capacity_estimation", columnDefinition = "text")
    private String capacityEstimation;

    @Column(name = "architecture_diagram", columnDefinition = "text")
    private String architectureDiagram;

    @Column(name = "api_design", columnDefinition = "text")
    private String apiDesign;

    @Column(name = "database_design", columnDefinition = "text")
    private String databaseDesign;

    @Column(columnDefinition = "text")
    private String components;

    @Column(name = "data_flow", columnDefinition = "text")
    private String dataFlow;

    @Column(name = "scaling_strategy", columnDefinition = "text")
    private String scalingStrategy;

    @Column(name = "failure_handling", columnDefinition = "text")
    private String failureHandling;

    @Column(columnDefinition = "text")
    private String security;

    @Column(columnDefinition = "text")
    private String bottlenecks;

    @Column(name = "trade_offs", columnDefinition = "text")
    private String tradeOffs;

    @Column(name = "patterns_json", columnDefinition = "text")
    private String patternsJson;

    @Column(name = "java_implementation", columnDefinition = "text")
    private String javaImplementation;

    @Column(name = "sort_order", nullable = false)
    private int sortOrder;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    @PreUpdate
    void preUpdate() {
        updatedAt = Instant.now();
    }
}
