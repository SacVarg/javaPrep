package com.academy.resource;

import com.academy.configuration.AppProperties;
import org.junit.jupiter.api.Test;

import java.net.URI;

import static org.junit.jupiter.api.Assertions.*;

class ResourceIngestionServiceExtractionTest {

    private final ResourceIngestionService service = new ResourceIngestionService(
            new AppProperties(), new UrlSafetyValidator(), null, null, null,
            null, null, null, null, null, null);

    @Test
    void extractsMediumStyleMetadataAndReadableContentWithJsoup() {
        String html = """
                <html><head>
                  <title>Medium</title>
                  <title>Top 50 Java Interview Questions and Answers (2026 Edition) | by umesh kushwaha | Medium</title>
                  <meta property="og:title" content="Top 50 Java Interview Questions and Answers (2026 Edition)">
                  <meta property="og:description" content="Your complete guide to cracking the Java technical interview.">
                  <meta property="og:site_name" content="Medium">
                  <meta name="author" content="umesh kushwaha">
                  <meta property="article:published_time" content="2026-05-02T08:00:13.921Z">
                </head><body>
                  <nav>Site navigation noise</nav>
                  <article>
                    <h1>Top 50 Java Interview Questions and Answers (2026 Edition)</h1>
                    <h2>Q1. What is the difference between JDK, JRE, and JVM?</h2>
                    <p>JVM runs Java bytecode. JDK includes the JRE and developer tools.</p>
                    <ul><li>JRE for end users</li><li>JDK for developers</li></ul>
                    <pre><span>String a = "hello";<br>String b = "hello";</span></pre>
                  </article>
                  <script>noiseThatShouldBeRemoved()</script>
                </body></html>
                """;
        ResourceIngestionService.ExtractedPage page = service.extractPage(
                html, "text/html; charset=utf-8", URI.create("https://medium.com/@author/example-article"));
        assertEquals("Top 50 Java Interview Questions and Answers (2026 Edition)", page.title());
        assertTrue(page.description().contains("cracking the Java technical interview"));
        assertEquals("Medium", page.siteName());
        assertEquals("umesh kushwaha", page.author());
        assertEquals("2026-05-02T08:00:13.921Z", page.publishedTime());
        assertTrue(page.text().contains("- JRE for end users"), page.text());
        assertTrue(page.text().contains("String a = \"hello\";\nString b = \"hello\";"), page.text());
        assertFalse(page.text().contains("noiseThatShouldBeRemoved"));
        assertFalse(page.text().contains("Site navigation noise"));
    }

    @Test
    void buildsGenericReaderFallbackUriForPublicHosts() {
        URI medium = URI.create("https://medium.com/@author/article-slug?source=feed");
        URI proxy = service.buildReaderProxyUri(medium);
        assertNotNull(proxy);
        assertEquals("https://medium-com.translate.goog/@author/article-slug?source=feed&_x_tr_sl=auto&_x_tr_tl=en&_x_tr_hl=en",
                proxy.toString());

        URI docs = URI.create("https://docs.example.org/guide/java");
        assertEquals("https://docs-example-org.translate.goog/guide/java?_x_tr_sl=auto&_x_tr_tl=en&_x_tr_hl=en",
                service.buildReaderProxyUri(docs).toString());

        assertNull(service.buildReaderProxyUri(URI.create("http://127.0.0.1/secret")));
        assertNull(service.buildReaderProxyUri(URI.create("https://medium-com.translate.goog/article")));
        assertNull(service.buildReaderProxyUri(URI.create("https://example.com:8443/article")));
    }
}
