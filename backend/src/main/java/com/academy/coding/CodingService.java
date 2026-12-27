package com.academy.coding;

import com.academy.coding.CodingDtos.*;
import com.academy.common.ApiException;
import com.academy.common.JsonUtils;
import com.academy.common.PageResponse;
import com.academy.common.enums.Difficulty;
import com.academy.common.enums.EntityType;
import com.academy.common.enums.ProgressStatus;
import com.academy.learning.ProgressDto;
import com.academy.learning.ProgressService;
import com.academy.learning.UserProgress;
import com.academy.learning.UserProgressRepository;
import com.academy.playground.CodeExecutionService;
import com.academy.playground.SandboxRunnerClient;
import com.academy.user.BookmarkRepository;
import com.academy.user.PersonalNoteRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

@Service
public class CodingService {

    private final CodingProblemRepository problemRepository;
    private final CodingTestCaseRepository testCaseRepository;
    private final CodingAttemptRepository attemptRepository;
    private final SqlExerciseRepository sqlExerciseRepository;
    private final UserProgressRepository progressRepository;
    private final BookmarkRepository bookmarkRepository;
    private final PersonalNoteRepository noteRepository;
    private final ProgressService progressService;
    private final CodeExecutionService executionService;
    private final JsonUtils json;

    public CodingService(CodingProblemRepository problemRepository, CodingTestCaseRepository testCaseRepository,
                         CodingAttemptRepository attemptRepository, SqlExerciseRepository sqlExerciseRepository,
                         UserProgressRepository progressRepository, BookmarkRepository bookmarkRepository,
                         PersonalNoteRepository noteRepository, ProgressService progressService,
                         CodeExecutionService executionService, JsonUtils json) {
        this.problemRepository = problemRepository;
        this.testCaseRepository = testCaseRepository;
        this.attemptRepository = attemptRepository;
        this.sqlExerciseRepository = sqlExerciseRepository;
        this.progressRepository = progressRepository;
        this.bookmarkRepository = bookmarkRepository;
        this.noteRepository = noteRepository;
        this.progressService = progressService;
        this.executionService = executionService;
        this.json = json;
    }

    @Transactional(readOnly = true)
    public PageResponse<CodingProblemSummary> listProblems(Long userId, Difficulty difficulty, String topic,
                                                          String statusFilter, String search, int page, int size) {
        Map<Long, ProgressStatus> progress = progressMap(userId, EntityType.CODING_PROBLEM);
        Set<Long> bookmarked = bookmarkIds(userId, EntityType.CODING_PROBLEM);
        String needle = search == null ? "" : search.trim().toLowerCase(Locale.ROOT);
        ProgressStatus desired = parseStatus(statusFilter);
        List<CodingProblemSummary> all = new ArrayList<>();
        for (CodingProblem p : problemRepository.findAllByOrderBySortOrderAsc()) {
            ProgressStatus ps = progress.getOrDefault(p.getId(), ProgressStatus.NOT_STARTED);
            if (difficulty != null && p.getDifficulty() != difficulty) continue;
            if (topic != null && !topic.isBlank() && !p.getTopic().equalsIgnoreCase(topic)) continue;
            if (desired != null && ps != desired) continue;
            if (!needle.isEmpty() && !(p.getTitle().toLowerCase(Locale.ROOT).contains(needle)
                    || p.getTopic().toLowerCase(Locale.ROOT).contains(needle)
                    || (p.getTags() != null && p.getTags().toLowerCase(Locale.ROOT).contains(needle)))) continue;
            all.add(new CodingProblemSummary(p.getId(), p.getSlug(), p.getTitle(), p.getTopic(), p.getDifficulty(),
                    json.stringList(p.getTags()), ps, bookmarked.contains(p.getId())));
        }
        return PageResponse.slice(all, page, size);
    }

    @Transactional(readOnly = true)
    public List<String> topics() {
        return problemRepository.findAllByOrderBySortOrderAsc().stream().map(CodingProblem::getTopic).distinct().toList();
    }

