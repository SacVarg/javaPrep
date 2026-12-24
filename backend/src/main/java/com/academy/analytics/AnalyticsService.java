package com.academy.analytics;

import com.academy.analytics.AnalyticsDtos.*;
import com.academy.coding.*;
import com.academy.common.enums.Difficulty;
import com.academy.common.enums.EntityType;
import com.academy.common.enums.MockInterviewStatus;
import com.academy.common.enums.ProgressStatus;
import com.academy.interview.MockInterview;
import com.academy.interview.MockInterviewRepository;
import com.academy.learning.*;
import com.academy.question.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class AnalyticsService {

    private final SubjectRepository subjectRepository;
    private final QuestionRepository questionRepository;
    private final UserProgressRepository progressRepository;
    private final UserQuestionAttemptRepository questionAttemptRepository;
    private final CodingProblemRepository codingProblemRepository;
    private final CodingAttemptRepository codingAttemptRepository;
    private final MockInterviewRepository mockInterviewRepository;
    private final ActivityService activityService;

    public AnalyticsService(SubjectRepository subjectRepository, QuestionRepository questionRepository,
                            UserProgressRepository progressRepository, UserQuestionAttemptRepository questionAttemptRepository,
                            CodingProblemRepository codingProblemRepository, CodingAttemptRepository codingAttemptRepository,
                            MockInterviewRepository mockInterviewRepository, ActivityService activityService) {
        this.subjectRepository = subjectRepository;
        this.questionRepository = questionRepository;
        this.progressRepository = progressRepository;
        this.questionAttemptRepository = questionAttemptRepository;
        this.codingProblemRepository = codingProblemRepository;
        this.codingAttemptRepository = codingAttemptRepository;
        this.mockInterviewRepository = mockInterviewRepository;
        this.activityService = activityService;
    }

    @Transactional(readOnly = true)
    public AnalyticsResponse getAnalytics(Long userId, int requestedDays) {
        int days = Math.max(7, Math.min(90, requestedDays));
        Instant now = Instant.now();
        LocalDate today = LocalDate.ofInstant(now, ZoneOffset.UTC);
        LocalDate from = today.minusDays(days - 1L);
        Instant startOfToday = today.atStartOfDay(ZoneOffset.UTC).toInstant();

        List<UserQuestionAttempt> qAttempts = questionAttemptRepository.findByUserIdOrderByCreatedAtDesc(userId);
        List<CodingAttempt> cAttempts = codingAttemptRepository.findByUserIdOrderByCreatedAtDesc(userId);
        List<UserProgress> qProgressList = progressRepository.findByUserIdAndEntityType(userId, EntityType.QUESTION);
        Map<Long, UserProgress> qProgress = qProgressList.stream()
                .collect(Collectors.toMap(UserProgress::getEntityId, Function.identity(), (a, b) -> a));
        Map<Long, UserProgress> codingProgress = progressRepository.findByUserIdAndEntityType(userId, EntityType.CODING_PROBLEM)
                .stream().collect(Collectors.toMap(UserProgress::getEntityId, Function.identity(), (a, b) -> a));

        // Activity series (zero-filled)
        Map<LocalDate, long[]> byDate = new HashMap<>();
        Map<LocalDate, Integer> minutesByDate = new HashMap<>();
        for (UserQuestionAttempt a : qAttempts) {
            LocalDate d = LocalDate.ofInstant(a.getCreatedAt(), ZoneOffset.UTC);
            long[] agg = byDate.computeIfAbsent(d, k -> new long[2]);
            agg[0]++;
            if (Boolean.TRUE.equals(a.getIsCorrect())) agg[1]++;
            if (a.getTimeSpentSeconds() != null) minutesByDate.merge(d, a.getTimeSpentSeconds(), Integer::sum);
        }
        for (CodingAttempt a : cAttempts) {
            LocalDate d = LocalDate.ofInstant(a.getCreatedAt(), ZoneOffset.UTC);
            long[] agg = byDate.computeIfAbsent(d, k -> new long[2]);
            agg[0]++;
            if (a.isSelfReportedPassed()) agg[1]++;
            if (a.getTimeSpentSeconds() != null) minutesByDate.merge(d, a.getTimeSpentSeconds(), Integer::sum);
        }
        List<ActivityPoint> activity = new ArrayList<>();
        for (LocalDate d = from; !d.isAfter(today); d = d.plusDays(1)) {
            long[] agg = byDate.getOrDefault(d, new long[2]);
            activity.add(new ActivityPoint(d, agg[0], agg[1], Math.round(minutesByDate.getOrDefault(d, 0) / 60.0f)));
        }

        // Questions and subjects
        List<Question> questions = questionRepository.findByPublicationStatus(QuestionService.PUBLISHED);
        Map<Long, Question> questionById = questions.stream().collect(Collectors.toMap(Question::getId, Function.identity()));
        Map<Long, long[]> attemptsByQuestion = new HashMap<>();
        for (UserQuestionAttempt a : qAttempts) {
            long[] agg = attemptsByQuestion.computeIfAbsent(a.getQuestionId(), k -> new long[2]);
            agg[0]++;
            if (Boolean.TRUE.equals(a.getIsCorrect())) agg[1]++;
        }
        Map<Long, List<Question>> questionsBySubject = questions.stream().collect(Collectors.groupingBy(Question::getSubjectId));
        List<SubjectAnalytics> subjects = new ArrayList<>();
        for (Subject s : subjectRepository.findAllByOrderBySortOrderAsc()) {
            List<Question> sq = questionsBySubject.getOrDefault(s.getId(), List.of());
            long attempted = 0, mastered = 0, needs = 0, attempts = 0, correct = 0;
            for (Question q : sq) {
                UserProgress p = qProgress.get(q.getId());
                if (p != null && p.getStatus() != ProgressStatus.NOT_STARTED) attempted++;
                if (p != null && p.getStatus() == ProgressStatus.MASTERED) mastered++;
                if (p != null && p.getStatus() == ProgressStatus.NEEDS_REVISION) needs++;
                long[] agg = attemptsByQuestion.get(q.getId());
                if (agg != null) {
                    attempts += agg[0];
                    correct += agg[1];
                }
            }
            subjects.add(new SubjectAnalytics(s.getId(), s.getSlug(), s.getTitle(), sq.size(), attempted, mastered,
                    needs, round1(sq.isEmpty() ? 0 : mastered * 100.0 / sq.size()),
                    attempts == 0 ? null : round1(correct * 100.0 / attempts)));
        }

        List<DifficultyBreakdown> difficulty = new ArrayList<>();
        for (Difficulty d : Difficulty.values()) {
            List<Question> dq = questions.stream().filter(q -> q.getDifficulty() == d).toList();
            long attempted = dq.stream().filter(q -> qProgress.containsKey(q.getId())
                    && qProgress.get(q.getId()).getStatus() != ProgressStatus.NOT_STARTED).count();
            long mastered = dq.stream().filter(q -> qProgress.containsKey(q.getId())
                    && qProgress.get(q.getId()).getStatus() == ProgressStatus.MASTERED).count();
            difficulty.add(new DifficultyBreakdown(d.name(), dq.size(), attempted, mastered));
        }

        // Coding
        List<CodingProblem> codingProblems = codingProblemRepository.findAllByOrderBySortOrderAsc();
        long codingAttempted = codingProgress.values().stream().filter(p -> p.getStatus() != ProgressStatus.NOT_STARTED).count();
        long codingSolved = codingProgress.values().stream().filter(p -> p.getStatus() == ProgressStatus.MASTERED).count();
        List<DifficultyBreakdown> codingByDifficulty = new ArrayList<>();
        for (Difficulty d : Difficulty.values()) {
            List<CodingProblem> dp = codingProblems.stream().filter(p -> p.getDifficulty() == d).toList();
            long attempted = dp.stream().filter(p -> codingProgress.containsKey(p.getId())
                    && codingProgress.get(p.getId()).getStatus() != ProgressStatus.NOT_STARTED).count();
            long solved = dp.stream().filter(p -> codingProgress.containsKey(p.getId())
                    && codingProgress.get(p.getId()).getStatus() == ProgressStatus.MASTERED).count();
            codingByDifficulty.add(new DifficultyBreakdown(d.name(), dp.size(), attempted, solved));
        }
        CodingAnalytics coding = new CodingAnalytics(codingProblems.size(), codingAttempted, codingSolved,
                codingAttempted == 0 ? null : round1(codingSolved * 100.0 / codingAttempted), codingByDifficulty);

        // Mock interviews
        List<MockInterview> completedMocks = mockInterviewRepository.findByUserIdOrderByCreatedAtDesc(userId).stream()
                .filter(m -> m.getStatus() == MockInterviewStatus.COMPLETED && m.getTotalScore() != null)
                .sorted(Comparator.comparing(m -> m.getCompletedAt() != null ? m.getCompletedAt() : m.getCreatedAt()))
                .toList();
        Double mockAvg = completedMocks.isEmpty() ? null
                : round1(completedMocks.stream().mapToDouble(MockInterview::getTotalScore).average().orElse(0));
        List<MockTrendPoint> trend = completedMocks.stream()
                .map(m -> new MockTrendPoint(LocalDate.ofInstant(m.getCompletedAt() != null ? m.getCompletedAt() : m.getCreatedAt(),
                        ZoneOffset.UTC), round1(m.getTotalScore()), m.getMode().name())).toList();
        MockAnalytics mock = new MockAnalytics(completedMocks.size(), mockAvg, trend);

        // Revision analytics
        List<UserProgress> tracked = qProgressList.stream()
                .filter(p -> p.getStatus() != ProgressStatus.NOT_STARTED || p.getAttemptsCount() > 0).toList();
        long dueNow = tracked.stream().filter(p -> p.getNextReviewAt() != null && !p.getNextReviewAt().isAfter(now)).count();
        long overdue = tracked.stream().filter(p -> p.getNextReviewAt() != null && p.getNextReviewAt().isBefore(startOfToday)).count();
        long mastered = tracked.stream().filter(p -> p.getStatus() == ProgressStatus.MASTERED).count();
        long needsRevision = tracked.stream().filter(p -> p.getStatus() == ProgressStatus.NEEDS_REVISION).count();
        long learning = tracked.stream().filter(p -> p.getStatus() == ProgressStatus.LEARNING).count();
        Instant thirtyDaysAgo = now.minus(30, ChronoUnit.DAYS);
        List<UserQuestionAttempt> last30 = qAttempts.stream().filter(a -> a.getCreatedAt().isAfter(thirtyDaysAgo)).toList();
        List<UserQuestionAttempt> graded = last30.stream().filter(a -> a.getIsCorrect() != null).toList();
        Double retention = graded.isEmpty() ? null : round1(graded.stream().filter(UserQuestionAttempt::getIsCorrect).count() * 100.0 / graded.size());
        RevisionAnalytics revision = new RevisionAnalytics(tracked.size(), dueNow, overdue, mastered, needsRevision,
                learning, last30.size(), retention);

        // Streaks
        Set<LocalDate> activeDates = activityService.activeDates(userId);
        ActivityService.Streak s = activityService.streak(activeDates);
        StreakAnalytics streaks = new StreakAnalytics(s.current(), s.longest(), s.activeDays(), s.lastActiveDate());

        boolean hasActivity = !qAttempts.isEmpty() || !cAttempts.isEmpty() || !completedMocks.isEmpty()
                || qProgressList.stream().anyMatch(p -> p.getStatus() != ProgressStatus.NOT_STARTED);

        return new AnalyticsResponse(days, hasActivity, activity, subjects, difficulty, coding, mock, revision, streaks);
    }

    private double round1(double value) {
        return Math.round(value * 10.0) / 10.0;
    }
}
