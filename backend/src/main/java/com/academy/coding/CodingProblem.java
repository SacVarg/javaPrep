package com.academy.coding;

import com.academy.common.enums.Difficulty;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

@Entity
@Table(name = "coding_problems")
@Getter
@Setter
@NoArgsConstructor
public class CodingProblem {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 180)
    private String slug;

    @Column(nullable = false, length = 220)
    private String title;

    @Column(nullable = false, length = 80)
    private String topic;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Difficulty difficulty;

    @Column(nullable = false, columnDefinition = "text")
    private String description;

    @Column(columnDefinition = "text")
    private String constraints;

    @Column(name = "input_format", columnDefinition = "text")
    private String inputFormat;

    @Column(name = "output_format", columnDefinition = "text")
    private String outputFormat;

    @Column(name = "example_input", columnDefinition = "text")
    private String exampleInput;

    @Column(name = "example_output", columnDefinition = "text")
    private String exampleOutput;

    @Column(name = "hints_json", columnDefinition = "text")
    private String hintsJson;

    @Column(name = "expected_approach", columnDefinition = "text")
    private String expectedApproach;

    @Column(name = "java_solution", nullable = false, columnDefinition = "text")
    private String javaSolution;

    @Column(name = "optimized_solution", columnDefinition = "text")
    private String optimizedSolution;

    @Column(name = "time_complexity", length = 100)
    private String timeComplexity;

    @Column(name = "space_complexity", length = 100)
    private String spaceComplexity;

    @Column(name = "edge_cases_json", columnDefinition = "text")
    private String edgeCasesJson;

    @Column(columnDefinition = "text")
    private String explanation;

    @Column(name = "starter_code", columnDefinition = "text")
    private String starterCode;

    @Column(columnDefinition = "text")
    private String tags;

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