    @Transactional(readOnly = true)
    public CodingProblemDetail getProblem(Long userId, String slug, boolean includeSolution) {
        CodingProblem p = problemRepository.findBySlug(slug).orElseThrow(() -> ApiException.notFound("Coding problem"));
        List<TestCaseDto> testCases = testCaseRepository.findByProblemIdOrderBySortOrderAsc(p.getId()).stream()
                .map(t -> new TestCaseDto(t.getInput(), t.getExpectedOutput(), t.getExplanation())).toList();
        ProgressDto progress = progressService.getProgress(userId, EntityType.CODING_PROBLEM, p.getId());
        boolean bookmarked = bookmarkRepository.existsByUserIdAndEntityTypeAndEntityId(userId, EntityType.CODING_PROBLEM, p.getId());
        String note = noteRepository.findByUserIdAndEntityTypeAndEntityId(userId, EntityType.CODING_PROBLEM, p.getId())
                .map(n -> n.getContent()).orElse(null);
        return new CodingProblemDetail(p.getId(), p.getSlug(), p.getTitle(), p.getTopic(), p.getDifficulty(),
                p.getDescription(), p.getConstraints(), p.getInputFormat(), p.getOutputFormat(), p.getExampleInput(),
                p.getExampleOutput(), p.getStarterCode(), json.stringList(p.getHintsJson()), p.getExpectedApproach(),
                p.getTimeComplexity(), p.getSpaceComplexity(), json.stringList(p.getEdgeCasesJson()), p.getExplanation(),
                testCases, json.stringList(p.getTags()), progress, bookmarked, note,
                includeSolution ? p.getJavaSolution() : null, includeSolution ? p.getOptimizedSolution() : null);
    }

    @Transactional
    public CodingAttemptResult recordAttempt(Long userId, String slug, CodingAttemptRequest request) {
        CodingProblem problem = problemRepository.findBySlug(slug).orElseThrow(() -> ApiException.notFound("Coding problem"));
        if (request.selfReportedPassed() == null) {
            throw ApiException.badRequest("PASSED_REQUIRED", "selfReportedPassed is required");
        }
        if (request.code() != null && request.code().length() > 50_000) {
            throw ApiException.badRequest("CODE_TOO_LONG", "Submitted code exceeds 50,000 characters");
        }
        CodingAttempt attempt = new CodingAttempt();
        attempt.setUserId(userId);
        attempt.setProblemId(problem.getId());
        attempt.setCode(request.code());
        attempt.setSelfReportedPassed(request.selfReportedPassed());
        attempt.setNotes(request.notes() == null || request.notes().length() <= 2000 ? request.notes() : request.notes().substring(0, 2000));
        attempt.setTimeSpentSeconds(request.timeSpentSeconds() == null ? null : Math.max(0, Math.min(14_400, request.timeSpentSeconds())));
        attempt.setLanguage("JAVA");
        attempt = attemptRepository.save(attempt);
        ProgressDto progress = progressService.markCodingAttempt(userId, problem.getId(), request.selfReportedPassed());
        return new CodingAttemptResult(attempt.getId(), progress);
    }

    /**
     * Runs the learner's Java code against every seeded sample test case through the same
     * isolated sandbox runner used by Coding Playground. No code is compiled or executed in-process.
     */
    public CodingRunResult runProblem(String slug, CodingRunRequest request) {
        CodingProblem problem = problemRepository.findBySlug(slug)
                .orElseThrow(() -> ApiException.notFound("Coding problem"));
        if (request == null) {
            throw ApiException.badRequest("INVALID_REQUEST", "Run request payload is required");
        }
        String code = request.code() == null ? "" : request.code();
        String customStdin = request.stdin();
        String customExpected = request.expectedOutput();
        if (customExpected != null && customExpected.isEmpty()) customExpected = null;
        boolean customRun = customStdin != null || customExpected != null;
        executionService.validateSubmission(CodeExecutionService.DEFAULT_LANGUAGE, code,
                customRun ? (customStdin == null ? "" : customStdin) : "");
        CodingHarness.Spec harness = CodingHarness.forSlug(problem.getSlug());
        if (harness == null) {
            throw ApiException.badRequest("CODE_EXECUTION_UNSUPPORTED",
                    "This coding problem does not have an execution harness configured yet.");
        }
        String source = code + "\n" + harness.harnessSource();
        if (customRun) {
            return runCustomInput(problem, source, harness, customStdin == null ? "" : customStdin, customExpected);
        }
        List<CodingTestCase> testCases = testCaseRepository.findByProblemIdOrderBySortOrderAsc(problem.getId());
        if (testCases.isEmpty()) {
            throw ApiException.badRequest("NO_TEST_CASES", "This coding problem has no sample test cases to run.");
        }
        List<CodingTestCaseRun> results = new ArrayList<>();
        long totalDurationMs = 0;
        String compileError = "";
        boolean compileFailure = false;
        boolean timedOut = false;
        int passedCount = 0;

        for (int i = 0; i < testCases.size(); i++) {
            CodingTestCase testCase = testCases.get(i);
            SandboxRunnerClient.RunnerResult runner = executionService.executeJava(
                    source, testCase.getInput(), harness.fileName(), harness.mainClass());
            if (!runner.executed()) {
                String message = "UNAVAILABLE".equals(runner.status())
                        ? CodeExecutionService.unavailableMessage(runner.message())
                        : runner.message();
                return new CodingRunResult(runner.status(), CodeExecutionService.DEFAULT_LANGUAGE, false,
                        runner.compilerOutput(), 0, 0, testCases.size(), false, false, List.of(), message);
            }
            totalDurationMs += runner.durationMs();
            compileFailure = "FAILED".equals(runner.status()) || isCompileFailure(runner);
            if (compileFailure) {
                compileError = runner.compilerOutput() == null ? "" : runner.compilerOutput();
            }
            boolean passed = !runner.timedOut() && !compileFailure
                    && runner.exitCode() != null && runner.exitCode() == 0
                    && outputsMatch(problem.getSlug(), runner.stdout(), testCase.getExpectedOutput());
            if (passed) passedCount++;
            results.add(new CodingTestCaseRun(i + 1, testCase.getInput(), testCase.getExpectedOutput(),
                    runner.stdout(), runner.stderr(), runner.compilerOutput(), runner.exitCode(),
                    runner.durationMs(), runner.timedOut(), passed, false, runner.message()));
            if (runner.timedOut()) {
                timedOut = true;
                break;
            }
            if (compileFailure) break;
        }

        if (compileFailure || timedOut) {
            for (int i = results.size(); i < testCases.size(); i++) {
                CodingTestCase testCase = testCases.get(i);
                results.add(new CodingTestCaseRun(i + 1, testCase.getInput(), testCase.getExpectedOutput(),
                        "", "", compileFailure ? compileError : "", null, 0, false, false, true,
                        compileFailure ? "Not run because compilation failed."
                                : "Skipped because an earlier test case timed out."));
            }
        }

        boolean allPassed = passedCount == testCases.size();
        String status = compileFailure ? "FAILED" : timedOut ? "TIMEOUT" : allPassed ? "COMPLETED" : "FAILED";
        String message = compileFailure
                ? "Compilation failed. Fix the compiler errors and run again."
                : timedOut
                ? "Execution exceeded the time limit in the isolated sandbox."
                : allPassed
                ? "All " + testCases.size() + " sample test cases passed."
                : passedCount + " of " + testCases.size() + " sample test cases passed.";
        return new CodingRunResult(status, CodeExecutionService.DEFAULT_LANGUAGE, true, compileError,
                totalDurationMs, passedCount, testCases.size(), allPassed, timedOut, results, message);
    }

