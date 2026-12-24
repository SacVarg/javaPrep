package com.academy.dashboard;

import com.academy.analytics.ActivityService;
import com.academy.coding.CodingAttempt;
import com.academy.coding.CodingAttemptRepository;
import com.academy.coding.CodingProblem;
import com.academy.coding.CodingProblemRepository;
import com.academy.common.ApiException;
import com.academy.common.enums.EntityType;
import com.academy.common.enums.MockInterviewStatus;
import com.academy.common.enums.ProgressStatus;
import com.academy.common.enums.TaskStatus;
import com.academy.dashboard.DashboardDtos.*;
import com.academy.interview.MockInterview;
import com.academy.interview.MockInterviewRepository;
import com.academy.learning.*;
import com.academy.question.*;
import com.academy.systemdesign.SystemDesignProblemRepository;
import com.academy.user.User;
import com.academy.user.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.*;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class DashboardService {

    private final UserRepository userRepository;
    private final SubjectRepository subjectRepository;
    private final TopicRepository topicRepository;
    private final QuestionRepository questionRepository;
    private final UserProgressRepository progressRepository;
    private final UserQuestionAttemptRepository questionAttemptRepository;
    private final CodingProblemRepository codingProblemRepository;
    private final CodingAttemptRepository codingAttemptRepository;
    private final MockInterviewRepository mockInterviewRepository;
    private final SystemDesignProblemRepository designRepository;
    private final LearningPathRepository pathRepository;
    private final LearningTaskRepository taskRepository;
    private final ActivityService activityService;

    public DashboardService(UserRepository userRepository, SubjectRepository subjectRepository,
                            TopicRepository topicRepository, QuestionRepository questionRepository,
                            UserProgressRepository progressRepository, UserQuestionAttemptRepository questionAttemptRepository,
                            CodingProblemRepository codingProblemRepository, CodingAttemptRepository codingAttemptRepository,
                            MockInterviewRepository mockInterviewRepository, SystemDesignProblemRepository designRepository,
                            LearningPathRepository pathRepository, LearningTaskRepository taskRepository,
                            ActivityService activityService) {
        this.userRepository = userRepository;
        this.subjectRepository = subjectRepository;
        this.topicRepository = topicRepository;
        this.questionRepository = questionRepository;
        this.progressRepository = progressRepository;
        this.questionAttemptRepository = questionAttemptRepository;
        this.codingProblemRepository = codingProblemRepository;
        this.codingAttemptRepository = codingAttemptRepository;
        this.mockInterviewRepository = mockInterviewRepository;
        this.designRepository = designRepository;
        this.pathRepository = pathRepository;
        this.taskRepository = taskRepository;
        this.activityService = activityService;
    }

    @Transactional(readOnly = true)
    public DashboardDto getDashboard(Long userId) {
        User user = userRepository.findById(userId).orElseThrow(() -> ApiException.notFound("User"));
        Instant now = Instant.now();
        LocalDate today = LocalDate.ofInstant(now, ZoneOffset.UTC);
        Instant startOfToday = today.atStartOfDay(ZoneOffset.UTC).toInstant();

        List<Question> questions = questionRepository.findByPublicationStatus(QuestionService.PUBLISHED);
        Map<Long, Question> questionById = questions.stream().collect(Collectors.toMap(Question::getId, Function.identity()));
        Map<Long, Subject> subjects = subjectRepository.findAll().stream().collect(Collectors.toMap(Subject::getId, Function.identity()));
        List<Topic> topics = topicRepository.findAll();
        Map<Long, Topic> topicById = topics.stream().collect(Collectors.toMap(Topic::getId, Function.identity()));

        Map<Long, UserProgress> questionProgress = progressRepository.findByUserIdAndEntityType(userId, EntityType.QUESTION)
                .stream().collect(Collectors.toMap(UserProgress::getEntityId, Function.identity(), (a, b) -> a));
        List<UserQuestionAttempt> questionAttempts = questionAttemptRepository.findByUserIdOrderByCreatedAtDesc(userId);
        Map<Long, long[]> attemptAgg = new HashMap<>();
        for (UserQuestionAttempt a : questionAttempts) {
            long[] agg = attemptAgg.computeIfAbsent(a.getQuestionId(), k -> new long[2]);
            agg[0]++;
            if (Boolean.TRUE.equals(a.getIsCorrect())) agg[1]++;
        }

        long totalQuestions = questions.size();
        long attemptedQuestions = questionProgress.values().stream().filter(p -> p.getStatus() != ProgressStatus.NOT_STARTED).count();
        long masteredQuestions = questionProgress.values().stream().filter(p -> p.getStatus() == ProgressStatus.MASTERED).count();
        long needsRevisionQuestions = questionProgress.values().stream().filter(p -> p.getStatus() == ProgressStatus.NEEDS_REVISION).count();
        long learningQuestions = questionProgress.values().stream().filter(p -> p.getStatus() == ProgressStatus.LEARNING).count();

        // Coding progress
        List<CodingProblem> codingProblems = codingProblemRepository.findAllByOrderBySortOrderAsc();
        Map<Long, CodingProblem> codingById = codingProblems.stream().collect(Collectors.toMap(CodingProblem::getId, Function.identity()));
        Map<Long, UserProgress> codingProgress = progressRepository.findByUserIdAndEntityType(userId, EntityType.CODING_PROBLEM)
                .stream().collect(Collectors.toMap(UserProgress::getEntityId, Function.identity(), (a, b) -> a));
        long codingAttempted = codingProgress.values().stream().filter(p -> p.getStatus() != ProgressStatus.NOT_STARTED).count();
        long codingSolved = codingProgress.values().stream().filter(p -> p.getStatus() == ProgressStatus.MASTERED).count();
        Double codingSuccessRate = codingAttempted == 0 ? null : round1(codingSolved * 100.0 / codingAttempted);
        List<CodingAttempt> codingAttempts = codingAttemptRepository.findByUserIdOrderByCreatedAtDesc(userId);

        long designTotal = designRepository.count();
        long designCompleted = progressRepository.countByUserIdAndEntityTypeAndStatus(userId, EntityType.SYSTEM_DESIGN, ProgressStatus.MASTERED);

        // Topic insights
        Map<Long, List<Question>> questionsByTopic = questions.stream().collect(Collectors.groupingBy(Question::getTopicId));
        List<TopicInsight> allInsights = new ArrayList<>();
        int topicsMastered = 0;
        for (Topic t : topics) {
            List<Question> tq = questionsByTopic.getOrDefault(t.getId(), List.of());
            if (tq.isEmpty()) continue;
            long attempted = 0, mastered = 0, needs = 0, attempts = 0, correct = 0;
            for (Question q : tq) {
                UserProgress p = questionProgress.get(q.getId());
                if (p != null && p.getStatus() != ProgressStatus.NOT_STARTED) attempted++;
                if (p != null && p.getStatus() == ProgressStatus.MASTERED) mastered++;
                if (p != null && p.getStatus() == ProgressStatus.NEEDS_REVISION) needs++;
                long[] agg = attemptAgg.get(q.getId());
                if (agg != null) {
                    attempts += agg[0];
                    correct += agg[1];
                }
            }
            if (attempted > 0 && mastered == tq.size()) topicsMastered++;
            Subject s = subjects.get(t.getSubjectId());
            Double accuracy = attempts == 0 ? null : round1(correct * 100.0 / attempts);
            double masteryPercent = round1(mastered * 100.0 / tq.size());
            allInsights.add(new TopicInsight(t.getSubjectId(), s == null ? null : s.getSlug(), s == null ? null : s.getTitle(),
                    t.getId(), t.getTitle(), tq.size(), attempted, mastered, needs, accuracy, masteryPercent, ""));
        }

        List<TopicInsight> weakest = allInsights.stream().filter(i -> i.attempted() > 0)
                .sorted(Comparator.comparingLong(TopicInsight::needsRevision).reversed()
                        .thenComparingDouble(i -> i.accuracy() == null ? 101 : i.accuracy())
                        .thenComparingDouble(TopicInsight::masteryPercent))
                .limit(4)
                .map(i -> withReason(i, i.needsRevision() > 0 ? i.needsRevision() + " question(s) need revision" : "Accuracy " + fmt(i.accuracy()) + "%"))
                .toList();
        Set<Long> weakIds = weakest.stream().map(TopicInsight::topicId).collect(Collectors.toSet());
        List<TopicInsight> strongest = allInsights.stream().filter(i -> i.attempted() > 0 && i.mastered() > 0)
                .sorted(Comparator.comparingDouble(TopicInsight::masteryPercent).reversed()
                        .thenComparing(Comparator.comparingDouble((TopicInsight i) -> i.accuracy() == null ? 0 : i.accuracy()).reversed()))
                .map(i -> withReason(i, i.mastered() + " of " + i.totalQuestions() + " mastered"))
                .toList();
        List<TopicInsight> strongestFinal = strongest.stream().filter(i -> !weakIds.contains(i.topicId())).limit(4).toList();
        if (strongestFinal.isEmpty()) strongestFinal = strongest.stream().limit(4).toList();

        List<TopicInsight> recommended = allInsights.stream()
                .filter(i -> i.mastered() < i.totalQuestions())
                .sorted(Comparator.comparingInt((TopicInsight i) -> i.needsRevision() > 0 ? 0 : i.attempted() == 0 ? 1 : 2)
                        .thenComparing(Comparator.comparingLong(TopicInsight::needsRevision).reversed())
                        .thenComparingDouble(TopicInsight::masteryPercent))
                .limit(4)
                .map(i -> withReason(i, i.attempted() == 0 ? "Not started" : i.mastered() + " of " + i.totalQuestions() + " mastered"))
                .toList();

        // Revision
        List<UserProgress> tracked = questionProgress.values().stream()
                .filter(p -> p.getStatus() != ProgressStatus.NOT_STARTED || p.getAttemptsCount() > 0).toList();
        long dueRevisionCount = tracked.stream().filter(p -> p.getNextReviewAt() != null && !p.getNextReviewAt().isAfter(now)).count();
        long overdueRevisionCount = tracked.stream().filter(p -> p.getNextReviewAt() != null && p.getNextReviewAt().isBefore(startOfToday)).count();
        List<UpcomingRevision> upcoming = tracked.stream().filter(p -> p.getNextReviewAt() != null)
                .sorted(Comparator.comparing(UserProgress::getNextReviewAt))
                .limit(5)
                .map(p -> {
                    Question q = questionById.get(p.getEntityId());
                    if (q == null) return null;
                    return new UpcomingRevision(q.getId(), q.getSlug(), q.getTitle(), p.getNextReviewAt(), p.getStatus(),
                            p.getNextReviewAt().isBefore(startOfToday));
                })
                .filter(Objects::nonNull).toList();

        // Mocks
        List<MockInterview> completedMocks = mockInterviewRepository.findByUserIdOrderByCreatedAtDesc(userId).stream()
                .filter(m -> m.getStatus() == MockInterviewStatus.COMPLETED && m.getTotalScore() != null).toList();
        Double mockAvg = completedMocks.isEmpty() ? null
                : round1(completedMocks.stream().mapToDouble(MockInterview::getTotalScore).average().orElse(0));

        // Completed tasks and minutes today
        List<Long> pathIds = pathRepository.findByUserIdOrderByCreatedAtDesc(userId).stream().map(LearningPath::getId).toList();
        List<LearningTask> completedTasks = pathIds.isEmpty() ? List.of() : taskRepository.findByPathIdIn(pathIds).stream()
                .filter(t -> t.getStatus() == TaskStatus.COMPLETED).toList();
        int minutesToday = 0;
        for (UserQuestionAttempt a : questionAttempts) {
            if (a.getCreatedAt().isAfter(startOfToday) && a.getTimeSpentSeconds() != null) minutesToday += a.getTimeSpentSeconds();
        }
        for (CodingAttempt a : codingAttempts) {
            if (a.getCreatedAt().isAfter(startOfToday) && a.getTimeSpentSeconds() != null) minutesToday += a.getTimeSpentSeconds();
        }
        long taskMinutes = completedTasks.stream().filter(t -> t.getUpdatedAt().isAfter(startOfToday))
                .mapToLong(LearningTask::getEstimatedMinutes).sum();
        int minutesPracticed = (int) Math.round(minutesToday / 60.0 + taskMinutes);

        // Activity feed
        List<ActivityItem> recent = new ArrayList<>();
        for (UserQuestionAttempt a : questionAttempts.stream().limit(15).toList()) {
            Question q = questionById.get(a.getQuestionId());
            if (q == null) continue;
            recent.add(new ActivityItem("QUESTION", q.getTitle(),
                    "Self-rated " + a.getSelfRating() + "/5 · " + (Boolean.TRUE.equals(a.getIsCorrect()) ? "confident" : "needs revision"),
                    a.getCreatedAt(), "/questions/" + q.getSlug()));
        }
        for (CodingAttempt a : codingAttempts.stream().limit(10).toList()) {
            CodingProblem p = codingById.get(a.getProblemId());
            if (p == null) continue;
            recent.add(new ActivityItem("CODING", p.getTitle(),
                    a.isSelfReportedPassed() ? "Solved · self-check passed" : "Attempted · not passed yet",
                    a.getCreatedAt(), "/coding/" + p.getSlug()));
        }
        for (MockInterview m : completedMocks.stream().limit(5).toList()) {
            recent.add(new ActivityItem("MOCK", "Completed mock interview",
                    m.getMode().name().replace('_', ' ') + " · " + fmt(m.getTotalScore()) + "/100",
                    m.getCompletedAt() != null ? m.getCompletedAt() : m.getCreatedAt(), "/mock-interviews/" + m.getId()));
        }
        for (LearningTask t : completedTasks.stream().sorted(Comparator.comparing(LearningTask::getUpdatedAt).reversed()).limit(10).toList()) {
            recent.add(new ActivityItem("ROADMAP", "Completed roadmap task: " + t.getTitle(), t.getTaskType().name(),
                    t.getUpdatedAt(), "/roadmap/" + t.getPathId()));
        }
        List<ActivityItem> recentActivity = recent.stream()
                .sorted(Comparator.comparing(ActivityItem::timestamp).reversed()).limit(10).toList();

        // Readiness
        double questionMastery = totalQuestions == 0 ? 0 : masteredQuestions * 100.0 / totalQuestions;
        double codingCoverage = codingProblems.isEmpty() ? 0 : codingSolved * 100.0 / codingProblems.size();
        double mockScore = mockAvg == null ? 0 : mockAvg;
        double revisionHealth = tracked.isEmpty() ? 0 : (tracked.size() - overdueRevisionCount) * 100.0 / tracked.size();
        int readiness = (int) Math.round(0.45 * questionMastery + 0.20 * codingCoverage + 0.25 * mockScore + 0.10 * revisionHealth);
        ReadinessBreakdown breakdown = new ReadinessBreakdown(round1(questionMastery), round1(codingCoverage),
                round1(mockScore), round1(revisionHealth));

        boolean hasActivity = attemptedQuestions > 0 || codingAttempted > 0 || designCompleted > 0
                || !completedMocks.isEmpty() || !completedTasks.isEmpty() || !questionAttempts.isEmpty() || !codingAttempts.isEmpty();
        int streak = activityService.streak(activityService.activeDates(userId)).current();

        return new DashboardDto(hasActivity, readiness, breakdown, totalQuestions, attemptedQuestions, masteredQuestions,
                needsRevisionQuestions, learningQuestions, codingProblems.size(), codingAttempted, codingSolved,
                codingSuccessRate, topics.size(), topicsMastered, designTotal, designCompleted, weakest, strongestFinal,
                completedMocks.size(), mockAvg, streak, user.getDailyGoalMinutes(), Math.max(0, minutesPracticed),
                dueRevisionCount, overdueRevisionCount, upcoming, recommended, recentActivity);
    }

    private TopicInsight withReason(TopicInsight i, String reason) {
        return new TopicInsight(i.subjectId(), i.subjectSlug(), i.subjectTitle(), i.topicId(), i.topicTitle(),
                i.totalQuestions(), i.attempted(), i.mastered(), i.needsRevision(), i.accuracy(), i.masteryPercent(), reason);
    }

    private double round1(double value) {
        return Math.round(value * 10.0) / 10.0;
    }

    private String fmt(Double value) {
        return value == null ? "—" : String.valueOf(Math.round(value * 10.0) / 10.0);
    }
}
