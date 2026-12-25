package com.academy.coding;

import com.academy.coding.CodingDtos.CodingRunRequest;
import com.academy.coding.CodingDtos.CodingRunResult;
import com.academy.common.ApiException;
import com.academy.common.JsonUtils;
import com.academy.configuration.AppProperties;
import com.academy.learning.ProgressService;
import com.academy.learning.UserProgressRepository;
import com.academy.playground.CodeExecutionService;
import com.academy.playground.SandboxRunnerClient;
import com.academy.user.BookmarkRepository;
import com.academy.user.PersonalNoteRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.*;

class CodingServiceExecutionTest {

    private CodingProblemRepository problemRepository;
    private CodingTestCaseRepository testCaseRepository;
    private SandboxRunnerClient runnerClient;
    private CodingService service;

    @BeforeEach
    void setUp() {
        problemRepository = mock(CodingProblemRepository.class);
        testCaseRepository = mock(CodingTestCaseRepository.class);
        runnerClient = mock(SandboxRunnerClient.class);
        AppProperties properties = new AppProperties();
        properties.getPlayground().setRunnerEnabled(true);
        properties.getPlayground().setRunnerUrl("https://runner.example");
        properties.getPlayground().setRunnerToken("0123456789abcdef-strong-token");
        CodeExecutionService executionService = new CodeExecutionService(runnerClient, properties);
        service = new CodingService(problemRepository, testCaseRepository, mock(CodingAttemptRepository.class),
                mock(SqlExerciseRepository.class), mock(UserProgressRepository.class),
                mock(BookmarkRepository.class), mock(PersonalNoteRepository.class),
                mock(ProgressService.class), executionService, new JsonUtils(new ObjectMapper()));
    }

    private CodingProblem problem(String slug) {
        CodingProblem problem = new CodingProblem();
        problem.setId(1L);
        problem.setSlug(slug);
        when(problemRepository.findBySlug(slug)).thenReturn(java.util.Optional.of(problem));
        return problem;
    }

    private CodingTestCase testCase(long id, String input, String expected, int order) {
        CodingTestCase tc = new CodingTestCase();
        tc.setId(id);
        tc.setProblemId(1L);
        tc.setInput(input);
        tc.setExpectedOutput(expected);
        tc.setSortOrder(order);
        return tc;
    }

    @Test
    void runsEverySampleCaseThroughTheSharedRunnerAndReportsPasses() {
        problem("two-sum");
        when(testCaseRepository.findByProblemIdOrderBySortOrderAsc(1L)).thenReturn(List.of(
                testCase(1, "2 7 11 15\n9", "0 1", 1),
                testCase(2, "3 2 4\n6", "1 2", 2)));
        when(runnerClient.run(eq("JAVA"), contains("class Solution"), eq("2 7 11 15\n9"), eq("Solution.java"), eq("Main")))
                .thenReturn(new SandboxRunnerClient.RunnerResult(true, "COMPLETED", "0 1\n", "", "",
                        0, 55, false, "Executed in the isolated sandbox."));
        when(runnerClient.run(eq("JAVA"), contains("class Solution"), eq("3 2 4\n6"), eq("Solution.java"), eq("Main")))
                .thenReturn(new SandboxRunnerClient.RunnerResult(true, "COMPLETED", "2 1\n", "", "",
                        0, 45, false, "Executed in the isolated sandbox."));

        CodingRunResult result = service.runProblem("two-sum", new CodingRunRequest("public class Solution {}"));
        assertTrue(result.executed());
        assertEquals("COMPLETED", result.status());
        assertEquals(2, result.totalCount());
        assertEquals(2, result.passedCount());
        assertTrue(result.allPassed());
        assertEquals(100, result.durationMs());
        assertTrue(result.cases().stream().allMatch(CodingDtos.CodingTestCaseRun::passed));
        assertTrue(result.cases().get(0).actualOutput().contains("0 1"));
        verify(runnerClient).run(eq("JAVA"), contains("class Main"), eq("2 7 11 15\n9"), eq("Solution.java"), eq("Main"));
    }

