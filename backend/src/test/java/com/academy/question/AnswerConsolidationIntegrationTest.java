package com.academy.question;

import com.academy.common.enums.AnswerFormat;
import com.academy.common.enums.Difficulty;
import com.academy.common.enums.ExperienceLevel;
import com.academy.common.enums.QuestionType;
import com.academy.seed.ContentSeeder;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;
import java.util.stream.StreamSupport;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AnswerConsolidationIntegrationTest {

    private static final String SHARED_ANSWER = "Use an immutable value object for money and validate inputs at the API boundary so rounding and invalid values cannot leak into the domain layer.";

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private QuestionRepository questionRepository;
    @Autowired private QuestionAnswerRepository answerRepository;
    @Autowired private SubjectRepository subjectRepository;
    @Autowired private TopicRepository topicRepository;
    @Autowired private AnswerConsolidationService consolidationService;
    @Autowired private ContentSeeder contentSeeder;
    @Autowired private JdbcTemplate jdbcTemplate;

    private final List<Long> testQuestionIds = new ArrayList<>();
    private final List<Long> testRunIds = new ArrayList<>();
    private final Map<Long, Map<AnswerFormat, String>> seededOriginals = new LinkedHashMap<>();

    @BeforeEach
    void reset() {
        testQuestionIds.clear();
        testRunIds.clear();
        seededOriginals.clear();
    }

    @AfterEach
    void cleanup() {
        for (Long runId : new ArrayList<>(testRunIds)) {
            Integer count = jdbcTemplate.queryForObject(
                    "SELECT count(*) FROM answer_consolidation_runs WHERE id = ?", Integer.class, runId);
            if (count != null && count > 0) {
                try {
                    consolidationService.rollback(1L, runId);
                } catch (RuntimeException ignored) {
                    // Best-effort cleanup; explicit assertion failures remain visible in the test result.
                }
                jdbcTemplate.update("UPDATE questions SET answers_consolidated_at = NULL, answers_consolidated_run_id = NULL WHERE answers_consolidated_run_id = ?", runId);
                jdbcTemplate.update("DELETE FROM answer_consolidation_items WHERE run_id = ?", runId);
                jdbcTemplate.update("DELETE FROM answer_consolidation_runs WHERE id = ?", runId);
            }
        }
        for (Map.Entry<Long, Map<AnswerFormat, String>> entry : seededOriginals.entrySet()) {
            Question q = questionRepository.findById(entry.getKey()).orElse(null);
            if (q == null) continue;
            for (Map.Entry<AnswerFormat, String> answer : entry.getValue().entrySet()) {
                upsertAnswer(q.getId(), answer.getKey(), answer.getValue());
            }
            q.setAnswersConsolidatedAt(null);
            q.setAnswersConsolidatedRunId(null);
            questionRepository.save(q);
        }
        for (Long id : testQuestionIds) {
            jdbcTemplate.update("DELETE FROM question_answers WHERE question_id = ?", id);
            jdbcTemplate.update("DELETE FROM questions WHERE id = ?", id);
        }
    }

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
                                "email", "answers-" + suffix + "@test.local",
                                "password", "Password123", "displayName", "Answers User " + suffix))))
                .andExpect(status().isCreated()).andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).get("token").asText();
    }

    private JsonNode read(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString());
    }

    private static List<JsonNode> items(JsonNode preview) {
        JsonNode items = preview.get("items");
        if (items == null || !items.isArray()) return List.of();
        return StreamSupport.stream(items.spliterator(), false).toList();
    }

    private Question seedQuestion(String slug, String title, String quick, String detailed, String realWorld) {
        Subject subject = subjectRepository.findBySlug("core-java").orElseThrow();
        Topic topic = topicRepository.findBySubjectIdOrderBySortOrderAsc(subject.getId()).get(0);
        Question q = new Question();
        q.setSubjectId(subject.getId());
        q.setTopicId(topic.getId());
        q.setSlug(slug);
        q.setTitle(title);
        q.setDifficulty(Difficulty.MEDIUM);
        q.setExperienceLevel(ExperienceLevel.MID);
        q.setQuestionType(QuestionType.CONCEPTUAL);
        q.setPublicationStatus("PUBLISHED");
        q.setFrequentlyAsked(false);
        q.setSortOrder(950_000 + Math.abs(slug.hashCode() % 10_000));
        q.setTags("consolidation," + slug.substring(0, Math.min(12, slug.length())));
        q.setPracticalExample("Practical example for " + slug);
        q.setCommonMistakes("Mistakes for " + slug);
        q.setInterviewerExpectations("Expectations for " + slug);
        q.setCreatedAt(Instant.now());
        q.setUpdatedAt(Instant.now());
        q = questionRepository.saveAndFlush(q);
        upsertAnswer(q.getId(), AnswerFormat.QUICK, quick);
        upsertAnswer(q.getId(), AnswerFormat.DETAILED, detailed);
        upsertAnswer(q.getId(), AnswerFormat.REAL_WORLD, realWorld);
        answerRepository.flush();
        testQuestionIds.add(q.getId());
        return q;
    }

    private void upsertAnswer(Long questionId, AnswerFormat format, String content) {
        QuestionAnswer answer = answerRepository.findByQuestionIdAndAnswerFormat(questionId, format)
                .orElseGet(QuestionAnswer::new);
        answer.setQuestionId(questionId);
        answer.setAnswerFormat(format);
        answer.setContent(content == null ? "" : content);
        answerRepository.save(answer);
    }

    private Map<AnswerFormat, String> answersOf(Long questionId) {
        return answerRepository.findByQuestionId(questionId).stream()
                .collect(Collectors.toMap(QuestionAnswer::getAnswerFormat, QuestionAnswer::getContent, (a, b) -> a));
    }

    @Test
    void previewIsReadOnlyAdminOnlyAndApplyRollbackPreservesOriginals() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        Question exact = seedQuestion("consolidation-exact-" + suffix, "Consolidation exact " + suffix,
                SHARED_ANSWER, SHARED_ANSWER, SHARED_ANSWER);
        Question distinct = seedQuestion("consolidation-distinct-" + suffix, "Consolidation distinct " + suffix,
                "Cache immutable reference data in memory and refresh it on a short explicit schedule.",
                "A local cache with a maximum size and refresh-after policy avoids a remote call on every request. Track hit rate, evictions and load latency so stale values can be detected before an incident.",
                "During a catalog launch we cached category lookups, saw hit rate fall after a deploy, and added an alert that caught the next cache-key bug in staging.");

        String admin = loginAdmin();
        String user = registerUser();

        mockMvc.perform(get("/api/admin/question-bank/answer-consolidation/preview"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/admin/question-bank/answer-consolidation/preview")
                        .header("Authorization", "Bearer " + user))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/admin/question-bank/answer-consolidation/apply")
                        .header("Authorization", "Bearer " + user)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"fingerprint\":\"x\"}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/admin/question-bank/answer-consolidation/runs")
                        .header("Authorization", "Bearer " + user))
                .andExpect(status().isForbidden());

        JsonNode preview = read(mockMvc.perform(get("/api/admin/question-bank/answer-consolidation/preview")
                        .header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk()).andReturn());
        JsonNode exactItem = items(preview).stream()
                .filter(item -> item.get("questionId").asLong() == exact.getId())
                .findFirst().orElseThrow();
        assertTrue(items(preview).stream().noneMatch(item -> item.get("questionId").asLong() == distinct.getId()));
        assertEquals(SHARED_ANSWER, exactItem.path("before").path("quick").asText());
        assertEquals(SHARED_ANSWER, exactItem.path("before").path("detailed").asText());
        assertEquals(SHARED_ANSWER, exactItem.path("before").path("realWorld").asText());
        assertEquals(SHARED_ANSWER, exactItem.path("after").path("quick").asText());
        assertEquals("", exactItem.path("after").path("detailed").asText());
        assertEquals("", exactItem.path("after").path("realWorld").asText());
        assertEquals(2, exactItem.path("removedBlocks").asInt());
        assertFalse(preview.path("fingerprint").asText().isBlank());

        // Preview must not change stored records.
        assertEquals(SHARED_ANSWER, answersOf(exact.getId()).get(AnswerFormat.DETAILED));
        assertEquals(SHARED_ANSWER, answersOf(exact.getId()).get(AnswerFormat.REAL_WORLD));
        assertNull(questionRepository.findById(exact.getId()).orElseThrow().getAnswersConsolidatedAt());

        JsonNode previewAgain = read(mockMvc.perform(get("/api/admin/question-bank/answer-consolidation/preview")
                        .header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk()).andReturn());
        assertEquals(preview.path("fingerprint").asText(), previewAgain.path("fingerprint").asText(),
                "preview fingerprint must be deterministic while nothing changes");

        mockMvc.perform(post("/api/admin/question-bank/answer-consolidation/apply")
                        .header("Authorization", "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/admin/question-bank/answer-consolidation/apply")
                        .header("Authorization", "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"fingerprint\":\"stale-fingerprint\"}"))
                .andExpect(status().isConflict());

        JsonNode applied = read(mockMvc.perform(post("/api/admin/question-bank/answer-consolidation/apply")
                        .header("Authorization", "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("fingerprint", preview.path("fingerprint").asText()))))
                .andExpect(status().isOk()).andReturn());
        long runId = applied.path("runId").asLong();
        testRunIds.add(runId);
        assertTrue(runId > 0);
        assertTrue(applied.path("questionsChanged").asInt() >= 1);

        Map<AnswerFormat, String> consolidated = answersOf(exact.getId());
        assertEquals(SHARED_ANSWER, consolidated.get(AnswerFormat.QUICK));
        assertEquals("", consolidated.get(AnswerFormat.DETAILED));
        assertEquals("", consolidated.get(AnswerFormat.REAL_WORLD));
        Question consolidatedQuestion = questionRepository.findById(exact.getId()).orElseThrow();
        assertNotNull(consolidatedQuestion.getAnswersConsolidatedAt());
        assertEquals(runId, consolidatedQuestion.getAnswersConsolidatedRunId());
        assertEquals("Cache immutable reference data in memory and refresh it on a short explicit schedule.",
                answersOf(distinct.getId()).get(AnswerFormat.QUICK));
        assertTrue(answersOf(distinct.getId()).get(AnswerFormat.DETAILED).startsWith("A local cache"));
        assertTrue(answersOf(distinct.getId()).get(AnswerFormat.REAL_WORLD).startsWith("During a catalog launch"));

        JsonNode refreshed = applied.path("refreshedPreview");
        assertTrue(items(refreshed).stream().noneMatch(item -> item.get("questionId").asLong() == exact.getId()));

        JsonNode runs = read(mockMvc.perform(get("/api/admin/question-bank/answer-consolidation/runs")
                        .header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk()).andReturn());
        JsonNode run = StreamSupport.stream(runs.spliterator(), false)
                .filter(item -> item.get("id").asLong() == runId)
                .findFirst().orElseThrow();
        assertEquals("APPLIED", run.path("status").asText());
        JsonNode runItem = StreamSupport.stream(run.path("items").spliterator(), false)
                .filter(item -> item.get("questionId").asLong() == exact.getId())
                .findFirst().orElseThrow();
        assertEquals(SHARED_ANSWER, runItem.path("original").path("quick").asText());
        assertEquals(SHARED_ANSWER, runItem.path("original").path("detailed").asText());
        assertEquals(SHARED_ANSWER, runItem.path("original").path("realWorld").asText());
        assertEquals("", runItem.path("consolidated").path("detailed").asText());

        // Applying the same old fingerprint again must be rejected once the preview changed.
        mockMvc.perform(post("/api/admin/question-bank/answer-consolidation/apply")
                        .header("Authorization", "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("fingerprint", preview.path("fingerprint").asText()))))
                .andExpect(status().isConflict());

        // Admins can still edit a consolidated question without re-supplying duplicate sections.
        Subject subject = subjectRepository.findBySlug("core-java").orElseThrow();
        Topic topic = topicRepository.findById(distinct.getTopicId()).orElseThrow();
        Map<String, Object> update = new LinkedHashMap<>();
        update.put("title", exact.getTitle());
        update.put("subjectId", subject.getId());
        update.put("topicId", topic.getId());
        update.put("difficulty", "MEDIUM");
        update.put("experienceLevel", "MID");
        update.put("questionType", "CONCEPTUAL");
        update.put("tags", List.of("consolidation"));
        update.put("quick", SHARED_ANSWER + " Keep explicit boundaries between persistence and domain types.");
        update.put("detailed", "");
        update.put("realWorld", "");
        update.put("publicationStatus", "PUBLISHED");
        update.put("acknowledgeSimilar", true);
        JsonNode updated = read(mockMvc.perform(put("/api/admin/questions/" + exact.getId())
                        .header("Authorization", "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(update)))
                .andExpect(status().isOk()).andReturn());
        assertEquals("", updated.path("answers").path("detailed").asText());
        assertFalse(updated.path("answersConsolidatedAt").isNull());

        JsonNode rollback = read(mockMvc.perform(post("/api/admin/question-bank/answer-consolidation/runs/" + runId + "/rollback")
                        .header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk()).andReturn());
        assertFalse(rollback.path("alreadyRolledBack").asBoolean());
        assertEquals("ROLLED_BACK", rollback.path("run").path("status").asText());
        assertTrue(rollback.path("restoredQuestions").asInt() >= 1);

        Map<AnswerFormat, String> restored = answersOf(exact.getId());
        assertEquals(SHARED_ANSWER, restored.get(AnswerFormat.QUICK));
        assertEquals(SHARED_ANSWER, restored.get(AnswerFormat.DETAILED));
        assertEquals(SHARED_ANSWER, restored.get(AnswerFormat.REAL_WORLD));
        assertNull(questionRepository.findById(exact.getId()).orElseThrow().getAnswersConsolidatedAt());
        assertNull(questionRepository.findById(exact.getId()).orElseThrow().getAnswersConsolidatedRunId());

        JsonNode rollbackAgain = read(mockMvc.perform(post("/api/admin/question-bank/answer-consolidation/runs/" + runId + "/rollback")
                        .header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk()).andReturn());
        assertTrue(rollbackAgain.path("alreadyRolledBack").asBoolean());
        assertEquals(0, rollbackAgain.path("restoredQuestions").asInt());

        JsonNode audit = read(mockMvc.perform(get("/api/admin/question-bank/answer-consolidation/audit")
                        .header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk()).andReturn());
        Set<String> actions = StreamSupport.stream(audit.spliterator(), false)
                .map(node -> node.get("action").asText()).collect(Collectors.toSet());
        assertTrue(actions.contains("ANSWER_CONSOLIDATION_APPLIED"));
        assertTrue(actions.contains("ANSWER_CONSOLIDATION_ROLLED_BACK"));
    }

    @Test
    void contentSeederDoesNotRestoreOverwrittenSectionsAfterConsolidation() throws Exception {
        Question seeded = questionRepository.findBySlug("reflection-performance-risks").orElseThrow();
        Map<AnswerFormat, String> originals = new LinkedHashMap<>(answersOf(seeded.getId()));
        seededOriginals.put(seeded.getId(), originals);

        String duplicate = "Reflection is slower than direct calls and breaks compile-time safety, so frameworks cache metadata and prefer MethodHandles or generated code on hot paths.";
        upsertAnswer(seeded.getId(), AnswerFormat.QUICK, duplicate);
        upsertAnswer(seeded.getId(), AnswerFormat.DETAILED, duplicate);
        upsertAnswer(seeded.getId(), AnswerFormat.REAL_WORLD, duplicate);
        answerRepository.flush();

        var preview = consolidationService.preview();
        var item = preview.items().stream()
                .filter(i -> i.questionId().equals(seeded.getId()))
                .findFirst().orElseThrow();
        var applied = consolidationService.apply(1L, preview.fingerprint());
        testRunIds.add(applied.runId());
        assertEquals(duplicate, item.after().quick());
        assertEquals("", item.after().detailed());
        assertEquals("", item.after().realWorld());

        contentSeeder.run(null);

        Question afterSeed = questionRepository.findById(seeded.getId()).orElseThrow();
        assertNotNull(afterSeed.getAnswersConsolidatedAt(), "seeder must leave the consolidation marker intact");
        Map<AnswerFormat, String> afterAnswers = answersOf(seeded.getId());
        assertEquals(duplicate, afterAnswers.get(AnswerFormat.QUICK));
        assertEquals("", afterAnswers.get(AnswerFormat.DETAILED));
        assertEquals("", afterAnswers.get(AnswerFormat.REAL_WORLD));

        var rolledBack = consolidationService.rollback(1L, applied.runId());
        assertTrue(rolledBack.restoredQuestions() >= 1);
        assertEquals(duplicate, answersOf(seeded.getId()).get(AnswerFormat.QUICK));
        assertEquals(duplicate, answersOf(seeded.getId()).get(AnswerFormat.DETAILED));
        assertEquals(duplicate, answersOf(seeded.getId()).get(AnswerFormat.REAL_WORLD));
        assertNull(questionRepository.findById(seeded.getId()).orElseThrow().getAnswersConsolidatedAt());
        // The @AfterEach cleanup restores the original seeded sections for other tests.
        assertEquals(3, originals.size());
    }
}
