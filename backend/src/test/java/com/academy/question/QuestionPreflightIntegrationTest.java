package com.academy.question;

import com.academy.common.JsonUtils;
import com.academy.common.enums.Difficulty;
import com.academy.common.enums.ExperienceLevel;
import com.academy.common.enums.QuestionType;
import com.academy.resource.GeneratedQuestion;
import com.academy.resource.GeneratedQuestionWriter;
import com.academy.resource.IngestionClassifier;
import com.academy.resource.LearningResource;
import com.academy.resource.LearningResourceRepository;
import com.academy.resource.ResourceIngestionJob;
import com.academy.resource.ResourceIngestionJobRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class QuestionPreflightIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private QuestionRepository questionRepository;
    @Autowired private QuestionAnswerRepository answerRepository;
    @Autowired private SubjectRepository subjectRepository;
    @Autowired private TopicRepository topicRepository;
    @Autowired private ResourceIngestionJobRepository jobRepository;
    @Autowired private LearningResourceRepository resourceRepository;
    @Autowired private GeneratedQuestionWriter generatedQuestionWriter;

    private String loginAdmin() throws Exception {
        MvcResult result = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", "admin@test.local", "password", "AdminPass123!"))))
                .andExpect(status().isOk()).andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).get("token").asText();
    }

    private String registerUser() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        MvcResult result = mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", "preflight-" + suffix + "@test.local",
                                "password", "Password123", "displayName", "Preflight User " + suffix))))
                .andExpect(status().isCreated()).andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).get("token").asText();
    }

    private Map<String, Object> payload(String title, Long subjectId, Long topicId,
                                        String quick, String detailed, String realWorld, boolean acknowledge) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("title", title);
        body.put("subjectId", subjectId);
        body.put("topicId", topicId);
        body.put("difficulty", "MEDIUM");
        body.put("experienceLevel", "MID");
        body.put("questionType", "CONCEPTUAL");
        body.put("tags", List.of("kafka", "consumer group"));
        body.put("quick", quick);
        body.put("detailed", detailed);
        body.put("realWorld", realWorld);
        body.put("frequentlyAsked", false);
        body.put("publicationStatus", "DRAFT");
        body.put("acknowledgeSimilar", acknowledge);
        return body;
    }

    @Test
    @Transactional
    void createPreflightWarnsAndRequiresExplicitAcknowledgeForSimilarQuestions() throws Exception {
        String admin = loginAdmin();
        String user = registerUser();

        Question existing = questionRepository.findAll().stream()
                .filter(q -> !q.isArchived())
                .sorted(Comparator.comparing(Question::getId))
                .findFirst().orElseThrow();
        Subject kafka = subjectRepository.findBySlug("kafka-messaging").orElseThrow();
        Topic consumers = topicRepository.findBySubjectIdAndSlug(kafka.getId(), "consumers-groups").orElseThrow();

        Map<String, Object> duplicatePayload = payload(existing.getTitle(), existing.getSubjectId(), existing.getTopicId(),
                "A quick duplicate answer", "A detailed duplicate answer", "A real world duplicate answer", false);

        mockMvc.perform(post("/api/admin/questions/check-similarity")
                        .header("Authorization", "Bearer " + user)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(duplicatePayload)))
                .andExpect(status().isForbidden());

        JsonNode check = objectMapper.readTree(mockMvc.perform(post("/api/admin/questions/check-similarity")
                        .header("Authorization", "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(duplicatePayload)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        assertTrue(check.get("hasWarnings").asBoolean());
        assertTrue(check.get("exactMatch").asBoolean());
        assertTrue(check.get("message").asText().contains("#" + existing.getId()));
        assertTrue(check.get("matches").isArray() && check.get("matches").size() >= 1);
        assertEquals(existing.getId().longValue(), check.get("matches").get(0).get("id").asLong());
        assertNotNull(check.get("suggestedCategory"));
        String suggestionStatus = check.get("suggestedCategory").get("status").asText();
        assertTrue(Set.of("CONFIDENT", "NEEDS_REVIEW").contains(suggestionStatus));

        JsonNode rejected = objectMapper.readTree(mockMvc.perform(post("/api/admin/questions")
                        .header("Authorization", "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(duplicatePayload)))
                .andExpect(status().isConflict()).andReturn().getResponse().getContentAsString());
        assertEquals("SIMILAR_QUESTIONS_FOUND", rejected.get("code").asText());
        assertTrue(rejected.get("message").asText().contains("acknowledgeSimilar=true"));

        Long createdId = null;
        try {
            Map<String, Object> acknowledged = payload(existing.getTitle(), existing.getSubjectId(), existing.getTopicId(),
                    "A quick duplicate answer", "A detailed duplicate answer", "A real world duplicate answer", true);
            JsonNode created = objectMapper.readTree(mockMvc.perform(post("/api/admin/questions")
                            .header("Authorization", "Bearer " + admin)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(acknowledged)))
                    .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
            createdId = created.get("id").asLong();
            assertNotEquals(existing.getId().longValue(), createdId.longValue());
            assertFalse(created.get("slug").asText().equals(existing.getSlug()));
            assertTrue(created.get("similarityWarning").asText().contains("Exact duplicate"));
            assertEquals(3, answerRepository.findByQuestionId(createdId).size());

            // A genuinely distinct question saves with no warning and no acknowledgement.
            String marker = "zz" + UUID.randomUUID().toString().replace("-", "").substring(0, 8);
            Map<String, Object> distinct = payload("Unique marker question " + marker, kafka.getId(), consumers.getId(),
                    "Consumers share partitions inside a group " + marker + ".",
                    "Offsets track progress for consumers in the group " + marker + ".",
                    "Monitor consumer lag for the group " + marker + ".", false);
            JsonNode distinctCreated = objectMapper.readTree(mockMvc.perform(post("/api/admin/questions")
                            .header("Authorization", "Bearer " + admin)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(distinct)))
                    .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
            assertTrue(distinctCreated.path("similarityWarning").isMissingNode() || distinctCreated.get("similarityWarning").isNull());
            mockMvc.perform(delete("/api/admin/questions/" + distinctCreated.get("id").asLong())
                    .header("Authorization", "Bearer " + admin)).andExpect(status().isNoContent());
        } finally {
            if (createdId != null) {
                mockMvc.perform(delete("/api/admin/questions/" + createdId)
                                .header("Authorization", "Bearer " + admin))
                        .andExpect(status().isNoContent());
            }
        }
    }

    @Test
    @Transactional
    void importWriterStoresSimilarityWarningsAndStillSavesDrafts() throws Exception {
        String admin = loginAdmin();
        Long adminId = questionRepository.findAll().isEmpty() ? 1L : 1L;
        Subject coreJava = subjectRepository.findBySlug("core-java").orElseThrow();
        Topic collections = topicRepository.findBySubjectIdAndSlug(coreJava.getId(), "collections").orElseThrow();

        Question existing = questionRepository.findAll().stream()
                .filter(q -> !q.isArchived())
                .filter(q -> "PUBLISHED".equals(q.getPublicationStatus()))
                .sorted(Comparator.comparing(Question::getId))
                .findFirst().orElseThrow();

        String marker = "zz" + UUID.randomUUID().toString().replace("-", "").substring(0, 8);
        ResourceIngestionJob job = new ResourceIngestionJob();
        job.setUrl("https://example.test/articles/" + marker);
        job.setRequestedBy(1L);
        job.setStatus("COMPLETED");
        job.setSubjectId(coreJava.getId());
        job.setTopicLabel("Collections");
        job = jobRepository.saveAndFlush(job);

        LearningResource resource = new LearningResource();
        resource.setUrl("https://example.test/articles/" + marker);
        resource.setTitle("Import similarity test " + marker);
        resource.setSubjectId(coreJava.getId());
        resource.setCreatedBy(1L);
        resource = resourceRepository.saveAndFlush(resource);

        IngestionClassifier.Classification classification = new IngestionClassifier.Classification(
                coreJava.getId(), coreJava.getSlug(), coreJava.getTitle(),
                collections.getId(), collections.getSlug(), collections.getTitle(), collections.getTitle(),
                true, false);

        GeneratedQuestion duplicateDraft = new GeneratedQuestion(
                existing.getTitle(), "MEDIUM", "MID", "CONCEPTUAL", List.of("java", "collections"), false,
                null, null, "Imported quick answer", "Imported detailed answer for similar question",
                "Imported real world answer", null, null, null, null, List.of(), List.of());
        GeneratedQuestion distinctDraft = new GeneratedQuestion(
                "Unique imported question " + marker, "MEDIUM", "MID", "CONCEPTUAL", List.of("java"), false,
                null, null, "Unique quick answer " + marker,
                "A completely unrelated detailed answer about a fresh topic " + marker,
                "Unique real world example " + marker, null, null, null, null, List.of(), List.of());

        List<Long> saved = generatedQuestionWriter.saveDrafts(adminId, job, resource, classification,
                List.of(duplicateDraft, distinctDraft));
        assertEquals(2, saved.size());

        Question flagged = questionRepository.findById(saved.get(0)).orElseThrow();
        assertNotNull(flagged.getSimilarityWarning(), "imported near/exact duplicate draft must carry a warning");
        assertTrue(flagged.getSimilarityWarning().contains("Exact")
                || flagged.getSimilarityWarning().contains("similar"));
        assertTrue(flagged.getSimilarityWarning().contains("#" + existing.getId()));
        assertEquals("DRAFT", flagged.getPublicationStatus());
        assertEquals(resource.getId(), flagged.getSourceResourceId());
        assertEquals(job.getId(), flagged.getIngestionJobId());
        assertEquals(3, answerRepository.findByQuestionId(flagged.getId()).size());

        Question clean = questionRepository.findById(saved.get(1)).orElseThrow();
        assertNull(clean.getSimilarityWarning());
        assertEquals("DRAFT", clean.getPublicationStatus());
        assertNotNull(jobRepository.findById(job.getId()).orElseThrow());
        assertNotNull(admin);
    }
}
