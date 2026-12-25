package com.academy.playground;

import com.academy.common.enums.Difficulty;

import java.util.List;

public final class PlaygroundDtos {

    private PlaygroundDtos() {
    }

    public record PlaygroundExerciseSummary(
            Long id, String slug, String title, String language, Difficulty difficulty,
            String topic, String summary, int sampleCount
    ) {
    }

    public record PlaygroundSampleDto(
            Long id, String input, String expectedOutput, String explanation
    ) {
    }

    public record PlaygroundExerciseDetail(
            Long id, String slug, String title, String language, Difficulty difficulty, String topic,
            String description, String starterCode, String solutionCode, List<String> hints,
            List<PlaygroundSampleDto> samples
    ) {
    }

    public record PlaygroundRunRequest(
            String language, String code, String stdin, String exerciseSlug, Long sampleId
    ) {
    }

    public record PlaygroundRunResult(
            String status, String language, String stdout, String stderr, String compilerOutput,
            Integer exitCode, long durationMs, boolean timedOut, boolean executed,
            String expectedOutput, Boolean outputMatches, String comparisonMessage,
            String message
    ) {
    }
}
