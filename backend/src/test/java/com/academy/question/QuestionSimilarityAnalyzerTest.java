package com.academy.question;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class QuestionSimilarityAnalyzerTest {

    private final QuestionSimilarityAnalyzer analyzer = new QuestionSimilarityAnalyzer();

    private static QuestionSimilarityAnalyzer.QuestionText q(long id, String title, String quick, String detailed,
                                                             String realWorld) {
        return new QuestionSimilarityAnalyzer.QuestionText(id, title, quick, detailed, realWorld, null, null, List.of());
    }

    @Test
    void detectsExactNormalizedTitleDuplicates() {
        var first = q(1, "Q1. What is a HashMap in Java?", "Map implementation", "Detailed answer", "Example");
        var second = q(2, "What is a HashMap in Java?", "Different quick", "Different detailed", "Different example");
        var result = analyzer.compare(analyzer.features(first), analyzer.features(second));
        assertTrue(result.exact());
        assertTrue(result.similar());
        assertTrue(result.reasons().stream().anyMatch(r -> r.contains("Exact normalized title")));
    }

    @Test
    void detectsExactContentDuplicatesWithDifferentTitles() {
        String quick = "A HashMap stores key value pairs in buckets and resolves collisions with a linked list or tree.";
        String detailed = "HashMap computes a spread hash, finds a bucket, compares keys with equals and uses hashCode. "
                + "It resizes when the load factor is exceeded and converts long buckets to red-black trees.";
        String realWorld = "Use HashMap for O(1) average lookup when key equality is stable and iteration order is not required.";
        var first = q(1, "How does HashMap store entries?", quick, detailed, realWorld);
        var second = q(2, "Explain Java HashMap internals", quick, detailed, realWorld);
        var result = analyzer.compare(analyzer.features(first), analyzer.features(second));
        assertTrue(result.exact());
        assertTrue(result.reasons().stream().anyMatch(r -> r.contains("answer content")));
    }

    @Test
    void detectsNearDuplicatesWithSimilarTitleAndAnswers() {
        var first = q(1, "Explain HashMap collision handling in Java",
                "HashMap handles collisions using buckets with linked lists that become red-black trees.",
                "When two keys land in the same bucket HashMap compares hash and equals and appends to the bucket chain. "
                        + "Long chains are treeified to keep lookup logarithmic and resize rehashes all entries.",
                "Hash collisions are normal and a good key class implements equals and hashCode consistently.");
        var second = q(2, "Describe HashMap collision handling in Java",
                "HashMap handles collisions using buckets with linked lists which become red-black trees.",
                "When two keys land in the same bucket HashMap compares hash and equals and appends to the bucket chain. "
                        + "Long chains are treeified to keep lookup logarithmic while resize rehashes all stored entries.",
                "Hash collisions are normal and a good key class implements equals and hashCode consistently.");
        var result = analyzer.compare(analyzer.features(first), analyzer.features(second));
        assertFalse(result.exact(), "slightly different answers should not be exact");
        assertTrue(result.similar(), "near duplicate should be detected: " + result);
        assertTrue(result.titleJaccard() >= 0.82);
    }

    @Test
    void doesNotTreatQuestionsSharingKeywordsAsDuplicates() {
        var kafkaConsumer = q(1, "How does a Kafka consumer group rebalance partitions?",
                "Consumers join a group coordinator which assigns partitions during rebalance.",
                "The group coordinator tracks members and triggers rebalance when consumers join or leave; "
                        + "partition assignment is balanced across live consumers and offsets are committed per partition.",
                "A new consumer joining a group causes partition ownership to move and consumer lag to be monitored.");
        var kafkaProducer = q(2, "How does a Kafka producer batch and compress records?",
                "Producers buffer records per partition and send batches according to linger and batch size.",
                "The producer accumulator groups records by partition, compresses batches with the configured codec, "
                        + "and sends them to the leader broker; acks and retries control delivery guarantees for the batch.",
                "High throughput pipelines tune linger ms and compression to trade latency for fewer broker requests.");
        var result = analyzer.compare(analyzer.features(kafkaConsumer), analyzer.features(kafkaProducer));
        assertFalse(result.exact());
        assertFalse(result.similar(), "shared Kafka keyword must not merge distinct questions: " + result);
    }

    @Test
    void doesNotMergeShortKeywordQuestions() {
        var list = analyzer.compareAll(List.of(
                q(1, "What is a Java List?", "An ordered collection.", "Lists allow positional access and duplicates.", "ArrayList"),
                q(2, "What is a Java Set?", "A unique collection.", "Sets reject duplicate elements and model mathematical sets.", "HashSet")
        ));
        assertEquals(1, list.size());
        assertFalse(list.get(0).exact());
        assertFalse(list.get(0).similar());
    }

    @Test
    void compareCandidateFindsExistingMatchesAndIgnoresCandidateItself() {
        var existing = List.of(
                q(10, "What is a HashMap in Java?", "Map", "Hash table answer", "Example"),
                q(11, "How do Kafka consumer groups work?", "Groups", "Coordinator rebalance and partition assignment", "Lag"));
        var candidate = q(0L, "What is a HashMap in Java", "Other", "Other answer", "Other example");
        var results = analyzer.compareCandidate(candidate, existing);
        assertEquals(2, results.size());
        var hashMap = results.stream().filter(r -> r.secondId() == 10L).findFirst().orElseThrow();
        assertTrue(hashMap.exact());
        var kafka = results.stream().filter(r -> r.secondId() == 11L).findFirst().orElseThrow();
        assertFalse(kafka.similar());
    }

    @Test
    void identicalQuestionsWithoutAnswersAreStillExact() {
        var first = q(1, "Explain Java Stream map vs flatMap", "a", "b", "c");
        var second = q(2, "Explain Java Stream map vs flatMap", "x", "y", "z");
        var result = analyzer.compare(analyzer.features(first), analyzer.features(second));
        assertTrue(result.exact());
    }
}
