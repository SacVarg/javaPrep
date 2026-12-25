package com.academy.revision;

import com.academy.common.enums.Difficulty;
import com.academy.common.enums.EntityType;
import com.academy.common.enums.ProgressStatus;
import com.academy.learning.ProgressDto;
import com.academy.learning.ProgressService;
import com.academy.learning.UserProgress;
import com.academy.learning.UserProgressRepository;
import com.academy.learning.UserQuestionAttempt;
import com.academy.learning.UserQuestionAttemptRepository;
import com.academy.question.Question;
import com.academy.question.QuestionRepository;
import com.academy.question.SubjectRepository;
import com.academy.question.TopicRepository;
import com.academy.user.User;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;

@RestController
@RequestMapping("/api/revision")
@RequiredArgsConstructor
public class RevisionController {

    public record ReviewRequest(@NotNull @Min(1) @Max(5) Integer rating, @Min(1) @Max(5) Integer confidence,
                                String answerText, @Min(0) @Max(7200) Integer timeSpentSeconds) {
    }

    public record DueItem(Long questionId, String slug, String title, String subjectSlug, String subjectTitle,
                          String topicTitle, Difficulty difficulty, ProgressStatus status, Integer confidence,
                          Instant lastReviewedAt, Instant nextReviewAt, boolean overdue, long daysUntilDue) {
    }

    public record UpcomingDay(LocalDate date, long count, List<DueItem> items) {
    }

    public record RevisionStats(long dueNow, long overdue, long dueToday, long tracked, long mastered,
                                long needsRevision, long learning, long reviewedLast7Days, Double retentionRate,
                                long next7Days) {
    }

    private final ProgressService progressService;
    private final UserProgressRepository progressRepository;
    private final UserQuestionAttemptRepository attemptRepository;
    private final QuestionRepository questionRepository;
    private final SubjectRepository subjectRepository;
    private final TopicRepository topicRepository;
    private final RevisionScheduleRepository scheduleRepository;

    @GetMapping("/due")
    @Transactional(readOnly = true)
    public List<DueItem> due(@AuthenticationPrincipal User user, @RequestParam(defaultValue = "50") int limit) {
        Instant now = Instant.now();
        List<UserProgress> due = progressRepository.findDueQuestions(user.getId(), now);
        return toItems(due, now).stream().limit(Math.max(1, Math.min(limit, 100))).toList();
    }

    @PostMapping("/{questionId}/review")
    @Transactional
    public ProgressDto review(@AuthenticationPrincipal User user, @PathVariable Long questionId,
                              @Valid @RequestBody ReviewRequest request) {
        return progressService.recordQuestionAttempt(user.getId(), questionId, new ProgressService.AttemptCommand(
                request.rating(), request.confidence(), request.answerText(), request.timeSpentSeconds(), "REVISION"));
    }

    @GetMapping("/upcoming")
    @Transactional(readOnly = true)
    public List<UpcomingDay> upcoming(@AuthenticationPrincipal User user, @RequestParam(defaultValue = "7") int days) {
        int safeDays = Math.max(1, Math.min(days, 30));
        Instant now = Instant.now();
        Instant end = now.plus(safeDays, ChronoUnit.DAYS);
        Map<LocalDate, List<DueItem>> grouped = new TreeMap<>();
        for (UserProgress p : progressRepository.findUpcomingQuestions(user.getId(), now)) {
            if (p.getNextReviewAt().isAfter(end)) continue;
            LocalDate date = LocalDate.ofInstant(p.getNextReviewAt(), ZoneOffset.UTC);
            grouped.computeIfAbsent(date, k -> new ArrayList<>()).add(toItem(p, now));
        }
        return grouped.entrySet().stream()
                .map(e -> new UpcomingDay(e.getKey(), e.getValue().size(), e.getValue())).toList();
    }

