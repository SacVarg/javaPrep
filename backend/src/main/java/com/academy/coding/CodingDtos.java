package com.academy.coding;

import com.academy.common.enums.Difficulty;
import com.academy.common.enums.ProgressStatus;
import com.academy.learning.ProgressDto;

import java.util.List;

public final class CodingDtos {

    private CodingDtos() {
    }

    public record CodingProblemSummary(
            Long id, String slug, String title, String topic, Difficulty difficulty, List<String> tags,
            ProgressStatus status, boolean bookmarked
    ) {
    }

    public record TestCaseDto(String input, String expectedOutput, String explanation) {
    }

    public record CodingProblemDetail(
            Long id, String slug, String title, String topic, Difficulty difficulty, String description,
            String constraints, String inputFormat, String outputFormat, String exampleInput, String exampleOutput,
            String starterCode, List<String> hints, String expectedApproach, String timeComplexity, String spaceComplexity,
            List<String> edgeCases, String explanation, List<TestCaseDto> testCases, List<String> tags,
            ProgressDto progress, boolean bookmarked, String note,
            String javaSolution, String optimizedSolution
    ) {
    }

    public record CodingAttemptRequest(String code, Boolean selfReportedPassed, String notes, Integer timeSpentSeconds) {
    }

    public record CodingAttemptResult(Long attemptId, ProgressDto progress) {
    }

    /**
     * Empty-test-case mode runs every seeded sample test case. Providing stdin
     * (or expectedOutput) runs a single custom-input attempt and optionally
     * compares stdout with the expected output.
     */
    public record CodingRunRequest(String code, String stdin, String expectedOutput) {
        public CodingRunRequest(String code) {
            this(code, null, null);
        }
    }

    public record CodingTestCaseRun(
            int index, String input, String expectedOutput, String actualOutput, String stderr,
            String compilerOutput, Integer exitCode, long durationMs, boolean timedOut,
            boolean passed, boolean skipped, String message
    ) {
    }

    public record CodingRunResult(
            String status, String language, boolean executed, String compilerOutput, long durationMs,
            int passedCount, int totalCount, boolean allPassed, boolean timedOut,
            List<CodingTestCaseRun> cases, String message
    ) {
    }

    public record SqlExerciseSummary(
            Long id, String slug, String title, Difficulty difficulty, String topic, ProgressStatus status,
            boolean bookmarked
    ) {
    }

    public record SqlExerciseDetail(
            Long id, String slug, String title, Difficulty difficulty, String topic, String description,
            String schemaSql, String sampleDataSql, String expectedResult, String hint, String solutionSql,
            String explanation, ProgressDto progress, boolean bookmarked, String note
    ) {
    }
}
