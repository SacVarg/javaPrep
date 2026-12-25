package com.academy.question;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class QuestionTextNormalizerTest {

    @Test
    void normalizesCasePunctuationHtmlAndWhitespace() {
        assertEquals("what is a hashmap", QuestionTextNormalizer.normalize("  What   IS a <b>HashMap</b>?! "));
        assertEquals("hashmap collision handling", QuestionTextNormalizer.normalize("HashMap-collision/handling"));
        assertEquals("", QuestionTextNormalizer.normalize(null));
        assertEquals("", QuestionTextNormalizer.normalize("   <p></p>  "));
    }

    @Test
    void normalizesTitlesByStrippingQuestionLabelsAndNumbers() {
        assertEquals("what is a hashmap", QuestionTextNormalizer.normalizeTitle("Q1. What is a HashMap?"));
        assertEquals("what is a hashmap", QuestionTextNormalizer.normalizeTitle("Question 12: What is a HashMap"));
        assertEquals("what is a hashmap", QuestionTextNormalizer.normalizeTitle("1) What is a HashMap"));
        assertEquals("explain hashmap", QuestionTextNormalizer.normalizeTitle("FAQ - Explain HashMap"));
        assertEquals("java stream map", QuestionTextNormalizer.normalizeTitle("Java Stream &amp; Map"));
        assertEquals("", QuestionTextNormalizer.normalizeTitle(null));
    }

    @Test
    void tokenizesWithStopWordsStemmingAndDeduplication() {
        List<String> tokens = QuestionTextNormalizer.tokens("How does HashMap handle collisions and resizing in Java?");
        assertFalse(tokens.contains("how"));
        assertFalse(tokens.contains("does"));
        assertFalse(tokens.contains("and"));
        assertFalse(tokens.contains("in"));
        assertFalse(tokens.contains("java"));
        assertTrue(tokens.contains("hashmap"));
        assertEquals(tokens.size(), Set.copyOf(tokens).size(), "tokens must be unique");
        assertEquals(List.of("collision", "hashmap"), QuestionTextNormalizer.tokens("collisions collisions hashmap").stream().sorted().toList());

        Set<String> titleTokens = QuestionTextNormalizer.titleTokens("HashMap vs Hashtable");
        assertEquals(Set.of("hashmap", "hashtabl"), titleTokens);
    }

    @Test
    void jaccardAndIntersectionHandleEmptyAndNullInputs() {
        assertEquals(0.0, QuestionTextNormalizer.jaccard(null, Set.of("a")));
        assertEquals(0.0, QuestionTextNormalizer.jaccard(Set.of(), Set.of()));
        assertEquals(1.0, QuestionTextNormalizer.jaccard(Set.of("a", "b"), Set.of("a", "b")));
        assertEquals(2.0 / 3.0, QuestionTextNormalizer.jaccard(Set.of("a", "b"), Set.of("a", "b", "c")), 1e-9);
        assertEquals(1, QuestionTextNormalizer.intersectionSize(Set.of("a", "b"), Set.of("b", "c")));
        assertEquals(0, QuestionTextNormalizer.intersectionSize(null, Set.of("b")));
    }
}
