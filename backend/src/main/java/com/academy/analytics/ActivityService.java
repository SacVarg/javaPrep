package com.academy.analytics;

import com.academy.coding.CodingAttempt;
import com.academy.coding.CodingAttemptRepository;
import com.academy.common.enums.MockInterviewStatus;
import com.academy.common.enums.TaskStatus;
import com.academy.interview.MockInterview;
import com.academy.interview.MockInterviewRepository;
import com.academy.learning.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.*;

/**
 * Derives active practice days from persisted user actions. Used for streaks on the
 * dashboard and analytics pages so both stay consistent.
 */
@Service
public class ActivityService {

    public record Streak(int current, int longest, int activeDays, LocalDate lastActiveDate) {
    }

    private final UserQuestionAttemptRepository questionAttemptRepository;
    private final CodingAttemptRepository codingAttemptRepository;
    private final MockInterviewRepository mockInterviewRepository;
    private final LearningPathRepository pathRepository;
    private final LearningTaskRepository taskRepository;

    public ActivityService(UserQuestionAttemptRepository questionAttemptRepository,
                           CodingAttemptRepository codingAttemptRepository,
                           MockInterviewRepository mockInterviewRepository,
                           LearningPathRepository pathRepository, LearningTaskRepository taskRepository) {
        this.questionAttemptRepository = questionAttemptRepository;
        this.codingAttemptRepository = codingAttemptRepository;
        this.mockInterviewRepository = mockInterviewRepository;
        this.pathRepository = pathRepository;
        this.taskRepository = taskRepository;
    }

    @Transactional(readOnly = true)
    public Set<LocalDate> activeDates(Long userId) {
        Set<LocalDate> dates = new HashSet<>();
        for (UserQuestionAttempt a : questionAttemptRepository.findByUserIdOrderByCreatedAtDesc(userId)) {
            add(dates, a.getCreatedAt());
        }
        for (CodingAttempt a : codingAttemptRepository.findByUserIdOrderByCreatedAtDesc(userId)) {
            add(dates, a.getCreatedAt());
        }
        for (MockInterview m : mockInterviewRepository.findByUserIdOrderByCreatedAtDesc(userId)) {
            if (m.getStatus() == MockInterviewStatus.COMPLETED) {
                add(dates, m.getCompletedAt() != null ? m.getCompletedAt() : m.getCreatedAt());
            }
        }
        List<Long> pathIds = pathRepository.findByUserIdOrderByCreatedAtDesc(userId).stream().map(LearningPath::getId).toList();
        if (!pathIds.isEmpty()) {
            for (LearningTask task : taskRepository.findByPathIdIn(pathIds)) {
                if (task.getStatus() == TaskStatus.COMPLETED) add(dates, task.getUpdatedAt());
            }
        }
        return dates;
    }

    public Streak streak(Set<LocalDate> dates) {
        if (dates.isEmpty()) return new Streak(0, 0, 0, null);
        List<LocalDate> sorted = new ArrayList<>(dates);
        Collections.sort(sorted);
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        LocalDate cursor = dates.contains(today) ? today : today.minusDays(1);
        int current = 0;
        while (dates.contains(cursor)) {
            current++;
            cursor = cursor.minusDays(1);
        }
        int longest = 1;
        int run = 1;
        for (int i = 1; i < sorted.size(); i++) {
            if (sorted.get(i).equals(sorted.get(i - 1).plusDays(1))) {
                run++;
                longest = Math.max(longest, run);
            } else {
                run = 1;
            }
        }
        return new Streak(current, Math.max(longest, current), dates.size(), sorted.get(sorted.size() - 1));
    }

    private void add(Set<LocalDate> dates, Instant instant) {
        if (instant != null) dates.add(LocalDate.ofInstant(instant, ZoneOffset.UTC));
    }
}
