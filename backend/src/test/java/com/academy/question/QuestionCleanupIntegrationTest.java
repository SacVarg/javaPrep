package com.academy.question;

import com.academy.common.JsonUtils;
import com.academy.common.enums.AnswerFormat;
import com.academy.common.enums.Difficulty;
import com.academy.common.enums.ExperienceLevel;
import com.academy.common.enums.QuestionType;
import com.academy.seed.ContentSeeder;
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
import java.util.stream.Collectors;
import java.util.stream.StreamSupport;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class QuestionCleanupIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private QuestionRepository questionRepository;
    @Autowired private QuestionAnswerRepository answerRepository;
    @Autowired private SubjectRepository subjectRepository;
    @Autowired private TopicRepository topicRepository;
    @Autowired private ContentSeeder contentSeeder;

    private record SeededQuestion(long id, String slug, String title) {}

    private String loginAdmin() throws Exception {
        MvcResult result = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", "admin@test.local", "password", "AdminPass123!"))))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).get("token").asText();
    }

    private String registerUser() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        MvcResult result = mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", "cleanup-" + suffix + "@test.local",
                                "password", "Password123", "displayName", "Cleanup User " + suffix))))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).get("token").asText();
    }

    private JsonNode read(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString());
    }

    private SeededQuestion seedQuestion(String slug, String title, Subject subject, Topic topic,
                                       String quick, String detailed, String realWorld,
                                       String status, String codeExample) {
        Question q = new Question();
        q.setSubjectId(subject.getId());
        q.setTopicId(topic.getId());
        q.setSlug(slug);
        q.setTitle(title);
        q.setDifficulty(Difficulty.MEDIUM);
        q.setExperienceLevel(ExperienceLevel.MID);
        q.setQuestionType(QuestionType.CONCEPTUAL);
        q.setPublicationStatus(status);
        q.setFrequentlyAsked(false);
        q.setSortOrder(900_000 + Math.abs(slug.hashCode() % 10_000));
        q.setCodeExample(codeExample);
        q.setPracticalExample("Practical example for " + slug);
        q.setTags("cleanup," + slug.substring(0, Math.min(12, slug.length())));
        q.setCreatedAt(Instant.now());
        q.setUpdatedAt(Instant.now());
        q = questionRepository.saveAndFlush(q);
        for (Map.Entry<AnswerFormat, String> entry : Map.of(
                AnswerFormat.QUICK, quick,
                AnswerFormat.DETAILED, detailed,
                AnswerFormat.REAL_WORLD, realWorld).entrySet()) {
            QuestionAnswer a = new QuestionAnswer();
            a.setQuestionId(q.getId());
            a.setAnswerFormat(entry.getKey());
            a.setContent(entry.getValue());
            answerRepository.save(a);
        }
        answerRepository.flush();
        return new SeededQuestion(q.getId(), q.getSlug(), q.getTitle());
    }

    private static List<JsonNode> array(JsonNode node) {
        if (node == null || !node.isArray()) return List.of();
        return StreamSupport.stream(node.spliterator(), false).toList();
    }

    private static Set<String> actions(JsonNode audit) {
        return array(audit).stream().map(n -> n.get("action").asText()).collect(Collectors.toSet());
    }

    @Test
    void cleanupPreviewIsAdminOnlyReadOnlyAndDeterministic() throws Exception {
        String admin = loginAdmin();
        String user = registerUser();

        mockMvc.perform(get("/api/admin/question-bank/cleanup/preview"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/admin/question-bank/cleanup/preview").header("Authorization", "Bearer " + user))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/admin/question-bank/cleanup/apply")
                        .header("Authorization", "Bearer " + user)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"fingerprint\":\"x\"}"))
                .andExpect(status().isForbidden());

        long totalBefore = questionRepository.count();
        long archivedBefore = questionRepository.findAll().stream().filter(Question::isArchived).count();

        JsonNode first = read(mockMvc.perform(get("/api/admin/question-bank/cleanup/preview")
                        .header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk()).andReturn());
        JsonNode second = read(mockMvc.perform(get("/api/admin/question-bank/cleanup/preview")
                        .header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk()).andReturn());

        assertTrue(first.get("totalAnalyzed").asInt() > 0);
        assertTrue(first.has("exactDuplicateGroups"));
        assertTrue(first.has("similarDuplicateGroups"));
        assertTrue(first.has("recommendedCategoryChanges"));
        assertTrue(first.has("needsReviewItems"));
        assertEquals(first.get("fingerprint").asText(), second.get("fingerprint").asText(),
                "identical bank state must produce the same deterministic fingerprint");
        assertFalse(first.get("fingerprint").asText().isBlank());
        assertEquals(totalBefore, questionRepository.count(), "preview must not create or delete questions");
        assertEquals(archivedBefore, questionRepository.findAll().stream().filter(Question::isArchived).count(),
                "preview must not archive anything");
    }

    @Test
    @Transactional
    void cleanupApplyRestoreAndReverseLifecycle() throws Exception {
        String admin = loginAdmin();
        String user = registerUser();
        String marker = "zz" + UUID.randomUUID().toString().replace("-", "").substring(0, 10);

        Subject coreJava = subjectRepository.findBySlug("core-java").orElseThrow();
        Subject kafka = subjectRepository.findBySlug("kafka-messaging").orElseThrow();
        Topic collections = topicRepository.findBySubjectIdAndSlug(coreJava.getId(), "collections").orElseThrow();
        Topic consumers = topicRepository.findBySubjectIdAndSlug(kafka.getId(), "consumers-groups").orElseThrow();

        // Exact duplicate pair: e1 is more complete and published, e2 must be archived.
        SeededQuestion e1 = seedQuestion("exact-1-" + marker,
                "Exact duplicate cleanup question " + marker + "?",
                coreJava, collections, "Quick exact answer", "Detailed exact answer for " + marker,
                "Real world exact answer", "PUBLISHED", "System.out.println(\"exact\");");
        SeededQuestion e2 = seedQuestion("exact-2-" + marker,
                "Q7. Exact duplicate cleanup question " + marker,
                coreJava, collections, "Quick exact answer", "Shorter duplicate answer for " + marker,
                "Real world exact answer", "PUBLISHED", null);

        // Near-duplicate pair: titles normalize to the same token set and answers are very close
        // but not byte-identical, so it is detected as a similar (not exact) duplicate.
        SeededQuestion s1 = seedQuestion("similar-1-" + marker,
                "Explain HashMap collision handling " + marker,
                coreJava, collections,
                "HashMap resolves collisions with buckets containing linked lists that become trees.",
                "When keys land in the same bucket HashMap compares hash codes and equals then walks the bucket chain. "
                        + "Long chains treeify to keep lookups fast and resize rehashes every stored entry for " + marker + ".",
                "Good key classes implement equals and hashCode consistently for collision handling.",
                "PUBLISHED", "map.put(key, value);");
        SeededQuestion s2 = seedQuestion("similar-2-" + marker,
                "Describe HashMap collision handling " + marker,
                coreJava, collections,
                "HashMap resolves collisions with buckets containing linked lists which become trees.",
                "When keys land in the same bucket HashMap compares hash codes and equals then walks the bucket chain. "
                        + "Long chains treeify to keep lookups fast while resize rehashes every stored entry for " + marker + ".",
                "Good key classes implement equals and hashCode consistently for collision handling.",
                "PUBLISHED", null);

        // Categorically wrong but confidently classifiable: stored under core-java/collections.
        SeededQuestion misclassified = seedQuestion("kafka-misclassified-" + marker,
                "How do Kafka consumer groups commit offsets and handle rebalance " + marker + "?",
                coreJava, collections,
                "Consumers in a consumer group share partitions while offset commit tracks progress and consumer lag.",
                "The Kafka group coordinator triggers a rebalance when members join or leave and assigns partitions "
                        + "across consumers in the group; committed offsets resume consumption after a rebalance.",
                "Monitor Kafka consumer lag and rebalance frequency in production clusters.",
                "PUBLISHED", null);

        // Ambiguous content: must appear under Needs Review and never be guessed/changed.
        SeededQuestion needsReview = seedQuestion("needs-review-" + marker,
                "Seasonal musing about nothing specific " + marker,
                coreJava, collections, "It depends on the team and the week.",
                "There is no single answer that applies to everyone in this musing.",
                "Choose carefully and revisit later.", "PUBLISHED", null);

        Map<Long, String> originalAnswers = new LinkedHashMap<>();
        for (SeededQuestion sq : List.of(e1, e2, s1, s2, misclassified, needsReview)) {
            for (QuestionAnswer a : answerRepository.findByQuestionId(sq.id())) {
                originalAnswers.put(a.getId(), a.getContent());
            }
        }
        assertTrue(originalAnswers.size() >= 18);

        // 1. Read-only preview
        JsonNode preview = read(mockMvc.perform(get("/api/admin/question-bank/cleanup/preview")
                        .header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk()).andReturn());

        JsonNode exactGroup = array(preview.get("exactDuplicateGroups")).stream()
                .filter(g -> g.get("retained").get("id").asLong() == e1.id())
                .findFirst().orElseThrow(() -> new AssertionError("expected exact group retaining e1: " + preview));
        assertEquals("EXACT", exactGroup.get("type").asText());
        assertTrue(array(exactGroup.get("duplicates")).stream().anyMatch(d -> d.get("id").asLong() == e2.id()));
        assertFalse(array(exactGroup.get("duplicates")).stream().anyMatch(d -> d.get("id").asLong() == e1.id()));

        JsonNode similarGroup = array(preview.get("similarDuplicateGroups")).stream()
                .filter(g -> g.get("retained").get("id").asLong() == s1.id())
                .findFirst().orElseThrow(() -> new AssertionError("expected similar group retaining s1: " + preview));
        assertEquals("SIMILAR", similarGroup.get("type").asText());
        assertTrue(array(similarGroup.get("duplicates")).stream().anyMatch(d -> d.get("id").asLong() == s2.id()));
        assertTrue(similarGroup.get("maxScore").asDouble() > 0.5);

        JsonNode categoryChange = array(preview.get("recommendedCategoryChanges")).stream()
                .filter(c -> c.get("questionId").asLong() == misclassified.id())
                .findFirst().orElseThrow(() -> new AssertionError("expected category recommendation for kafka question"));
        assertEquals(coreJava.getId().longValue(), categoryChange.get("currentSubjectId").asLong());
        assertEquals(kafka.getId().longValue(), categoryChange.get("recommendedSubjectId").asLong());
        assertEquals(consumers.getId().longValue(), categoryChange.get("recommendedTopicId").asLong());
        assertTrue(categoryChange.get("confidence").asDouble() > 0.0);
        assertFalse(categoryChange.get("evidence").isEmpty());

        assertTrue(array(preview.get("needsReviewItems")).stream()
                .anyMatch(n -> n.get("questionId").asLong() == needsReview.id()),
                "ambiguous question must be listed as Needs Review");
        assertFalse(array(preview.get("recommendedCategoryChanges")).stream()
                .anyMatch(c -> c.get("questionId").asLong() == needsReview.id()),
                "unreviewable question must not receive an automatic category change");

        long totalBefore = questionRepository.count();
        long archivedBefore = questionRepository.findAll().stream().filter(Question::isArchived).count();
        assertEquals(totalBefore, questionRepository.count());
        assertEquals(archivedBefore, questionRepository.findAll().stream().filter(Question::isArchived).count());
        assertEquals(coreJava.getId(), questionRepository.findById(misclassified.id()).orElseThrow().getSubjectId());
        assertFalse(questionRepository.findById(e2.id()).orElseThrow().isArchived());

        String fingerprint = preview.get("fingerprint").asText();
        assertFalse(fingerprint.isBlank());

        // 2. Confirm apply
        MvcResult applyResult = mockMvc.perform(post("/api/admin/question-bank/cleanup/apply")
                        .header("Authorization", "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("fingerprint", fingerprint))))
                .andExpect(status().isOk()).andReturn();
        JsonNode applied = read(applyResult);
        long runId = applied.get("runId").asLong();
        assertTrue(runId > 0);
        assertTrue(applied.get("archivedCount").asInt() >= 2);
        assertTrue(applied.get("categoryChangeCount").asInt() >= 1);
        assertTrue(applied.get("message").asText().contains("Archived"));
        assertEquals("APPLIED", applied.get("run").get("status").asText());

        // Duplicates are soft-archived (never deleted) with full content preserved.
        Question archivedE2 = questionRepository.findById(e2.id()).orElseThrow();
        assertNotNull(archivedE2.getArchivedAt());
        assertEquals(runId, archivedE2.getArchivedByRunId());
        assertTrue(archivedE2.getArchiveReason().contains("Duplicate of question #" + e1.id()));
        assertEquals(3, answerRepository.findByQuestionId(e2.id()).size(), "archived question answers must be preserved");
        assertFalse(questionRepository.findById(e1.id()).orElseThrow().isArchived());
        assertFalse(questionRepository.findById(s1.id()).orElseThrow().isArchived());
        assertTrue(questionRepository.findById(s2.id()).orElseThrow().isArchived());
        assertEquals(runId, questionRepository.findById(s2.id()).orElseThrow().getArchivedByRunId());

        // Confident category correction applied.
        Question moved = questionRepository.findById(misclassified.id()).orElseThrow();
        assertEquals(kafka.getId(), moved.getSubjectId());
        assertEquals(consumers.getId(), moved.getTopicId());
        Question ambiguous = questionRepository.findById(needsReview.id()).orElseThrow();
        assertEquals(coreJava.getId(), ambiguous.getSubjectId(), "Needs Review question must be untouched");
        assertEquals(collections.getId(), ambiguous.getTopicId());

        // Every answer row of every question still exists with identical content.
        Map<Long, String> answersAfter = new LinkedHashMap<>();
        for (SeededQuestion sq : List.of(e1, e2, s1, s2, misclassified, needsReview)) {
            for (QuestionAnswer a : answerRepository.findByQuestionId(sq.id())) {
                answersAfter.put(a.getId(), a.getContent());
            }
        }
        assertEquals(originalAnswers, answersAfter, "cleanup must preserve answers, code, references and metadata");

        // Runs, archived list and audit history.
        JsonNode runs = read(mockMvc.perform(get("/api/admin/question-bank/cleanup/runs")
                        .header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk()).andReturn());
        JsonNode run = array(runs).stream().filter(r -> r.get("id").asLong() == runId).findFirst().orElseThrow();
        assertEquals("APPLIED", run.get("status").asText());
        assertTrue(array(run.get("archivedQuestions")).stream().anyMatch(a -> a.get("questionId").asLong() == e2.id()));
        assertTrue(array(run.get("categoryChanges")).stream().anyMatch(c -> c.get("questionId").asLong() == misclassified.id()));

        JsonNode archivedList = read(mockMvc.perform(get("/api/admin/question-bank/cleanup/archived")
                        .header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk()).andReturn());
        assertTrue(array(archivedList).stream().anyMatch(a -> a.get("question").get("id").asLong() == e2.id()));
        assertTrue(array(archivedList).stream().anyMatch(a -> a.get("question").get("id").asLong() == s2.id()));

        JsonNode audit = read(mockMvc.perform(get("/api/admin/question-bank/cleanup/audit?limit=300")
                        .header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk()).andReturn());
        Set<String> auditActions = actions(audit);
        assertTrue(auditActions.contains("QUESTION_CLEANUP_APPLIED"));
        assertTrue(auditActions.contains("QUESTION_ARCHIVED"));
        assertTrue(auditActions.contains("QUESTION_CLEANUP_CATEGORY_UPDATED"));
        assertTrue(array(audit).stream().anyMatch(a -> "QUESTION_CLEANUP_APPLIED".equals(a.get("action").asText())
                && a.get("entityId").asLong() == runId));

        // Learning paths never expose archived questions.
        JsonNode learnerSearch = read(mockMvc.perform(get("/api/questions?size=100&search=" + marker)
                        .header("Authorization", "Bearer " + user))
                .andExpect(status().isOk()).andReturn());
        Set<Long> visibleIds = array(learnerSearch.get("content")).stream()
                .map(n -> n.get("id").asLong()).collect(Collectors.toSet());
        assertTrue(visibleIds.contains(e1.id()));
        assertTrue(visibleIds.contains(s1.id()));
        assertTrue(visibleIds.contains(misclassified.id()));
        assertFalse(visibleIds.contains(e2.id()), "archived duplicate must be excluded from learner search");
        assertFalse(visibleIds.contains(s2.id()), "archived similar duplicate must be excluded from learner search");
        mockMvc.perform(get("/api/questions/" + e2.slug()).header("Authorization", "Bearer " + user))
                .andExpect(status().isNotFound());

        JsonNode adminList = read(mockMvc.perform(get("/api/admin/questions?search=" + marker)
                        .header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk()).andReturn());
        Set<Long> adminIds = array(adminList).stream().map(n -> n.get("id").asLong()).collect(Collectors.toSet());
        assertFalse(adminIds.contains(e2.id()), "archived questions are listed in Archived, not the review list");
        assertTrue(adminIds.contains(e1.id()));

        // 3. Preview after apply is clean; re-applying is an idempotent no-op.
        JsonNode refreshed = applied.get("refreshedPreview");
        assertNotEquals(fingerprint, refreshed.get("fingerprint").asText(), "clean plan has a new fingerprint");
        assertTrue(refreshed.get("alreadyClean").asBoolean(), "deterministic cleanup should leave no remaining plan: " + refreshed);
        assertEquals(0, refreshed.get("duplicatesToArchive").asInt());
        assertEquals(0, refreshed.get("recommendedCategoryChangesCount").asInt());

        MvcResult noopResult = mockMvc.perform(post("/api/admin/question-bank/cleanup/apply")
                        .header("Authorization", "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("fingerprint", refreshed.get("fingerprint").asText()))))
                .andExpect(status().isOk()).andReturn();
        JsonNode noop = read(noopResult);
        assertTrue(noop.path("runId").isMissingNode() || noop.path("runId").isNull());
        assertEquals(0, noop.get("archivedCount").asInt());
        assertEquals(0, noop.get("categoryChangeCount").asInt());
        assertTrue(noop.get("message").asText().toLowerCase().contains("already clean"));
        long runCountAfterNoop = array(read(mockMvc.perform(get("/api/admin/question-bank/cleanup/runs")
                .header("Authorization", "Bearer " + admin)).andReturn())).size();
        assertTrue(runCountAfterNoop >= 1);

        // 4. Per-question restore brings one archived duplicate back untouched.
        MvcResult restoreResult = mockMvc.perform(post("/api/admin/question-bank/cleanup/archived/" + e2.id() + "/restore")
                        .header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk()).andReturn();
        assertTrue(read(restoreResult).get("restored").asBoolean());
        Question restored = questionRepository.findById(e2.id()).orElseThrow();
        assertFalse(restored.isArchived());
        assertNull(restored.getArchivedByRunId());
        assertEquals(3, answerRepository.findByQuestionId(e2.id()).size());
        mockMvc.perform(get("/api/questions/" + e2.slug()).header("Authorization", "Bearer " + user))
                .andExpect(status().isOk());

        JsonNode restoreAgain = read(mockMvc.perform(post("/api/admin/question-bank/cleanup/archived/" + e2.id() + "/restore")
                        .header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk()).andReturn());
        assertFalse(restoreAgain.get("restored").asBoolean());

        // 5. Reversing the whole run restores still-archived items and reverts category changes,
        //    skipping the item that was manually restored earlier.
        JsonNode reversed = read(mockMvc.perform(post("/api/admin/question-bank/cleanup/runs/" + runId + "/reverse")
                        .header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk()).andReturn());
        assertFalse(reversed.get("alreadyReversed").asBoolean());
        assertTrue(reversed.get("restoredQuestions").asInt() >= 1);
        assertTrue(applied.get("categoryChangeCount").asInt() >= 1);
        assertEquals(applied.get("categoryChangeCount").asInt(), reversed.get("revertedCategoryChanges").asInt());
        assertTrue(reversed.get("skipped").asInt() >= 1, "manually restored question should be skipped by reverse");
        assertEquals("REVERSED", reversed.get("run").get("status").asText());
        assertFalse(questionRepository.findById(s2.id()).orElseThrow().isArchived());
        assertFalse(questionRepository.findById(e2.id()).orElseThrow().isArchived());
        Question reverted = questionRepository.findById(misclassified.id()).orElseThrow();
        assertEquals(coreJava.getId(), reverted.getSubjectId());
        assertEquals(collections.getId(), reverted.getTopicId());

        JsonNode reverseAgain = read(mockMvc.perform(post("/api/admin/question-bank/cleanup/runs/" + runId + "/reverse")
                        .header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk()).andReturn());
        assertTrue(reverseAgain.get("alreadyReversed").asBoolean());
        assertEquals(0, reverseAgain.get("restoredQuestions").asInt());
        assertEquals(0, reverseAgain.get("revertedCategoryChanges").asInt());

        JsonNode auditAfter = read(mockMvc.perform(get("/api/admin/question-bank/cleanup/audit?limit=300")
                        .header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk()).andReturn());
        Set<String> laterActions = actions(auditAfter);
        assertTrue(laterActions.contains("QUESTION_RESTORED"));
        assertTrue(laterActions.contains("QUESTION_CLEANUP_REVERSED"));
        assertTrue(laterActions.contains("QUESTION_CLEANUP_RESTORED"));
        assertTrue(laterActions.contains("QUESTION_CLEANUP_CATEGORY_REVERTED"));

        // 6. After reverse the duplicates are active again, so cleanup is needed again.
        JsonNode afterReversePreview = read(mockMvc.perform(get("/api/admin/question-bank/cleanup/preview")
                        .header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk()).andReturn());
        assertFalse(afterReversePreview.get("alreadyClean").asBoolean());
    }

    @Test
    void applyRequiresFingerprintAndRejectsStalePlan() throws Exception {
        String admin = loginAdmin();
        JsonNode preview = read(mockMvc.perform(get("/api/admin/question-bank/cleanup/preview")
                        .header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk()).andReturn());
        assertFalse(preview.get("fingerprint").asText().isBlank());

        JsonNode missing = read(mockMvc.perform(post("/api/admin/question-bank/cleanup/apply")
                        .header("Authorization", "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest()).andReturn());
        assertEquals("CLEANUP_FINGERPRINT_REQUIRED", missing.get("code").asText());

        JsonNode blank = read(mockMvc.perform(post("/api/admin/question-bank/cleanup/apply")
                        .header("Authorization", "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"fingerprint\":\"   \"}"))
                .andExpect(status().isBadRequest()).andReturn());
        assertEquals("CLEANUP_FINGERPRINT_REQUIRED", blank.get("code").asText());

        JsonNode stale = read(mockMvc.perform(post("/api/admin/question-bank/cleanup/apply")
                        .header("Authorization", "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"fingerprint\":\"stale-plan\"}"))
                .andExpect(status().isConflict()).andReturn());
        assertEquals("CLEANUP_PLAN_CHANGED", stale.get("code").asText());
    }

    @Test
    @Transactional
    void contentSeederPreservesAdminCategoryCorrections() throws Exception {
        Subject coreJava = subjectRepository.findBySlug("core-java").orElseThrow();
        List<Topic> topics = topicRepository.findBySubjectIdOrderBySortOrderAsc(coreJava.getId());
        Topic targetTopic = topics.get(0);
        Question q = questionRepository.findAll().stream()
                .filter(item -> coreJava.getId().equals(item.getSubjectId()))
                .filter(item -> !targetTopic.getId().equals(item.getTopicId()))
                .sorted(Comparator.comparing(Question::getId))
                .findFirst().orElseThrow();
        Long originalTopic = q.getTopicId();
        long movedTo = originalTopic.equals(targetTopic.getId()) ? topics.get(1).getId() : targetTopic.getId();
        q.setTopicId(movedTo);
        q.setUpdatedAt(Instant.now());
        questionRepository.saveAndFlush(q);

        contentSeeder.run(null);

        Question after = questionRepository.findById(q.getId()).orElseThrow();
        assertEquals(movedTo, after.getTopicId(), "re-seeding must not overwrite an admin/cleanup category correction");
        assertEquals(coreJava.getId(), after.getSubjectId());
    }
}
