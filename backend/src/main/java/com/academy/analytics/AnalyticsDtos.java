package com.academy.analytics;

import java.time.LocalDate;
import java.util.List;

public final class AnalyticsDtos {

    private AnalyticsDtos() {
    }

    public record ActivityPoint(LocalDate date, long attempts, long correct, int minutes) {
    }

    public record SubjectAnalytics(Long subjectId, String slug, String title, long totalQuestions, long attempted,
                                   long mastered, long needsRevision, double masteryPercent, Double accuracy) {
    }

    public record DifficultyBreakdown(String difficulty, long total, long attempted, long mastered) {
    }

    public record CodingAnalytics(long total, long attempted, long solved, Double successRate,
                                  List<DifficultyBreakdown> byDifficulty) {
    }

    public record MockTrendPoint(LocalDate date, double score, String mode) {
    }

    public record MockAnalytics(long completedCount, Double averageScore, List<MockTrendPoint> trend) {
    }

    public record RevisionAnalytics(long tracked, long dueNow, long overdue, long mastered, long needsRevision,
                                    long learning, long reviewedLast30Days, Double retentionRate) {
    }

    public record StreakAnalytics(int current, int longest, int activeDays, LocalDate lastActiveDate) {
    }

    public record AnalyticsResponse(
            int days,
            boolean hasActivity,
            List<ActivityPoint> activity,
            List<SubjectAnalytics> subjects,
            List<DifficultyBreakdown> difficultyBreakdown,
            CodingAnalytics coding,
            MockAnalytics mock,
            RevisionAnalytics revision,
            StreakAnalytics streaks
    ) {
    }
}
