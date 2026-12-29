package com.academy.question;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class AnswerConsolidatorTest {

    private static final String BASE = "Use an immutable value object for money and validate inputs at the API boundary so rounding and invalid values cannot leak into the domain layer.";

    @Test
    void consolidatesIdenticalSectionsIntoTheInterviewReadyAnswer() {
        AnswerConsolidator.Result result = AnswerConsolidator.consolidate(BASE, BASE, BASE);

        assertTrue(result.changed());
        assertEquals(BASE, result.quick());
        assertEquals("", result.detailed());
        assertEquals("", result.realWorld());
        assertEquals(2, result.removedBlocks());
        assertFalse(result.reasons().isEmpty());
    }

    @Test
    void keepsGenuinelyDistinctSectionsUnchanged() {
        String quick = "Cache immutable reference data in memory and refresh it on a short, explicit schedule.";
        String detailed = "A local Caffeine cache with a maximum size and refresh-after policy avoids a database round trip on every request. Record cache hits, misses, evictions and load latency so stale values and a stampeding cache can be detected before they become incidents.";
        String realWorld = "During a product-catalog launch we cached category lookups, saw hit rate drop to 12% after a bad deploy, and added a metric alert that caught the next cache-key bug in staging.";

        AnswerConsolidator.Result result = AnswerConsolidator.consolidate(quick, detailed, realWorld);

        assertFalse(result.changed());
        assertEquals(quick, result.quick());
        assertEquals(detailed, result.detailed());
        assertEquals(realWorld, result.realWorld());
        assertEquals(0, result.removedBlocks());
    }

    @Test
    void mergesSimilarAnswerFamiliesWithoutDroppingUniqueDetails() {
        String quick = BASE + " Also keep the public API small and document every failure mode so callers can handle errors explicitly.";
        String detailed = quick + "\n\nFor persistence, store the currency code alongside the minor-unit amount instead of relying on a database default.";
        String realWorld = quick;

        AnswerConsolidator.Result result = AnswerConsolidator.consolidate(quick, detailed, realWorld);

        assertTrue(result.changed());
        assertEquals("", result.detailed());
        assertEquals("", result.realWorld());
        assertTrue(result.quick().contains(BASE));
        assertTrue(result.quick().contains("store the currency code alongside the minor-unit amount"));
        assertEquals(2, result.removedBlocks());
    }

    @Test
    void keepsExtraTechnicalDetailsWhenOneParagraphContainsAnother() {
        String extra = "Also store the ISO currency code beside the minor-unit amount and reject mixed currencies in the constructor.";
        String quick = BASE;
        String detailed = BASE + " " + extra;
        String realWorld = "During a checkout migration, keeping currency beside minor units prevented a 100x conversion error in the ledger.";

        AnswerConsolidator.Result result = AnswerConsolidator.consolidate(quick, detailed, realWorld);

        assertTrue(result.changed());
        assertTrue(result.quick().contains(BASE));
        assertTrue(result.quick().contains("ISO currency code"), "overlapping detailed paragraph must not be dropped when it carries extra detail");
        assertEquals("", result.detailed());
        assertEquals(realWorld, result.realWorld());
        assertEquals(1, result.removedBlocks());
    }

    @Test
    void keepsExtraDetailsWhenMergingASimilarAnswerFamily() {
        String extra = "Also store the ISO currency code beside the minor-unit amount and reject mixed currencies in the constructor.";
        String quick = BASE;
        String detailed = BASE + " " + extra;
        String realWorld = BASE;

        AnswerConsolidator.Result result = AnswerConsolidator.consolidate(quick, detailed, realWorld);

        assertTrue(result.changed());
        assertTrue(result.quick().contains(BASE));
        assertTrue(result.quick().contains("ISO currency code"));
        assertEquals("", result.detailed());
        assertEquals("", result.realWorld());
        assertEquals(2, result.removedBlocks());
    }

    @Test
    void removesRepeatedParagraphsWithinASectionWhileKeepingTheFirstOccurrence() {
        String quick = "Explain why a database index speeds up selective lookups but adds write amplification and storage cost.";
        String paragraph = "Composite indexes follow the leftmost-prefix rule: a query filtering on the first column can use index (a, b), while a query filtering only on b generally cannot.";
        String detailed = paragraph + "\n\n" + paragraph + "\n\nInspect query plans after realistic data volumes before adding indexes.";
        String realWorld = "An orders dashboard added an index on (tenant_id, created_at) and reduced p95 latency from 900 ms to 40 ms without increasing write latency noticeably.";

        AnswerConsolidator.Result result = AnswerConsolidator.consolidate(quick, detailed, realWorld);

        assertTrue(result.changed());
        assertEquals(quick, result.quick());
        assertEquals(1, occurrences(result.detailed(), paragraph));
        assertTrue(result.detailed().contains("Inspect query plans after realistic data volumes"));
        assertEquals(realWorld, result.realWorld());
        assertEquals(1, result.removedBlocks());
    }

    @Test
    void preservesFencedCodeBlocksAndOnlyRemovesIdenticalCode() {
        String code = "```java\nrecord Money(String currency, long minorUnits) {}\n```";
        String quick = "Model money with a currency and integer minor units rather than floating point.";
        String detailed = "Use a record that validates currency and minor units.\n\n" + code;
        String realWorld = code;

        AnswerConsolidator.Result result = AnswerConsolidator.consolidate(quick, detailed, realWorld);

        assertEquals(quick, result.quick());
        assertTrue(result.detailed().contains("record Money"));
        assertTrue(result.realWorld().isBlank(), "duplicate code-only real-world section should be removed");
        assertEquals(1, result.removedBlocks());
    }

    private static int occurrences(String haystack, String needle) {
        int count = 0;
        int from = 0;
        while ((from = haystack.indexOf(needle, from)) >= 0) {
            count++;
            from += needle.length();
        }
        return count;
    }
}