    @GetMapping("/stats")
    @Transactional(readOnly = true)
    public RevisionStats stats(@AuthenticationPrincipal User user) {
        Instant now = Instant.now();
        LocalDate today = LocalDate.ofInstant(now, ZoneOffset.UTC);
        Instant startOfToday = today.atStartOfDay(ZoneOffset.UTC).toInstant();
        Instant endOfToday = today.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant();

        List<UserProgress> tracked = progressRepository.findByUserIdAndEntityType(user.getId(), EntityType.QUESTION)
                .stream().filter(p -> p.getStatus() != ProgressStatus.NOT_STARTED || p.getAttemptsCount() > 0).toList();
        long dueNow = tracked.stream().filter(p -> p.getNextReviewAt() != null && !p.getNextReviewAt().isAfter(now)).count();
        long overdue = tracked.stream().filter(p -> p.getNextReviewAt() != null && p.getNextReviewAt().isBefore(startOfToday)).count();
        long dueToday = tracked.stream().filter(p -> p.getNextReviewAt() != null && !p.getNextReviewAt().isAfter(endOfToday)).count();
        long mastered = tracked.stream().filter(p -> p.getStatus() == ProgressStatus.MASTERED).count();
        long needsRevision = tracked.stream().filter(p -> p.getStatus() == ProgressStatus.NEEDS_REVISION).count();
        long learning = tracked.stream().filter(p -> p.getStatus() == ProgressStatus.LEARNING).count();
        long next7 = tracked.stream().filter(p -> p.getNextReviewAt() != null && p.getNextReviewAt().isAfter(now)
                && p.getNextReviewAt().isBefore(now.plus(7, ChronoUnit.DAYS))).count();

        List<UserQuestionAttempt> last7 = attemptRepository.findByUserIdAndCreatedAtAfterOrderByCreatedAtAsc(
                user.getId(), now.minus(7, ChronoUnit.DAYS));
        List<UserQuestionAttempt> last30 = attemptRepository.findByUserIdAndCreatedAtAfterOrderByCreatedAtAsc(
                user.getId(), now.minus(30, ChronoUnit.DAYS));
        List<UserQuestionAttempt> graded = last30.stream().filter(a -> a.getIsCorrect() != null).toList();
        Double retention = graded.isEmpty() ? null
                : graded.stream().filter(UserQuestionAttempt::getIsCorrect).count() * 100.0 / graded.size();

        return new RevisionStats(dueNow, overdue, dueToday, tracked.size(), mastered, needsRevision, learning,
                last7.size(), retention == null ? null : Math.round(retention * 10) / 10.0, next7);
    }

    private List<DueItem> toItems(List<UserProgress> progressList, Instant now) {
        if (progressList.isEmpty()) return List.of();
        List<Long> ids = progressList.stream().map(UserProgress::getEntityId).toList();
        Map<Long, Question> questions = new HashMap<>();
        questionRepository.findByIdIn(ids).forEach(q -> questions.put(q.getId(), q));
        Map<Long, String> subjectSlugs = new HashMap<>();
        Map<Long, String> subjectTitles = new HashMap<>();
        subjectRepository.findAll().forEach(s -> {
            subjectSlugs.put(s.getId(), s.getSlug());
            subjectTitles.put(s.getId(), s.getTitle());
        });
        Map<Long, String> topicTitles = new HashMap<>();
        topicRepository.findAll().forEach(t -> topicTitles.put(t.getId(), t.getTitle()));

        List<DueItem> items = new ArrayList<>();
        for (UserProgress p : progressList) {
            Question q = questions.get(p.getEntityId());
            if (q == null || q.isArchived()) continue;
            Instant dueAt = p.getNextReviewAt();
            LocalDate today = LocalDate.now(ZoneOffset.UTC);
            boolean overdue = dueAt != null && dueAt.atZone(ZoneOffset.UTC).toLocalDate().isBefore(today);
            items.add(new DueItem(q.getId(), q.getSlug(), q.getTitle(), subjectSlugs.get(q.getSubjectId()),
                    subjectTitles.get(q.getSubjectId()), topicTitles.get(q.getTopicId()), q.getDifficulty(),
                    p.getStatus(), p.getConfidence(), p.getLastReviewedAt(), dueAt, overdue, daysUntil(dueAt, now)));
        }
        return items;
    }

    private DueItem toItem(UserProgress p, Instant now) {
        return toItems(List.of(p), now).stream().findFirst().orElse(null);
    }

    private long daysUntil(Instant dueAt, Instant now) {
        if (dueAt == null) return 0;
        return (long) Math.ceil(Duration.between(now, dueAt).toMinutes() / 1440.0);
    }
}
