package com.academy.resource;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.net.URI;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class InterviewQaExtractorTest {

    private final InterviewQaExtractor extractor = new InterviewQaExtractor(new ObjectMapper());
    private final URI uri = URI.create("https://example.com/guides/java-interview");

    @Test
    void extractsFaqJsonLdIncludingHtmlAnswersAndCode() {
        String html = """
                <html><head><title>Java Interview FAQ</title>
                <script type="application/ld+json">
                {"@context":"https://schema.org","@type":"FAQPage","mainEntity":[
                  {"@type":"Question","name":"What is a Java HashMap load factor?",
                   "acceptedAnswer":{"@type":"Answer","text":"<p>The default load factor is 0.75.</p><pre>new HashMap&lt;&gt;(16, 0.75f)</pre>"}},
                  {"@type":"Question","name":"Why is String immutable in Java?",
                   "acceptedAnswer":{"@type":"Answer","text":"Immutability makes hashing, caching and sharing thread-safe."}}
                ]}
                </script></head><body><main><p>FAQ page</p></main></body></html>
                """;
        List<InterviewQaExtractor.ExtractedQa> qa = extractor.extract(html, "text/html; charset=utf-8", uri);
        assertEquals(2, qa.size());
        InterviewQaExtractor.ExtractedQa first = qa.get(0);
        assertEquals("What is a Java HashMap load factor?", first.question());
        assertTrue(first.answer().contains("0.75"));
        assertTrue(first.codeExample() != null && first.codeExample().contains("HashMap"));
        assertEquals("json-ld", first.method());
    }

    @Test
    void extractsMicrodataQuestionAndAnswer() {
        String html = """
                <html><body><article>
                <div itemscope itemtype="https://schema.org/Question">
                  <h2 itemprop="name">How does Spring Boot auto-configuration work?</h2>
                  <div itemprop="acceptedAnswer" itemscope itemtype="https://schema.org/Answer">
                    <div itemprop="text">It loads auto-configuration classes and applies @Conditional rules based on the classpath.</div>
                  </div>
                </div>
                </article></body></html>
                """;
        List<InterviewQaExtractor.ExtractedQa> qa = extractor.extract(html, "text/html", uri);
        assertEquals(1, qa.size());
        assertEquals("How does Spring Boot auto-configuration work?", qa.get(0).question());
        assertTrue(qa.get(0).answer().contains("@Conditional"));
    }

    @Test
    void extractsDetailsSummaryAccordion() {
        String html = """
                <html><body><main>
                <details><summary>What is the difference between checked and unchecked exceptions?</summary>
                  <p>Checked exceptions must be declared or caught at compile time, while unchecked exceptions extend RuntimeException.</p>
                </details>
                <details><summary>How do virtual threads improve throughput?</summary>
                  <p>Virtual threads are lightweight and unmount from carrier threads during blocking I/O, reducing thread-pool pressure.</p>
                </details>
                </main></body></html>
                """;
        List<InterviewQaExtractor.ExtractedQa> qa = extractor.extract(html, "text/html", uri);
        assertEquals(2, qa.size());
        assertTrue(qa.get(0).question().contains("checked and unchecked"));
        assertTrue(qa.get(1).answer().contains("carrier threads"));
    }

    @Test
    void extractsHeadingQuestionWithParagraphsAndCode() {
        String html = """
                <html><body><article><h1>Java Concurrency Interview Guide</h1>
                <p>This guide covers concurrency questions asked in backend interviews.</p>
                <h2>How does synchronized work in Java?</h2>
                <p>Every object has an intrinsic monitor lock. Entering a synchronized block acquires the monitor and exiting releases it.</p>
                <p>It provides mutual exclusion and happens-before visibility guarantees.</p>
                <pre>synchronized (lock) { counter++; }</pre>
                <h2>What is a ReentrantLock?</h2>
                <p>A ReentrantLock is an explicit lock with tryLock, fairness and interruptible acquisition support.</p>
                </article></body></html>
                """;
        List<InterviewQaExtractor.ExtractedQa> qa = extractor.extract(html, "text/html", uri);
        assertTrue(qa.size() >= 2, "expected two heading questions, got " + qa);
        InterviewQaExtractor.ExtractedQa first = qa.stream().filter(q -> q.question().contains("synchronized")).findFirst().orElseThrow();
        assertTrue(first.answer().contains("happens-before"));
        assertTrue(first.codeExample() != null && first.codeExample().contains("counter++"));
    }

    @Test
    void extractsClassBasedAccordionAndTableAndDefinitionList() {
        String html = """
                <html><body><main>
                <div class="faq-item">
                  <button class="accordion-button" aria-controls="ans-1">Why use Redis cache-aside?</button>
                  <div id="ans-1" class="accordion-content"><p>Cache-aside reads from cache first and loads from the database on a miss, then populates the cache.</p></div>
                </div>
                <table>
                  <tr><th>Question</th><th>Answer</th></tr>
                  <tr><td>What is database index selectivity?</td><td>Selectivity measures how uniquely an index key identifies rows; high selectivity makes index scans efficient.</td></tr>
                </table>
                <dl>
                  <dt>What is MVCC in PostgreSQL?</dt>
                  <dd>Multiversion concurrency control keeps row versions so readers and writers avoid blocking each other.</dd>
                </dl>
                </main></body></html>
                """;
        List<InterviewQaExtractor.ExtractedQa> qa = extractor.extract(html, "text/html", uri);
        assertEquals(3, qa.size(), "expected class-based, table and definition list pairs: " + qa);
        assertTrue(qa.stream().anyMatch(q -> q.question().contains("Redis") && q.answer().toLowerCase().contains("cache-aside")), qa.toString());
        assertTrue(qa.stream().anyMatch(q -> q.question().contains("selectivity") && q.answer().contains("index scans")));
        assertTrue(qa.stream().anyMatch(q -> q.question().contains("MVCC") && q.answer().contains("row versions")));
    }

    @Test
    void extractsBoldInlineQuestionAndPlainTextBlocks() {
        String html = """
                <html><body><article>
                <p><strong>What happens when a thread calls wait()?</strong> It releases the monitor and waits until another thread calls notify or notifyAll on the same object.</p>
                </article></body></html>
                """;
        List<InterviewQaExtractor.ExtractedQa> qa = extractor.extract(html, "text/html", uri);
        assertEquals(1, qa.size());
        assertTrue(qa.get(0).answer().contains("releases the monitor"));

        String plain = """
                Q: What is a Java Stream?
                A: A Stream is a lazy sequence of elements supporting declarative pipeline operations.
                Q: Why is Optional useful?
                A: Optional makes the possible absence of a return value explicit in the method signature.
                """;
        List<InterviewQaExtractor.ExtractedQa> plainQa = extractor.extract(plain, "text/plain", uri);
        assertEquals(2, plainQa.size());
        assertTrue(plainQa.get(0).answer().contains("lazy sequence"));
    }

    @Test
    void doesNotTreatTimeExpressionsLikeAMAsInlineAnswerMarkers() {
        String plain = """
                Q: What does 9 a.m. UTC represent in java.time?
                A: It is 09:00 Coordinated Universal Time, represented with ZoneOffset.UTC.
                """;
        List<InterviewQaExtractor.ExtractedQa> plainQa = extractor.extract(plain, "text/plain", uri);
        assertEquals(1, plainQa.size(), plainQa.toString());
        assertEquals("What does 9 a.m. UTC represent in java.time?", plainQa.get(0).question());
        assertTrue(plainQa.get(0).answer().contains("09:00 Coordinated Universal Time"), plainQa.get(0).answer());

        String html = """
                <html><body><article>
                <h2>Q: Why do logs show 9 a.m. and 5 p.m. timestamps?</h2>
                <p>Logs use a 12-hour clock with a.m. and p.m. markers; parse them with a locale-aware formatter before comparing instants.</p>
                </article></body></html>
                """;
        List<InterviewQaExtractor.ExtractedQa> htmlQa = extractor.extract(html, "text/html", uri);
        assertEquals(1, htmlQa.size(), htmlQa.toString());
        assertEquals("Why do logs show 9 a.m. and 5 p.m. timestamps?", htmlQa.get(0).question());
        assertTrue(htmlQa.get(0).answer().contains("locale-aware formatter"), htmlQa.get(0).answer());
    }

    @Test
    void deduplicatesRepeatedQuestionsAndKeepsLongerAnswer() {
        String html = """
                <html><body><main>
                <div itemscope itemtype="https://schema.org/Question">
                  <h2 itemprop="name">What is a HashMap collision?</h2>
                  <div itemprop="acceptedAnswer" itemscope itemtype="https://schema.org/Answer">
                    <div itemprop="text">A collision happens when two keys map to the same bucket.</div>
                  </div>
                </div>
                <h2>What is a HashMap collision?</h2>
                <p>A collision happens when two keys map to the same bucket. Java resolves collisions using linked nodes and treeifies a bucket when it grows large.</p>
                </main></body></html>
                """;
        List<InterviewQaExtractor.ExtractedQa> qa = extractor.extract(html, "text/html", uri);
        assertEquals(1, qa.size());
        assertTrue(qa.get(0).answer().contains("treeifies"));
    }

    @Test
    void returnsEmptyForPagesWithoutQuestionAnswerPairs() {
        String html = """
                <html><head><title>About the author</title></head><body><main>
                <h1>About the author</h1>
                <p>Jane writes articles about Java and distributed systems.</p>
                <p>Contact her for consulting engagements.</p>
                </main></body></html>
                """;
        assertTrue(extractor.extract(html, "text/html", uri).isEmpty());
        assertTrue(extractor.extract("", "text/html", uri).isEmpty());
    }

    @Test
    void extractsMediumStyleHeadingQuestionsWithSectionHeadingsListsAndCode() {
        String html = """
                <html><body><article>
                <h1>Top Java Interview Questions</h1>
                <h2>Section 1: Core Java Basics</h2>
                <h2>Q1. What is the difference between JDK, JRE, and JVM?</h2>
                <p>JVM runs Java bytecode. JRE includes the JVM and class libraries. JDK includes the JRE and developer tools.</p>
                <ul><li>JRE for end users</li><li>JDK for developers</li></ul>
                <pre><span>String a = new String("hello");<br>String b = new String("hello");</span></pre>
                <h2>Q2. What are the eight primitive data types?</h2>
                <p>Java has byte, short, int, long, float, double, char and boolean.</p>
                <blockquote><p>Use wrapper classes when working with generics.</p></blockquote>
                <p><strong>does NOT execute when:</strong> this bold sentence fragment must not become a question.</p>
                </article></body></html>
                """;
        List<InterviewQaExtractor.ExtractedQa> qa = extractor.extract(html, "text/html; charset=utf-8", uri);
        assertEquals(2, qa.size(), qa.toString());
        assertTrue(qa.stream().noneMatch(q -> q.question().contains("Section 1")), qa.toString());
        InterviewQaExtractor.ExtractedQa first = qa.stream()
                .filter(q -> q.question().contains("JDK, JRE, and JVM")).findFirst().orElseThrow();
        assertEquals("What is the difference between JDK, JRE, and JVM?", first.question());
        assertTrue(first.answer().contains("- JRE for end users"), first.answer());
        assertTrue(first.answer().contains("- JDK for developers"), first.answer());
        assertTrue(first.answer().contains("```"), first.answer());
        assertTrue(first.answer().contains("String a = new String"), first.answer());
        assertTrue(first.codeExample() != null && first.codeExample().contains("String b = new String"),
                "Medium-style <br> line breaks in <pre> must be preserved: " + first.codeExample());
        assertTrue(first.codeExample().contains("\n"), "code lines must remain separated");
        InterviewQaExtractor.ExtractedQa second = qa.stream()
                .filter(q -> q.question().contains("primitive data types")).findFirst().orElseThrow();
        assertEquals("What are the eight primitive data types?", second.question());
        assertTrue(second.answer().contains("wrapper classes"), second.answer());
    }
}
