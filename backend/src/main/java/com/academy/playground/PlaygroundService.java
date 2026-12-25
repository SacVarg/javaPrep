package com.academy.playground;

import com.academy.common.ApiException;
import com.academy.common.JsonUtils;
import com.academy.configuration.AppProperties;
import com.academy.playground.PlaygroundDtos.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Locale;
import java.util.Set;

@Service
public class PlaygroundService {

    public static final String DEFAULT_LANGUAGE = "JAVA";
    private static final Set<String> SUPPORTED_LANGUAGES = Set.of("JAVA");

    private final PlaygroundExerciseRepository exerciseRepository;
    private final PlaygroundSampleRepository sampleRepository;
    private final SandboxRunnerClient runnerClient;
    private final AppProperties properties;
    private final JsonUtils json;

    public PlaygroundService(PlaygroundExerciseRepository exerciseRepository,
                             PlaygroundSampleRepository sampleRepository,
                             SandboxRunnerClient runnerClient,
                             AppProperties properties,
                             JsonUtils json) {
        this.exerciseRepository = exerciseRepository;
        this.sampleRepository = sampleRepository;
        this.runnerClient = runnerClient;
        this.properties = properties;
        this.json = json;
    }

    @Transactional(readOnly = true)
    public List<PlaygroundExerciseSummary> list(String language) {
        String normalized = normalizeLanguage(language, false);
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
        String language = normalizeLanguage(request.language(), true);
        String code = request.code() == null ? "" : request.code();
        String stdin = request.stdin() == null ? "" : request.stdin();
        AppProperties.Playground cfg = properties.getPlayground();
        int maxCode = Math.max(1000, cfg.getMaxCodeChars());
        int maxStdin = Math.max(1000, cfg.getMaxStdinChars());
        if (code.length() > maxCode) {
            throw ApiException.badRequest("CODE_TOO_LONG",
                    "Submitted code exceeds the maximum of " + maxCode + " characters");
        }
        if (stdin.length() > maxStdin) {
            throw ApiException.badRequest("STDIN_TOO_LONG",
                    "Standard input exceeds the maximum of " + maxStdin + " characters");
        }

        Long expectedSampleId = request.sampleId();
        String expectedOutput = null;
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
        }
        if (expectedSampleId != null) {
            expectedOutput = sampleRepository.findById(expectedSampleId).map(PlaygroundSample::getExpectedOutput).orElse(null);
        } else if (request.exerciseSlug() != null && !request.exerciseSlug().isBlank()) {
            // Exercise selected without a sample means the admin/learner is running custom stdin.
            exerciseRepository.findBySlug(request.exerciseSlug())
                    .orElseThrow(() -> ApiException.notFound("Playground exercise"));
        }

        SandboxRunnerClient.RunnerResult runner = runnerClient.run(language, code, stdin);
        if (!runner.executed()) {
            boolean unavailable = "UNAVAILABLE".equals(runner.status());
            String message = unavailable
                    ? runner.message() + " Code execution requires the separate hardened sandbox service described in sandbox/README.md; "
                    + "deploy it and set PLAYGROUND_RUNNER_ENABLED=true, PLAYGROUND_RUNNER_URL and PLAYGROUND_RUNNER_TOKEN. "
                    + "The editor, stdin, sample solutions and output comparison remain available for learning."
                    : runner.message();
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

    private String normalizeLanguage(String raw, boolean required) {
        String value = raw == null || raw.isBlank() ? (required ? DEFAULT_LANGUAGE : null)
                : raw.trim().toUpperCase(Locale.ROOT);
        if (value == null) return null;
        if (!SUPPORTED_LANGUAGES.contains(value)) {
            throw ApiException.badRequest("UNSUPPORTED_LANGUAGE",
                    "Only Java (JAVA) is supported in the playground right now; the exercise and runner contracts are extensible to more languages.");
        }
        return value;
    }

    /** Normalizes line endings and trailing whitespace/newlines for forgiving output comparison. */
    public static String normalizeOutput(String value) {
        if (value == null) return "";
        String[] lines = value.replace("\r\n", "\n").replace('\r', '\n').split("\n", -1);
        StringBuilder builder = new StringBuilder();
        int start = 0;
        int end = lines.length;
        while (start < end && lines[start].stripTrailing().isEmpty()) start++;
        while (end > start && lines[end - 1].stripTrailing().isEmpty()) end--;
        for (int i = start; i < end; i++) {
            if (i > start) builder.append('\n');
            builder.append(lines[i].stripTrailing());
        }
        return builder.toString();
    }
}