    private CodingRunResult runCustomInput(CodingProblem problem, String source, CodingHarness.Spec harness,
                                           String stdin, String expectedOutput) {
        SandboxRunnerClient.RunnerResult runner = executionService.executeJava(
                source, stdin, harness.fileName(), harness.mainClass());
        if (!runner.executed()) {
            String message = "UNAVAILABLE".equals(runner.status())
                    ? CodeExecutionService.unavailableMessage(runner.message())
                    : runner.message();
            return new CodingRunResult(runner.status(), CodeExecutionService.DEFAULT_LANGUAGE, false,
                    runner.compilerOutput(), 0, 0, 1, false, false, List.of(), message);
        }
        boolean compileFailure = "FAILED".equals(runner.status()) || isCompileFailure(runner);
        boolean timedOut = runner.timedOut();
        boolean runtimeError = !compileFailure && !timedOut
                && (runner.exitCode() == null || runner.exitCode() != 0);
        boolean compared = expectedOutput != null && !expectedOutput.isEmpty();
        boolean outputMatches = compared && !compileFailure && !timedOut && !runtimeError
                && outputsMatch(problem.getSlug(), runner.stdout(), expectedOutput);
        boolean passed = !compileFailure && !timedOut && !runtimeError && (!compared || outputMatches);
        String caseMessage = compileFailure ? "Compilation failed."
                : timedOut ? "Execution timed out in the isolated sandbox."
                : runtimeError ? "Execution exited with code " + runner.exitCode() + "."
                : compared && !outputMatches ? "Output does not match the expected output."
                : "Executed in the isolated sandbox.";
        CodingTestCaseRun testCaseRun = new CodingTestCaseRun(1, stdin,
                compared ? expectedOutput : "", runner.stdout(), runner.stderr(), runner.compilerOutput(),
                runner.exitCode(), runner.durationMs(), timedOut, passed, false, caseMessage);
        String status = timedOut ? "TIMEOUT"
                : compileFailure || runtimeError || (compared && !outputMatches) ? "FAILED" : "COMPLETED";
        String message = compileFailure
                ? "Compilation failed. Fix the compiler errors and run again."
                : timedOut ? "Execution exceeded the time limit in the isolated sandbox."
                : runtimeError ? "Program exited with code " + runner.exitCode() + ". Check standard error for details."
                : compared && !outputMatches ? "Your output does not match the expected output."
                : compared ? "Your output matches the expected output."
                : "Program executed successfully.";
        return new CodingRunResult(status, CodeExecutionService.DEFAULT_LANGUAGE, true,
                runner.compilerOutput(), runner.durationMs(), passed ? 1 : 0, 1, passed, timedOut,
                List.of(testCaseRun), message);
    }

