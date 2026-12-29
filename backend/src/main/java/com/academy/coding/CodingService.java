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
    private final JsonUtils json;

    public CodingService(CodingProblemRepository problemRepository, CodingTestCaseRepository testCaseRepository,
                         CodingAttemptRepository attemptRepository, SqlExerciseRepository sqlExerciseRepository,
                         UserProgressRepository progressRepository, BookmarkRepository bookmarkRepository,
                         PersonalNoteRepository noteRepository, ProgressService progressService,
                         JsonUtils json) {
        this.problemRepository = problemRepository;
        this.testCaseRepository = testCaseRepository;
        this.attemptRepository = attemptRepository;
        this.sqlExerciseRepository = sqlExerciseRepository;
        this.progressRepository = progressRepository;
        this.bookmarkRepository = bookmarkRepository;
        this.noteRepository = noteRepository;
        this.progressService = progressService;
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
