package com.academy.revision;

import com.academy.common.enums.ProgressStatus;
import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.*;

class SpacedRepetitionTest {

    private static final Instant NOW = Instant.parse("2026-01-10T10:00:00Z");

    @Test
    void firstSuccessfulReviewSchedulesOneDayLater() {
        SpacedRepetition.State state = SpacedRepetition.review(0, 2.5, 0, 5, NOW);

        assertEquals(1, state.repetitions());
        assertEquals(1, state.intervalDays());
        assertEquals(NOW.plusSeconds(24 * 3600), state.nextReviewAt());
        assertTrue(state.easeFactor() > 2.5);
    }

    @Test
    void secondSuccessfulReviewUsesSixDayInterval() {
        SpacedRepetition.State state = SpacedRepetition.review(1, 2.6, 1, 4, NOW);

        assertEquals(2, state.repetitions());
        assertEquals(6, state.intervalDays());
        assertEquals(NOW.plusSeconds(6L * 24 * 3600), state.nextReviewAt());
    }

    @Test
    void laterReviewGrowsIntervalByEaseFactor() {
        SpacedRepetition.State state = SpacedRepetition.review(2, 2.5, 6, 5, NOW);

        assertEquals(3, state.repetitions());
        assertEquals(15, state.intervalDays()); // round(6 * 2.5)
    }

    @Test
    void lowRatingResetsRepetitionsAndSchedulesRetry() {
        SpacedRepetition.State ratingOne = SpacedRepetition.review(4, 2.4, 20, 1, NOW);
        assertEquals(0, ratingOne.repetitions());
        assertEquals(0, ratingOne.intervalDays());
        assertEquals(NOW.plusSeconds(4 * 3600), ratingOne.nextReviewAt());
        assertEquals(2.4, ratingOne.easeFactor());

        SpacedRepetition.State ratingTwo = SpacedRepetition.review(3, 2.2, 10, 2, NOW);
        assertEquals(0, ratingTwo.repetitions());
        assertEquals(NOW.plusSeconds(24 * 3600), ratingTwo.nextReviewAt());
    }

    @Test
    void easeFactorNeverDropsBelowMinimum() {
        SpacedRepetition.State state = SpacedRepetition.review(1, 1.3, 1, 3, NOW);
        assertTrue(state.easeFactor() >= 1.3);
    }

    @Test
    void ratingOutsideRangeIsClamped() {
        SpacedRepetition.State low = SpacedRepetition.review(0, 2.5, 0, -10, NOW);
        assertEquals(0, low.repetitions());
        assertEquals(NOW.plusSeconds(4 * 3600), low.nextReviewAt());

        SpacedRepetition.State high = SpacedRepetition.review(0, 2.5, 0, 99, NOW);
        assertEquals(1, high.repetitions());
        assertEquals(1, high.intervalDays());
    }

    @Test
    void markStatusSetsExplicitSchedule() {
        SpacedRepetition.State mastered = SpacedRepetition.mark(ProgressStatus.MASTERED, 2.5, NOW);
        assertEquals(1, mastered.repetitions());
        assertEquals(7, mastered.intervalDays());
        assertEquals(NOW.plusSeconds(7L * 24 * 3600), mastered.nextReviewAt());

        SpacedRepetition.State learning = SpacedRepetition.mark(ProgressStatus.LEARNING, 2.5, NOW);
        assertEquals(2, learning.intervalDays());

        SpacedRepetition.State needsRevision = SpacedRepetition.mark(ProgressStatus.NEEDS_REVISION, 2.5, NOW);
        assertEquals(1, needsRevision.intervalDays());
        assertEquals(0, needsRevision.repetitions());

        SpacedRepetition.State notStarted = SpacedRepetition.mark(ProgressStatus.NOT_STARTED, 2.5, NOW);
        assertNull(notStarted.nextReviewAt());
    }

    @Test
    void statusForRatingMapsThreeBands() {
        assertEquals(ProgressStatus.NEEDS_REVISION, SpacedRepetition.statusForRating(1));
        assertEquals(ProgressStatus.NEEDS_REVISION, SpacedRepetition.statusForRating(2));
        assertEquals(ProgressStatus.LEARNING, SpacedRepetition.statusForRating(3));
        assertEquals(ProgressStatus.MASTERED, SpacedRepetition.statusForRating(4));
        assertEquals(ProgressStatus.MASTERED, SpacedRepetition.statusForRating(5));
    }
}
