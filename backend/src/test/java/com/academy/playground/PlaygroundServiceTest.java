package com.academy.playground;

import com.academy.common.ApiException;
import com.academy.common.JsonUtils;
import com.academy.configuration.AppProperties;
import com.academy.playground.PlaygroundDtos.PlaygroundRunRequest;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

class PlaygroundServiceTest {

    private PlaygroundExerciseRepository exerciseRepository;
    private PlaygroundSampleRepository sampleRepository;
    private SandboxRunnerClient runnerClient;
    private AppProperties properties;
    private PlaygroundService service;

    @BeforeEach
    void setUp() {
        exerciseRepository = mock(PlaygroundExerciseRepository.class);
        sampleRepository = mock(PlaygroundSampleRepository.class);
        runnerClient = mock(SandboxRunnerClient.class);
        properties = new AppProperties();
        service = new PlaygroundService(exerciseRepository, sampleRepository,
                new CodeExecutionService(runnerClient, properties), new JsonUtils(new ObjectMapper()));
    }

    @Test
    void normalizeOutputIgnoresLineEndingsTrailingSpacesAndBlankEdges() {
        assertEquals("5", PlaygroundService.normalizeOutput("5\r\n"));
        assertEquals("a\n b", PlaygroundService.normalizeOutput("\na   \r\n b  \n\n"));
        assertEquals("", PlaygroundService.normalizeOutput(null));
        assertEquals("", PlaygroundService.normalizeOutput("  \n\t\n"));
        assertEquals("x\n\ny", PlaygroundService.normalizeOutput("x  \n\ny\n"));
    }

    @Test
    void disabledRunnerReturnsUnavailableWithoutExecutingOrComparing() {
        when(runnerClient.run(anyString(), anyString(), anyString(), anyString(), anyString())).thenReturn(
                SandboxRunnerClient.RunnerResult.unavailable("The isolated sandbox runner is not enabled on this deployment (PLAYGROUND_RUNNER_ENABLED=false). No code was executed."));

        var result = service.run(1L, new PlaygroundRunRequest("JAVA", "class Main {}", "", null, null));
        assertEquals("UNAVAILABLE", result.status());
        assertFalse(result.executed());
        assertFalse(result.timedOut());
        assertTrue(result.message().contains("PLAYGROUND_RUNNER_ENABLED=false"));
        assertNull(result.outputMatches());
        verifyNoInteractions(exerciseRepository, sampleRepository);
    }

    @Test
    void comparesStdoutWithExpectedSampleOutputForgivingly() {
        PlaygroundExercise exercise = new PlaygroundExercise();
        exercise.setId(7L);
        exercise.setSlug("sum-two");
        PlaygroundSample sample = new PlaygroundSample();
        sample.setId(11L);
        sample.setExerciseId(7L);
        sample.setInput("2 3\n");
        sample.setExpectedOutput("5\n");
        when(sampleRepository.findById(11L)).thenReturn(Optional.of(sample));
        when(exerciseRepository.findById(7L)).thenReturn(Optional.of(exercise));
        when(runnerClient.run(eq("JAVA"), anyString(), eq("2 3\n"), anyString(), anyString())).thenReturn(
                new SandboxRunnerClient.RunnerResult(true, "COMPLETED", "5  \r\n", "", "", 0, 42L, false, "Done."));

        var result = service.run(1L, new PlaygroundRunRequest("JAVA", "class Main {}", "2 3\n", "sum-two", 11L));
        assertTrue(result.executed());
        assertEquals("COMPLETED", result.status());
        assertEquals("5  \r\n", result.stdout());
        assertEquals("5\n", result.expectedOutput());
        assertTrue(result.outputMatches());
        assertTrue(result.comparisonMessage().toLowerCase().contains("matches"));
    }

    @Test
    void detectsMismatchedOutputCompilationFailureAndTimeout() {
        PlaygroundExercise exercise = new PlaygroundExercise();
        exercise.setId(7L);
        exercise.setSlug("sum-two");
        PlaygroundSample sample = new PlaygroundSample();
        sample.setId(11L);
        sample.setExerciseId(7L);
        sample.setExpectedOutput("5\n");
        when(sampleRepository.findById(11L)).thenReturn(Optional.of(sample));
        when(exerciseRepository.findById(7L)).thenReturn(Optional.of(exercise));

        when(runnerClient.run(anyString(), anyString(), anyString(), anyString(), anyString())).thenReturn(
                new SandboxRunnerClient.RunnerResult(true, "COMPLETED", "6\n", "", "", 0, 12L, false, "Done."));
        var wrong = service.run(1L, new PlaygroundRunRequest("JAVA", "code", "2 3\n", "sum-two", 11L));
        assertFalse(wrong.outputMatches());
        assertTrue(wrong.comparisonMessage().contains("does not match"));

        when(runnerClient.run(anyString(), anyString(), anyString(), anyString(), anyString())).thenReturn(
                new SandboxRunnerClient.RunnerResult(true, "FAILED", "", "", "Main.java:1: error: ';' expected", 1, 10L, false, "Compilation failed."));
        var compileFailed = service.run(1L, new PlaygroundRunRequest("JAVA", "bad", "", "sum-two", 11L));
        assertFalse(compileFailed.outputMatches());
        assertEquals("Main.java:1: error: ';' expected", compileFailed.compilerOutput());
        assertTrue(compileFailed.comparisonMessage().contains("Compilation failed"));

        when(runnerClient.run(anyString(), anyString(), anyString(), anyString(), anyString())).thenReturn(
                new SandboxRunnerClient.RunnerResult(true, "TIMEOUT", "", "", "", null, 5000L, true, "Execution timed out."));
        var timeout = service.run(1L, new PlaygroundRunRequest("JAVA", "while(true){}", "", "sum-two", 11L));
        assertTrue(timeout.timedOut());
        assertFalse(timeout.outputMatches());
        assertTrue(timeout.comparisonMessage().contains("timed out"));
    }

    @Test
    void rejectsUnsupportedLanguageOversizedPayloadsAndInvalidSamples() {
        ApiException language = assertThrows(ApiException.class,
                () -> service.run(1L, new PlaygroundRunRequest("PYTHON", "print(1)", "", null, null)));
        assertTrue(language.getMessage().contains("Java"));

        ApiException code = assertThrows(ApiException.class,
                () -> service.run(1L, new PlaygroundRunRequest("JAVA", "x".repeat(20_001), "", null, null)));
        assertTrue(code.getMessage().contains("maximum"));

        ApiException stdin = assertThrows(ApiException.class,
                () -> service.run(1L, new PlaygroundRunRequest("JAVA", "x", "x".repeat(20_001), null, null)));
        assertTrue(stdin.getMessage().contains("Standard input"));

        when(sampleRepository.findById(999L)).thenReturn(Optional.empty());
        assertThrows(ApiException.class,
                () -> service.run(1L, new PlaygroundRunRequest("JAVA", "code", "", null, 999L)));
        verify(runnerClient, never()).run(anyString(), anyString(), anyString(), anyString(), anyString());
    }
}
