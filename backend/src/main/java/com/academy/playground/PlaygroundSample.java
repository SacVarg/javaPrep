package com.academy.playground;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "playground_samples")
@Getter
@Setter
@NoArgsConstructor
public class PlaygroundSample {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "exercise_id", nullable = false)
    private Long exerciseId;

    @Column(nullable = false, columnDefinition = "text")
    private String input = "";

    @Column(name = "expected_output", nullable = false, columnDefinition = "text")
    private String expectedOutput;

    @Column(columnDefinition = "text")
    private String explanation;

    @Column(name = "sort_order", nullable = false)
    private int sortOrder;
}
