package com.academy.question;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class QuestionTaxonomyClassifierTest {

    private final QuestionTaxonomyClassifier classifier = new QuestionTaxonomyClassifier();

    private static Subject subject(long id, String slug, String title, int order) {
        Subject s = new Subject();
        s.setId(id);
        s.setSlug(slug);
        s.setTitle(title);
        s.setSortOrder(order);
        return s;
    }

    private static Topic topic(long id, long subjectId, String slug, String title, int order) {
        Topic t = new Topic();
        t.setId(id);
        t.setSubjectId(subjectId);
        t.setSlug(slug);
        t.setTitle(title);
        t.setSortOrder(order);
        return t;
    }

    private List<Subject> subjects() {
        return List.of(
                subject(1, "core-java", "Core Java", 1),
                subject(2, "kafka-messaging", "Kafka & Messaging", 2),
                subject(3, "docker-kubernetes", "Docker & Kubernetes", 3));
    }

    private List<Topic> topics() {
        return List.of(
                topic(11, 1, "collections", "Collections Framework", 1),
                topic(12, 1, "streams-functional", "Streams & Functional", 2),
                topic(21, 2, "consumers-groups", "Consumers & Consumer Groups", 1),
                topic(31, 3, "kubernetes-workloads", "Kubernetes Workloads", 1));
    }

    @Test
    void classifiesClearCoreJavaHashMapQuestionConfidently() {
        var result = classifier.classify(
                "How does HashMap handle collisions and resizing in Java?",
                "HashMap uses buckets with linked lists and treeifies long chains using hashCode and equals.",
                "HashMap computes a spread hash, resolves collisions with equals and resizes at the load factor threshold.",
                "Use HashMap when constant time average lookup is needed.",
                null, null, List.of("java", "collections", "hashmap"), subjects(), topics());
        assertEquals("CONFIDENT", result.status());
        assertEquals("core-java", result.subjectSlug());
        assertEquals("collections", result.topicSlug());
        assertTrue(result.confidence() > 0.5);
        assertFalse(result.evidence().isEmpty());
    }

    @Test
    void classifiesKafkaConsumerQuestionConfidently() {
        var result = classifier.classify(
                "How do Kafka consumer groups commit offsets and handle rebalance?",
                "Consumers in a consumer group share partitions; offset commit tracks progress and consumer lag.",
                "The group coordinator triggers a rebalance when members change and assigns partitions across consumers.",
                "Monitor consumer lag and rebalance storms in production Kafka clusters.",
                null, null, List.of("kafka", "consumer group"), subjects(), topics());
        assertEquals("CONFIDENT", result.status());
        assertEquals("kafka-messaging", result.subjectSlug());
        assertEquals("consumers-groups", result.topicSlug());
    }

    @Test
    void marksWeakOrMissingEvidenceNeedsReviewInsteadOfGuessing() {
        var result = classifier.classify(
                "What is the most important thing you learned this year?",
                "It depends on the situation and the team.",
                "There is no single answer.",
                "Choose carefully.", null, null, List.of(), subjects(), topics());
        assertEquals("NEEDS_REVIEW", result.status());
        assertFalse(result.confident());
        assertTrue(result.reason().toLowerCase().contains("needs review"));
    }

    @Test
    void marksSubjectOnlyEvidenceNeedsReview() {
        var result = classifier.classify(
                "Explain polymorphism in object oriented programming",
                "Polymorphism lets one interface represent multiple implementations.",
                "Inheritance and abstraction support polymorphic behavior.", null, null, null,
                List.of(), subjects(), topics());
        assertEquals("NEEDS_REVIEW", result.status());
        assertTrue(result.evidence().stream().anyMatch(e -> e.startsWith("subject:")));
        assertFalse(result.reason().toLowerCase().contains("reliable"));
    }

    @Test
    void returnsNeedsReviewWhenTaxonomyIsEmpty() {
        var result = classifier.classify("HashMap", "answer", "answer", "answer",
                null, null, List.of(), List.of(), List.of());
        assertEquals("NEEDS_REVIEW", result.status());
        assertEquals(0.0, result.confidence());
    }

    @Test
    void missingTopicsStillReturnsNeedsReviewWithoutTopic() {
        var result = classifier.classify(
                "How does HashMap handle collisions?",
                "HashMap uses hashCode and equals with buckets.",
                "Detailed HashMap internals", "Real world HashMap usage", null, null,
                List.of("hashmap"), List.of(subject(1, "core-java", "Core Java", 1)), List.of());
        assertEquals("NEEDS_REVIEW", result.status());
        assertNull(result.topicId());
    }
}
