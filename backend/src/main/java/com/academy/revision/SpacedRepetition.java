package com.academy.revision;

import com.academy.common.enums.ProgressStatus;

import java.time.Duration;
import java.time.Instant;

/**
 * SM-2 style spaced repetition used by the revision engine. A self rating of
 * 1-5 maps to an SM-2 quality of 1-5:
 *   1-2 -> needs revision (retry after 4 hours / 1 day)
 *   3   -> learning (short interval)
 *   4-5 -> mastered (growing interval, ease factor adjusted by recall quality)
 */
public final class SpacedRepetition {

    private SpacedRepetition() {
    }

    public record State(int repetitions, double easeFactor, int intervalDays, Instant nextReviewAt) {
    }

    public static State review(int oldRepetitions, double oldEaseFactor, int oldIntervalDays, int quality, Instant now) {
        int q = Math.max(1, Math.min(5, quality));
        double ef = oldEaseFactor <= 0 ? 2.5 : oldEaseFactor;
        if (q < 3) {
            Duration retryDelay = q <= 1 ? Duration.ofHours(4) : Duration.ofDays(1);
            return new State(0, ef, 0, now.plus(retryDelay));
        }
        int repetitions = oldRepetitions + 1;
        int interval;
        if (repetitions == 1) {
            interval = 1;
        } else if (repetitions == 2) {
            interval = 6;
        } else {
            interval = Math.max(1, (int) Math.round(Math.max(oldIntervalDays, 1) * ef));
        }
        double delta = 0.1 - (5 - q) * (0.08 + (5 - q) * 0.02);
        ef = Math.max(1.3, Math.round((ef + delta) * 100.0) / 100.0);
        return new State(repetitions, ef, interval, now.plus(Duration.ofDays(interval)));
    }

    /**
     * State produced by an explicit "mark as" action rather than a study attempt.
     */
    public static State mark(ProgressStatus status, double currentEaseFactor, Instant now) {
        double ef = currentEaseFactor <= 0 ? 2.5 : currentEaseFactor;
        return switch (status) {
            case MASTERED -> new State(1, ef, 7, now.plus(Duration.ofDays(7)));
            case LEARNING -> new State(0, ef, 2, now.plus(Duration.ofDays(2)));
            case NEEDS_REVISION -> new State(0, ef, 1, now);
            case NOT_STARTED -> new State(0, 2.5, 0, null);
        };
    }

    public static ProgressStatus statusForRating(int rating) {
        if (rating >= 4) return ProgressStatus.MASTERED;
        if (rating == 3) return ProgressStatus.LEARNING;
        return ProgressStatus.NEEDS_REVISION;
    }
}