    @Test
    void compileFailureStopsExecutionAndMarksRemainingCasesNotRun() {
        problem("two-sum");
        when(testCaseRepository.findByProblemIdOrderBySortOrderAsc(1L)).thenReturn(List.of(
                testCase(1, "2 7 11 15\n9", "0 1", 1),
                testCase(2, "3 2 4\n6", "1 2", 2)));
        when(runnerClient.run(anyString(), anyString(), anyString(), anyString(), anyString()))
                .thenReturn(new SandboxRunnerClient.RunnerResult(true, "FAILED", "", "",
                        "Solution.java:1: error: ';' expected", 1, 20, false, "Compilation failed."));

        CodingRunResult result = service.runProblem("two-sum", new CodingRunRequest("bad code"));
        assertEquals("FAILED", result.status());
        assertEquals(0, result.passedCount());
        assertEquals(2, result.totalCount());
        assertFalse(result.cases().get(0).passed());
        assertFalse(result.cases().get(0).skipped());
        assertTrue(result.cases().get(1).skipped());
        assertTrue(result.compilerOutput().contains("';' expected"));
        verify(runnerClient, times(1)).run(anyString(), anyString(), anyString(), anyString(), anyString());
    }

    @Test
    void timeoutStopsExecutionAndMarksRemainingCasesSkipped() {
        problem("two-sum");
        when(testCaseRepository.findByProblemIdOrderBySortOrderAsc(1L)).thenReturn(List.of(
                testCase(1, "2 7 11 15\n9", "0 1", 1),
                testCase(2, "3 2 4\n6", "1 2", 2)));
        when(runnerClient.run(anyString(), anyString(), anyString(), anyString(), anyString()))
                .thenReturn(new SandboxRunnerClient.RunnerResult(true, "TIMEOUT", "", "",
                        "", null, 5000, true, "Execution exceeded the 5s limit and was terminated."));

        CodingRunResult result = service.runProblem("two-sum", new CodingRunRequest("while (true) {}"));
        assertEquals("TIMEOUT", result.status());
        assertTrue(result.timedOut());
        assertTrue(result.cases().get(0).timedOut());
        assertTrue(result.cases().get(1).skipped());
        verify(runnerClient, times(1)).run(anyString(), anyString(), anyString(), anyString(), anyString());
    }

    @Test
    void reportsUnavailableWithoutRunningAnyCase() {
        problem("two-sum");
        when(testCaseRepository.findByProblemIdOrderBySortOrderAsc(1L)).thenReturn(List.of(
                testCase(1, "2 7 11 15\n9", "0 1", 1)));
        when(runnerClient.run(anyString(), anyString(), anyString(), anyString(), anyString()))
                .thenReturn(SandboxRunnerClient.RunnerResult.unavailable(
                        "The isolated sandbox runner is not enabled on this deployment (PLAYGROUND_RUNNER_ENABLED=false). No code was executed."));

        CodingRunResult result = service.runProblem("two-sum", new CodingRunRequest("class Solution {}"));
        assertEquals("UNAVAILABLE", result.status());
        assertFalse(result.executed());
        assertTrue(result.cases().isEmpty());
        assertTrue(result.message().contains("PLAYGROUND_RUNNER_ENABLED=false"));
        verify(runnerClient, times(1)).run(anyString(), anyString(), anyString(), anyString(), anyString());
    }

    @Test
    void acceptsAnyOrderForOrderInsensitiveCodingProblems() {
        problem("top-k-frequent-elements");
        when(testCaseRepository.findByProblemIdOrderBySortOrderAsc(1L)).thenReturn(List.of(
                testCase(1, "1 1 1 2 2 3\n2", "1 2", 1)));
        when(runnerClient.run(anyString(), anyString(), eq("1 1 1 2 2 3\n2"), eq("Solution.java"), eq("Main")))
                .thenReturn(new SandboxRunnerClient.RunnerResult(true, "COMPLETED", "2 1\n", "", "",
                        0, 30, false, "Executed in the isolated sandbox."));

        CodingRunResult result = service.runProblem("top-k-frequent-elements",
                new CodingRunRequest("public class Solution {}"));
        assertTrue(result.allPassed());
        assertEquals(1, result.passedCount());
    }

    @Test
    void validatesPayloadAndProblemExistence() {
        when(problemRepository.findBySlug("does-not-exist")).thenReturn(java.util.Optional.empty());
        assertThrows(ApiException.class, () -> service.runProblem("does-not-exist", new CodingRunRequest("code")));

        problem("two-sum");
        ApiException tooLong = assertThrows(ApiException.class,
                () -> service.runProblem("two-sum", new CodingRunRequest("x".repeat(20_001))));
        assertTrue(tooLong.getMessage().contains("maximum"));
        assertThrows(ApiException.class, () -> service.runProblem("two-sum", null));
        verifyNoInteractions(runnerClient);
    }
}
