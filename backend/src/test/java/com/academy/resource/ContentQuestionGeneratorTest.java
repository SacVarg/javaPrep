package com.academy.resource;

import com.academy.ai.AiService;
import com.academy.common.ApiException;
import com.academy.configuration.AppProperties;
import com.academy.question.Subject;
import com.academy.question.Topic;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class ContentQuestionGeneratorTest {

    private AiService aiService;
    private GeneratedQuestionWriter writer;
    private ContentQuestionGenerator generator;
    private ResourceIngestionJob job;
    private LearningResource resource;
    private IngestionClassifier.Classification classification;

    @BeforeEach
    void setUp() {
        aiService = mock(AiService.class);
        writer = mock(GeneratedQuestionWriter.class);
        generator = new ContentQuestionGenerator(aiService, writer, new ObjectMapper());
        job = new ResourceIngestionJob();
        job.setId(7L);
        job.setUrl("https://example.com/article");
        job.setRequestedBy(1L);
        resource = new LearningResource();
        resource.setId(11L);
        resource.setUrl("https://example.com/article");
        resource.setTitle("Spring Boot Actuator Guide");
        resource.setSummary("Health probes and metrics for Spring Boot services.");
        resource.setExtractedContent("Actuator exposes health, liveness and readiness probes for Kubernetes.");
        classification = new IngestionClassifier.Classification(3L, "spring-boot", "Spring Boot",
                5L, "actuator-observability", "Actuator & Observability", "Actuator & Observability",
                true, false);
    }

    @Test
    void reportsNotConfiguredWhenProviderIsDisabledOrMissingKey() {
        when(aiService.status(1L)).thenReturn(new AiService.AiStatus(false, false, false,
                null, null, 0, 0, 0, "AI provider is not configured on this server."));

        var outcome = generator.generate(1L, job, resource, classification);

        assertEquals("NOT_CONFIGURED", outcome.status());
        assertEquals(0, outcome.questionCount());
        assertTrue(outcome.message().contains("not configured"));
        assertTrue(outcome.message().contains("Extracted content was saved"));
        verifyNoInteractions(writer);
        verify(aiService, never()).chat(anyLong(), anyString(), anyString(), anyString());
    }

    @Test
    void reportsSkippedWhenProviderIsEnabledButUnavailable() {
        when(aiService.status(1L)).thenReturn(new AiService.AiStatus(true, true, false,
                "OpenAI-compatible", "model", 20, 20, 0, "Daily AI request limit reached."));

        var outcome = generator.generate(1L, job, resource, classification);

        assertEquals("SKIPPED", outcome.status());
        assertEquals(0, outcome.questionCount());
        assertTrue(outcome.message().contains("Daily AI request limit"));
        verifyNoInteractions(writer);
    }

    @Test
    void reportsFailedAndPreservesContentWhenProviderCallFails() {
        when(aiService.status(1L)).thenReturn(available());
        when(aiService.chat(eq(1L), eq("resource-question-generation"), anyString(), anyString()))
                .thenThrow(new ApiException(org.springframework.http.HttpStatus.BAD_GATEWAY,
                        "AI_PROVIDER_ERROR", "upstream timeout"));

        var outcome = generator.generate(1L, job, resource, classification);

        assertEquals("FAILED", outcome.status());
        assertEquals(0, outcome.questionCount());
        assertTrue(outcome.message().contains("Question generation failed"));
        assertTrue(outcome.message().contains("upstream timeout"));
        assertTrue(outcome.message().contains("Extracted content was saved"));
        verifyNoInteractions(writer);
    }

    @Test
    void reportsFailedWhenResponseIsNotUsableJson() {
        when(aiService.status(1L)).thenReturn(available());
        when(aiService.chat(eq(1L), anyString(), anyString(), anyString())).thenReturn("not json at all");

        var outcome = generator.generate(1L, job, resource, classification);

        assertEquals("FAILED", outcome.status());
        assertEquals(0, outcome.questionCount());
        assertTrue(outcome.message().contains("could not be parsed"));
        verifyNoInteractions(writer);
    }

    @Test
    void parsesAndNormalizesValidQuestionsThenSavesDrafts() {
        when(aiService.status(1L)).thenReturn(available());
        String aiResponse = """
                ```json
                [
                  {
                    "title": "How do Actuator readiness probes interact with Kubernetes?",
                    "difficulty": "Advanced",
                    "experienceLevel": "Senior",
                    "questionType": "Troubleshooting",
                    "tags": ["Spring Boot", "Kubernetes", "Actuator"],
                    "frequentlyAsked": true,
                    "javaVersion": "Java 21",
                    "springVersion": "Spring Boot 3.3",
                    "quick": "Readiness decides traffic; liveness restarts stuck pods.",
                    "detailed": "Actuator health groups let readiness include database checks while liveness only checks the JVM.",
                    "realWorld": "A database outage took every pod out of rotation because liveness included the DB check.",
                    "practicalExample": "Separate /health/liveness and /health/readiness groups in management.endpoint.health.group.",
                    "codeExample": "management.endpoint.health.group.readiness.include=readinessState,db",
                    "commonMistakes": "Using the same deep health check for liveness and readiness.",
                    "interviewerExpectations": "Explain probe failures, restart loops versus traffic removal.",
                    "followUps": [
                      {"prompt": "What happens if readiness fails?", "answer": "The pod is removed from Service endpoints but is not restarted."},
                      {"prompt": "What happens if liveness fails?", "answer": "Kubelet restarts the container after failureThreshold."}
                    ],
                    "references": [
                      {"title": "Spring Boot Health Groups", "url": "https://docs.spring.io/spring-boot/reference/actuator/endpoints.html"},
                      {"title": "Bad scheme", "url": "ftp://example.com/ignored"}
                    ]
                  }
                ]
                ```
                """;
        when(aiService.chat(eq(1L), eq("resource-question-generation"), anyString(), argThat(prompt -> prompt != null && prompt.contains("Actuator exposes"))))
                .thenReturn(aiResponse);
        when(writer.saveDrafts(eq(1L), eq(job), eq(resource), eq(classification), anyList()))
                .thenReturn(List.of(101L));

        var outcome = generator.generate(1L, job, resource, classification);

        assertEquals("GENERATED", outcome.status());
        assertEquals(1, outcome.questionCount());
        assertTrue(outcome.message().contains("Generated 1 draft question"));
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<GeneratedQuestion>> captor = ArgumentCaptor.forClass(List.class);
        verify(writer).saveDrafts(eq(1L), eq(job), eq(resource), eq(classification), captor.capture());
        List<GeneratedQuestion> saved = captor.getValue();
        assertEquals(1, saved.size());
        GeneratedQuestion q = saved.get(0);
        assertEquals("How do Actuator readiness probes interact with Kubernetes?", q.title());
        assertEquals("HARD", q.difficulty());
        assertEquals("SENIOR", q.experienceLevel());
        assertEquals("TROUBLESHOOTING", q.questionType());
        assertEquals(List.of("spring boot", "kubernetes", "actuator"), q.tags());
        assertTrue(q.frequentlyAsked());
        assertEquals("Java 21", q.javaVersion());
        assertEquals("Spring Boot 3.3", q.springVersion());
        assertEquals(2, q.followUps().size());
        assertEquals(1, q.references().size());
        assertEquals("https://docs.spring.io/spring-boot/reference/actuator/endpoints.html", q.references().get(0).url());
    }

    @Test
    void appliesSafeDefaultsForOptionalFieldsButRejectsMissingAnswers() {
        when(aiService.status(1L)).thenReturn(available());
        when(aiService.chat(eq(1L), anyString(), anyString(), anyString())).thenReturn("""
                [
                  {"title": "Missing answers", "detailed": "x", "realWorld": "y"},
                  {"title": "Minimal valid question about readiness probes", "quick": "Short", "detailed": "Deep", "realWorld": "Real"}
                ]
                """);
        when(writer.saveDrafts(eq(1L), eq(job), eq(resource), eq(classification), anyList()))
                .thenReturn(List.of(102L));

        var outcome = generator.generate(1L, job, resource, classification);

        assertEquals("GENERATED", outcome.status());
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<GeneratedQuestion>> captor = ArgumentCaptor.forClass(List.class);
        verify(writer).saveDrafts(eq(1L), eq(job), eq(resource), eq(classification), captor.capture());
        GeneratedQuestion q = captor.getValue().get(0);
        assertEquals("Minimal valid question about readiness probes", q.title());
        assertEquals("MEDIUM", q.difficulty());
        assertEquals("MID", q.experienceLevel());
        assertEquals("CONCEPTUAL", q.questionType());
        assertEquals(List.of("ingested-resource"), q.tags());
        assertFalse(q.practicalExample().isBlank());
        assertFalse(q.commonMistakes().isBlank());
        assertFalse(q.interviewerExpectations().isBlank());
        assertEquals(1, q.followUps().size());
        assertTrue(q.references().isEmpty());
    }

    private AiService.AiStatus available() {
        return new AiService.AiStatus(true, true, true, "OpenAI-compatible", "mock-model",
                20, 0, 20, "AI provider is ready.");
    }
}
