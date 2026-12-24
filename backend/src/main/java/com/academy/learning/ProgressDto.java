package com.academy.learning;

import com.academy.common.enums.EntityType;
import com.academy.common.enums.ProgressStatus;

import java.time.Instant;

public record ProgressDto(
        EntityType entityType,
        Long entityId,
        ProgressStatus status,
        Integer confidence,
        int attemptsCount,
        int correctCount,
        Instant lastReviewedAt,
        Instant nextReviewAt,
        int intervalDays,
        double easeFactor,
        int repetitions
) {
    public static ProgressDto from(UserProgress p) {
        return new ProgressDto(p.getEntityType(), p.getEntityId(), p.getStatus(), p.getConfidence(),
                p.getAttemptsCount(), p.getCorrectCount(), p.getLastReviewedAt(), p.getNextReviewAt(),
                p.getIntervalDays(), p.getEaseFactor(), p.getRepetitions());
    }

    public static ProgressDto notStarted(EntityType type, Long entityId) {
        return new ProgressDto(type, entityId, ProgressStatus.NOT_STARTED, null, 0, 0,
                null, null, 0, 2.5, 0);
    }
}