    private static boolean isCompileFailure(SandboxRunnerClient.RunnerResult runner) {
        return !runner.timedOut()
                && runner.exitCode() != null && runner.exitCode() != 0
                && runner.compilerOutput() != null && !runner.compilerOutput().isBlank()
                && (runner.stdout() == null || runner.stdout().isBlank())
                && (runner.stderr() == null || runner.stderr().isBlank());
    }

    public static boolean outputsMatch(String slug, String actual, String expected) {
        String normalizedActual = CodeExecutionService.normalizeOutput(actual);
        String normalizedExpected = CodeExecutionService.normalizeOutput(expected);
        if (normalizedActual.equals(normalizedExpected)) return true;
        return switch (slug) {
            case "two-sum", "top-k-frequent-elements" ->
                    canonicalTokens(normalizedActual).equals(canonicalTokens(normalizedExpected));
            case "group-anagrams" ->
                    canonicalGroups(normalizedActual).equals(canonicalGroups(normalizedExpected));
            default -> false;
        };
    }

    private static String canonicalTokens(String value) {
        String[] tokens = value.trim().isEmpty() ? new String[0] : value.trim().split("\\s+");
        Arrays.sort(tokens);
        return String.join(" ", tokens);
    }

    private static String canonicalGroups(String value) {
        if (value.isEmpty()) return "";
        String[] groups = value.split("\n", -1);
        for (int i = 0; i < groups.length; i++) {
            String group = groups[i];
            String[] words = group.trim().isEmpty() ? new String[0] : group.trim().split("\\s+");
            Arrays.sort(words);
            groups[i] = String.join(" ", words);
        }
        Arrays.sort(groups);
        return String.join("\n", groups);
    }

    @Transactional(readOnly = true)
    public List<SqlExerciseSummary> listSqlExercises(Long userId) {
        Map<Long, ProgressStatus> progress = progressMap(userId, EntityType.SQL_EXERCISE);
        Set<Long> bookmarked = bookmarkIds(userId, EntityType.SQL_EXERCISE);
        return sqlExerciseRepository.findAllByOrderBySortOrderAsc().stream()
                .map(e -> new SqlExerciseSummary(e.getId(), e.getSlug(), e.getTitle(), e.getDifficulty(), e.getTopic(),
                        progress.getOrDefault(e.getId(), ProgressStatus.NOT_STARTED), bookmarked.contains(e.getId())))
                .toList();
    }

    @Transactional(readOnly = true)
    public SqlExerciseDetail getSqlExercise(Long userId, String slug) {
        SqlExercise e = sqlExerciseRepository.findBySlug(slug).orElseThrow(() -> ApiException.notFound("SQL exercise"));
        ProgressDto progress = progressService.getProgress(userId, EntityType.SQL_EXERCISE, e.getId());
        boolean bookmarked = bookmarkRepository.existsByUserIdAndEntityTypeAndEntityId(userId, EntityType.SQL_EXERCISE, e.getId());
        String note = noteRepository.findByUserIdAndEntityTypeAndEntityId(userId, EntityType.SQL_EXERCISE, e.getId())
                .map(n -> n.getContent()).orElse(null);
        return new SqlExerciseDetail(e.getId(), e.getSlug(), e.getTitle(), e.getDifficulty(), e.getTopic(),
                e.getDescription(), e.getSchemaSql(), e.getSampleDataSql(), e.getExpectedResult(), e.getHint(),
                e.getSolutionSql(), e.getExplanation(), progress, bookmarked, note);
    }

    private Map<Long, ProgressStatus> progressMap(Long userId, EntityType type) {
        Map<Long, ProgressStatus> map = new HashMap<>();
        for (UserProgress p : progressRepository.findByUserIdAndEntityType(userId, type)) {
            map.put(p.getEntityId(), p.getStatus());
        }
        return map;
    }

    private Set<Long> bookmarkIds(Long userId, EntityType type) {
        Set<Long> ids = new HashSet<>();
        bookmarkRepository.findByUserIdAndEntityTypeOrderByCreatedAtDesc(userId, type).forEach(b -> ids.add(b.getEntityId()));
        return ids;
    }

    private ProgressStatus parseStatus(String value) {
        if (value == null || value.isBlank()) return null;
        try {
            return ProgressStatus.valueOf(value.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw ApiException.badRequest("INVALID_STATUS", "Unknown progress status: " + value);
        }
    }
}
