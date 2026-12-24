package com.academy.coding;

import com.academy.common.enums.Difficulty;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "sql_exercises")
@Getter
@Setter
@NoArgsConstructor
public class SqlExercise {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 180)
    private String slug;

    @Column(nullable = false, length = 220)
    private String title;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Difficulty difficulty;

    @Column(nullable = false, length = 80)
    private String topic;

    @Column(nullable = false, columnDefinition = "text")
    private String description;

    @Column(name = "schema_sql", columnDefinition = "text")
    private String schemaSql;

    @Column(name = "sample_data_sql", columnDefinition = "text")
    private String sampleDataSql;

    @Column(name = "expected_result", columnDefinition = "text")
    private String expectedResult;

    @Column(columnDefinition = "text")
    private String hint;

    @Column(name = "solution_sql", nullable = false, columnDefinition = "text")
    private String solutionSql;

    @Column(columnDefinition = "text")
    private String explanation;

    @Column(name = "sort_order", nullable = false)
    private int sortOrder;
}
