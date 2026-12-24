package com.academy.dashboard;

import com.academy.common.enums.ProgressStatus;

import java.time.Instant;
import java.util.List;

public final class DashboardDtos {

    private DashboardDtos() {
    }

    public record ReadinessBreakdown(double questionMastery, double codingCoverage, double mockPerformance,
                                     double revisionHealth) {
    }

    public record TopicInsight(Long subjectId, String subjectSlug, String subjectTitle, Long topicId, String topicTitle,
                               long totalQuestions, long attempted, long mastered, long needsRevision,
                               Double accuracy, double masteryPercent, String reason) {
    }

    public record UpcomingRevision(Long questionId, String slug, String title, Instant dueAt, ProgressStatus status,
                                   boolean overdue) {
    }

    public record ActivityItem(String type, String title, String detail, Instant timestamp, String route) {
    }

    public record DashboardDto(
            boolean hasActivity,
            int readinessScore,
            ReadinessBreakdown readinessBreakdown,
            long totalQuestions,
            long attemptedQuestions,
            long masteredQuestions,
            long needsRevisionQuestions,
            long learningQuestions,
            long codingTotal,
            long codingAttempted,
            long codingSolved,
            Double codingSuccessRate,
            long topicsTotal,
            long topicsMastered,
            long designTotal,
            long designCompleted,
            List<TopicInsight> weakestTopics,
            List<TopicInsight> strongestTopics,
            long mockInterviewCount,
            Double mockInterviewAverageScore,
            int currentStreakDays,
            int dailyGoalMinutes,
            int minutesPracticedToday,
            long dueRevisionCount,
            long overdueRevisionCount,
            List<UpcomingRevision> upcomingRevisions,
            List<TopicInsight> recommendedTopics,
            List<ActivityItem> recentActivity
    ) {
    }
}
