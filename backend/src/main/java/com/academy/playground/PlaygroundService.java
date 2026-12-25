package com.academy.playground;

import com.academy.common.ApiException;
import com.academy.common.JsonUtils;
import com.academy.playground.PlaygroundDtos.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class PlaygroundService {

    public static final String DEFAULT_LANGUAGE = CodeExecutionService.DEFAULT_LANGUAGE;

    private final PlaygroundExerciseRepository exerciseRepository;
    private final PlaygroundSampleRepository sampleRepository;
    private final CodeExecutionService executionService;
    private final JsonUtils json;

    public PlaygroundService(PlaygroundExerciseRepository exerciseRepository,
                             PlaygroundSampleRepository sampleRepository,
                             CodeExecutionService executionService,
                             JsonUtils json) {
        this.exerciseRepository = exerciseRepository;
        this.sampleRepository = sampleRepository;
        this.executionService = executionService;
        this.json = json;
    }

    @Transactional(readOnly = true)
    public List<PlaygroundExerciseSummary> list(String language) {
        String normalized = executionService.normalizeLanguage(language, false);
        List<PlaygroundExercise> exercises = normalized == null
                ? exerciseRepository.findAllByOrderBySortOrderAscIdAsc()
                : exerciseRepository.findByLanguageOrderBySortOrderAscIdAsc(normalized);
        return exercises.stream().map(e -> {
            List<PlaygroundSample> samples = sampleRepository.findByExerciseIdOrderBySortOrderAscIdAsc(e.getId());
            String summary = e.getDescription() == null ? "" : e.getDescription().split("\\n\\s*\\n", 2)[0];
            if (summary.length() > 220) summary = summary.substring(0, 220) + "…";
            return new PlaygroundExerciseSummary(e.getId(), e.getSlug(), e.getTitle(), e.getLanguage(),
                    e.getDifficulty(), e.getTopic(), summary, samples.size());
        }).toList();
    }

    @Transactional(readOnly = true)
    public PlaygroundExerciseDetail get(String slug) {
        PlaygroundExercise e = exerciseRepository.findBySlug(slug)
                .orElseThrow(() -> ApiException.notFound("Playground exercise"));
        return toDetail(e);
    }

    private PlaygroundExerciseDetail toDetail(PlaygroundExercise e) {
        List<PlaygroundSampleDto> samples = sampleRepository.findByExerciseIdOrderBySortOrderAscIdAsc(e.getId())
                .stream().map(s -> new PlaygroundSampleDto(s.getId(), s.getInput(), s.getExpectedOutput(),
                        s.getExplanation())).toList();
        return new PlaygroundExerciseDetail(e.getId(), e.getSlug(), e.getTitle(), e.getLanguage(),
                e.getDifficulty(), e.getTopic(), e.getDescription(), e.getStarterCode(), e.getSolutionCode(),
                json.stringList(e.getHintsJson()), samples);
    }

    public PlaygroundRunResult run(Long userId, PlaygroundRunRequest request) {
        if (request == null) throw ApiException.badRequest("INVALID_REQUEST", "Run request payload is required");
        String code = request.code() == null ? "" : request.code();
        String stdin = request.stdin() == null ? "" : request.stdin();
        executionService.validateSubmission(request.language(), code, stdin);
        String language = executionService.normalizeLanguage(request.language(), true);

        Long expectedSampleId = request.sampleId();
        if (expectedSampleId != null) {
            PlaygroundSample sample = sampleRepository.findById(expectedSampleId)
                    .orElseThrow(() -> ApiException.badRequest("INVALID_SAMPLE", "Sample not found"));
            PlaygroundExercise exercise = exerciseRepository.findById(sample.getExerciseId()).orElse(null);
            if (exercise == null) {
                throw ApiException.badRequest("INVALID_SAMPLE", "Sample is not linked to an exercise");
            }
            if (request.exerciseSlug() != null && !request.exerciseSlug().isBlank()
                    && !exercise.getSlug().equals(request.exerciseSlug())) {
                throw ApiException.badRequest("INVALID_SAMPLE", "The selected sample does not belong to this exercise");
            }
        } else if (request.exerciseSlug() != null && !request.exerciseSlug().isBlank()) {
            // Exercise selected without a sample means the learner is running custom stdin.
            exerciseRepository.findBySlug(request.exerciseSlug())
                    .orElseThrow(() -> ApiException.notFound("Playground exercise"));
        }
        String expectedOutput = expectedSampleId == null ? null
                : sampleRepository.findById(expectedSampleId).map(PlaygroundSample::getExpectedOutput).orElse(null);

        SandboxRunnerClient.RunnerResult runner = executionService.executeJava(code, stdin,
                CodeExecutionService.DEFAULT_FILE_NAME, CodeExecutionService.DEFAULT_MAIN_CLASS);
        if (!runner.executed()) {
            boolean unavailable = "UNAVAILABLE".equals(runner.status());
            String message = unavailable ? CodeExecutionService.unavailableMessage(runner.message()) : runner.message();
            return new PlaygroundRunResult(runner.status(), language, "", "", "", null, 0,
                    false, false, expectedOutput, null,
                    expectedOutput == null ? null : "Not compared because no code was executed.",
                    message);
        }

        Boolean outputMatches = null;
        String comparisonMessage = null;
        if (expectedOutput != null) {
            if (runner.timedOut()) {
                outputMatches = false;
                comparisonMessage = "Execution timed out before producing output to compare with the expected output.";
            } else if (runner.compilerOutput() != null && !runner.compilerOutput().isBlank()) {
                outputMatches = false;
                comparisonMessage = "Compilation failed, so stdout does not match the expected output.";
            } else {
                outputMatches = normalizeOutput(runner.stdout()).equals(normalizeOutput(expectedOutput));
                comparisonMessage = outputMatches
                        ? "Your output matches the expected output."
                        : "Your output does not match the expected output. Compare stdout with the sample expected output.";
            }
        }
        return new PlaygroundRunResult(runner.status(), language, runner.stdout(), runner.stderr(),
                runner.compilerOutput(), runner.exitCode(), runner.durationMs(), runner.timedOut(), true,
                expectedOutput, outputMatches, comparisonMessage, runner.message());
    }

    /** @deprecated use {@link CodeExecutionService#normalizeOutput(String)}. */
    public static String normalizeOutput(String value) {
        return CodeExecutionService.normalizeOutput(value);
    }
}
