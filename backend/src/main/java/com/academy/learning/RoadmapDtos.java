package com.academy.learning;

import com.academy.common.enums.GoalType;
import com.academy.common.enums.PathType;
import com.academy.common.enums.TaskStatus;
import com.academy.common.enums.TaskType;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public final class RoadmapDtos {

    private RoadmapDtos() {
    }

    public record GenerateRoadmapRequest(
            @Size(max = 200) String name,
            @NotNull PathType pathType,
            @NotNull GoalType goalType,
            LocalDate startDate,
            LocalDate targetDate,
            @Min(20) @Max(240) Integer dailyMinutes
    ) {
    }

    public record TaskUpdateRequest(TaskStatus status, LocalDate scheduledDate) {
    }

    public record RoadmapSummary(
            Long id, String name, GoalType goalType, int durationDays, LocalDate startDate, LocalDate targetDate,
            int dailyMinutes, String status, long totalTasks, long completedTasks, int progressPercent,
            int currentDayNumber, Instant createdAt
    ) {
    }

    public record TaskDto(
            Long id, int dayNumber, LocalDate scheduledDate, String title, String description, TaskType taskType,
            Long subjectId, String subjectTitle, Long topicId, String topicTitle,
            Long questionId, String questionTitle, String questionSlug,
            Long codingProblemId, String codingProblemTitle, String codingProblemSlug,
            Long systemDesignId, String systemDesignTitle, String systemDesignSlug,
            Long scenarioId, String scenarioTitle, String scenarioSlug,
            int estimatedMinutes, TaskStatus status, int sortOrder
    ) {
    }

    public record RoadmapDetail(RoadmapSummary summary, List<TaskDto> tasks) {
    }
}
