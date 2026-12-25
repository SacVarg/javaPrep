package com.academy.question;

import com.academy.common.enums.AnswerFormat;
import com.academy.common.enums.Difficulty;
import com.academy.common.enums.ExperienceLevel;
import com.academy.common.enums.QuestionType;
import com.academy.configuration.AppProperties;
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
    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private AppProperties appProperties;
    @Autowired private QuestionCleanupJobWorker jobWorker;
    @Autowired private QuestionCleanupJobProcessor jobProcessor;
    @Autowired private QuestionCleanupJobRepository jobRepository;
    @Autowired private QuestionCleanupJobOperationRepository operationRepository;
    @Autowired private QuestionCleanupService cleanupService;

    private final List<Long> seededQuestionIds = new ArrayList<>();

    @BeforeEach
    void resetCleanupState() {
        seededQuestionIds.clear();
        cleanJobs();
    }

    @AfterEach
    void cleanSeededData() {
        // Undo any cleanup applied by a failing/interrupted test so the shared test
        // question bank keeps its pre-test categories and active questions.
        for (Long runId : jdbcTemplate.queryForList(
                "SELECT id FROM question_cleanup_runs WHERE status = 'APPLIED' ORDER BY id", Long.class)) {
            cleanupService.reverse(1L, runId);
        }
        appProperties.getCleanup().setSchedulerEnabled(true);
        appProperties.getCleanup().setMaxBatchesPerTick(200);
        cleanJobs();
        for (Long id : seededQuestionIds) {
            jdbcTemplate.update("DELETE FROM question_answers WHERE question_id = ?", id);
            jdbcTemplate.update("DELETE FROM questions WHERE id = ?", id);
        }
        seededQuestionIds.clear();
    }

    private void cleanJobs() {
        jdbcTemplate.execute("DELETE FROM question_cleanup_jobs");
        jdbcTemplate.execute("DELETE FROM question_cleanup_runs");
    }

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

    private JsonNode startJob(String admin, boolean refresh) throws Exception {
        String body = refresh ? "{\"refresh\":true}" : "{}";
        return read(mockMvc.perform(post("/api/admin/question-bank/cleanup/jobs")
                        .header("Authorization", "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isAccepted()).andReturn());
    }

    private JsonNode getJob(String admin, long id) throws Exception {
        return read(mockMvc.perform(get("/api/admin/question-bank/cleanup/jobs/" + id)
                        .header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk()).andReturn());
    }

    private JsonNode waitForStatus(String admin, long jobId, String... expected) throws Exception {
        Set<String> targets = Set.of(expected);
        long deadline = System.currentTimeMillis() + 120_000;
        JsonNode last = null;
        while (System.currentTimeMillis() < deadline) {
            last = getJob(admin, jobId);
            String status = last.get("status").asText();
            if (targets.contains(status)) return last;
            if (("FAILED".equals(status) || "INTERRUPTED".equals(status)) && !targets.contains(status)) {
                fail("Cleanup job #" + jobId + " ended in " + status + ": " + last.path("lastError").asText());
            }
            Thread.sleep(25);
        }
        fail("Timed out waiting for cleanup job #" + jobId + " to reach " + targets + "; last state: " + last);
        return last;
    }

    private JsonNode driveWorkerUntil(String admin, long jobId, String... expected) throws Exception {
        Set<String> targets = Set.of(expected);
        long deadline = System.currentTimeMillis() + 120_000;
        JsonNode last = null;
        while (System.currentTimeMillis() < deadline) {
            jobWorker.runCycle();
            last = getJob(admin, jobId);
            String status = last.get("status").asText();
            if (targets.contains(status)) return last;
            if (Set.of("FAILED", "INTERRUPTED", "SUPERSEDED").contains(status)) {
                fail("Cleanup job #" + jobId + " ended in " + status + ": " + last.path("lastError").asText());
            }
            Thread.sleep(10);
        }
        fail("Timed out driving cleanup job #" + jobId + " to " + targets + "; last state: " + last);
        return last;
    }

    private JsonNode analyzeReady(String admin, boolean refresh) throws Exception {
        JsonNode started = startJob(admin, refresh);
        long jobId = started.get("id").asLong();
        JsonNode ready = waitForStatus(admin, jobId, "READY_TO_APPLY");
        assertNotNull(ready.get("preview"), "ready job must persist its analysis plan");
        return ready;
    }

    private JsonNode applyJob(String admin, long jobId, String fingerprint) throws Exception {
        String body = objectMapper.writeValueAsString(Map.of("fingerprint", fingerprint));
        return read(mockMvc.perform(post("/api/admin/question-bank/cleanup/jobs/" + jobId + "/apply")
                        .header("Authorization", "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isAccepted()).andReturn());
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
        seededQuestionIds.add(q.getId());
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
    void cleanupAnalysisIsAdminOnlyBackgroundDeterministicAndReadOnly() throws Exception {
        String admin = loginAdmin();
        String user = registerUser();

        mockMvc.perform(post("/api/admin/question-bank/cleanup/jobs")
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/admin/question-bank/cleanup/jobs")
                        .header("Authorization", "Bearer " + user)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/admin/question-bank/cleanup/jobs")
                        .header("Authorization", "Bearer " + user))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/admin/question-bank/cleanup/jobs/1/apply")
                        .header("Authorization", "Bearer " + user)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"fingerprint\":\"x\"}"))
                .andExpect(status().isForbidden());

        long totalBefore = questionRepository.count();
        long archivedBefore = questionRepository.findAll().stream().filter(Question::isArchived).count();

        JsonNode started = startJob(admin, false);
        long jobId = started.get("id").asLong();
        assertTrue(jobId > 0);
        assertEquals("QUEUED", started.get("status").asText());
        assertEquals(jobId, startJob(admin, false).get("id").asLong(),
                "starting while an analysis is active must return the same job, not run concurrently");

        JsonNode ready = waitForStatus(admin, jobId, "READY_TO_APPLY");
        assertEquals(100, ready.get("progressPercent").asInt());
        assertEquals(ready.get("totalQuestions").asInt(), ready.get("processedQuestions").asInt());
        JsonNode first = ready.get("preview");

        JsonNode second = read(mockMvc.perform(get("/api/admin/question-bank/cleanup/preview")
                        .header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk()).andReturn());
        assertEquals(first.get("fingerprint").asText(), second.get("fingerprint").asText());
        assertTrue(first.get("totalAnalyzed").asInt() > 0);
        assertTrue(first.has("exactDuplicateGroups"));
        assertTrue(first.has("similarDuplicateGroups"));
        assertTrue(first.has("recommendedCategoryChanges"));
        assertTrue(first.has("needsReviewItems"));
        assertFalse(first.get("fingerprint").asText().isBlank());
        assertEquals(totalBefore, questionRepository.count(), "analysis must not create or delete questions");
        assertEquals(archivedBefore, questionRepository.findAll().stream().filter(Question::isArchived).count(),
                "analysis must not archive anything");

        JsonNode refreshed = analyzeReady(admin, true);
        assertEquals(first.get("fingerprint").asText(), refreshed.get("preview").get("fingerprint").asText(),
                "identical bank state must produce the same deterministic fingerprint");
    }

    @Test
    void cleanupApplyRestoreAndReverseLifecycle() throws Exception {
        String admin = loginAdmin();
        String user = registerUser();
        String marker = "zz" + UUID.randomUUID().toString().replace("-", "").substring(0, 10);

        Subject coreJava = subjectRepository.findBySlug("core-java").orElseThrow();
        Subject kafka = subjectRepository.findBySlug("kafka-messaging").orElseThrow();
        Topic collections = topicRepository.findBySubjectIdAndSlug(coreJava.getId(), "collections").orElseThrow();
        Topic consumers = topicRepository.findBySubjectIdAndSlug(kafka.getId(), "consumers-groups").orElseThrow();

        SeededQuestion e1 = seedQuestion("exact-1-" + marker,
                "Exact duplicate cleanup question " + marker + "?",
                coreJava, collections, "Quick exact answer", "Detailed exact answer for " + marker,
                "Real world exact answer", "PUBLISHED", "System.out.println(\"exact\");");
        SeededQuestion e2 = seedQuestion("exact-2-" + marker,
                "Q7. Exact duplicate cleanup question " + marker,
                coreJava, collections, "Quick exact answer", "Shorter duplicate answer for " + marker,
                "Real world exact answer", "PUBLISHED", null);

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

        SeededQuestion misclassified = seedQuestion("kafka-misclassified-" + marker,
                "How do Kafka consumer groups commit offsets and handle rebalance " + marker + "?",
                coreJava, collections,
                "Consumers in a consumer group share partitions while offset commit tracks progress and consumer lag.",
                "The Kafka group coordinator triggers a rebalance when members join or leave and assigns partitions "
                        + "across consumers in the group; committed offsets resume consumption after a rebalance.",
                "Monitor Kafka consumer lag and rebalance frequency in production clusters.",
                "PUBLISHED", null);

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

        // 1. Background read-only analysis.
        JsonNode readyJob = analyzeReady(admin, false);
        JsonNode preview = readyJob.get("preview");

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

        // 2. Confirm apply runs as a persistent job until completed.
        long jobId = readyJob.get("id").asLong();
        JsonNode accepted = applyJob(admin, jobId, fingerprint);
        assertEquals("APPLYING", accepted.get("status").asText());
        JsonNode appliedJob = waitForStatus(admin, jobId, "COMPLETED");
        long runId = appliedJob.get("runId").asLong();
        assertTrue(runId > 0);
        int archivedCount = appliedJob.get("run").get("archivedCount").asInt();
        int categoryChangeCount = appliedJob.get("run").get("categoryChangeCount").asInt();
        assertTrue(archivedCount >= 2);
        assertTrue(categoryChangeCount >= 1);
        assertTrue(appliedJob.get("resultMessage").asText().contains("Archived"));
        assertEquals("APPLIED", appliedJob.get("run").get("status").asText());
        assertEquals(100, appliedJob.get("progressPercent").asInt());

        // Re-confirming the same completed job is an idempotent no-op.
        JsonNode applyAgain = applyJob(admin, jobId, fingerprint);
        assertEquals("COMPLETED", applyAgain.get("status").asText());
        assertEquals(runId, applyAgain.get("runId").asLong());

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

        Question moved = questionRepository.findById(misclassified.id()).orElseThrow();
        assertEquals(kafka.getId(), moved.getSubjectId());
        assertEquals(consumers.getId(), moved.getTopicId());
        Question ambiguous = questionRepository.findById(needsReview.id()).orElseThrow();
        assertEquals(coreJava.getId(), ambiguous.getSubjectId(), "Needs Review question must be untouched");
        assertEquals(collections.getId(), ambiguous.getTopicId());

        Map<Long, String> answersAfter = new LinkedHashMap<>();
        for (SeededQuestion sq : List.of(e1, e2, s1, s2, misclassified, needsReview)) {
            for (QuestionAnswer a : answerRepository.findByQuestionId(sq.id())) {
                answersAfter.put(a.getId(), a.getContent());
            }
        }
        assertEquals(originalAnswers, answersAfter, "cleanup must preserve answers, code, references and metadata");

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

        // 3. Fresh analysis after apply is clean; applying it is an idempotent no-op.
        JsonNode refreshedJob = analyzeReady(admin, false);
        JsonNode refreshed = refreshedJob.get("preview");
        assertNotEquals(fingerprint, refreshed.get("fingerprint").asText(), "clean plan has a new fingerprint");
        assertTrue(refreshed.get("alreadyClean").asBoolean(), "deterministic cleanup should leave no remaining plan: " + refreshed);
        assertEquals(0, refreshed.get("duplicatesToArchive").asInt());
        assertEquals(0, refreshed.get("recommendedCategoryChangesCount").asInt());

        JsonNode noopJob = applyJob(admin, refreshedJob.get("id").asLong(), refreshed.get("fingerprint").asText());
        JsonNode noop = waitForStatus(admin, refreshedJob.get("id").asLong(), "COMPLETED");
        assertTrue(noop.path("runId").isMissingNode() || noop.path("runId").isNull());
        assertTrue(noop.get("resultMessage").asText().toLowerCase().contains("already clean"));
        long runCountAfterNoop = array(read(mockMvc.perform(get("/api/admin/question-bank/cleanup/runs")
                .header("Authorization", "Bearer " + admin)).andReturn())).size();
        assertTrue(runCountAfterNoop >= 1);
        assertEquals("COMPLETED", noopJob.get("status").asText());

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

        // 5. Reversing the whole run restores still-archived items and reverts category changes.
        JsonNode reversed = read(mockMvc.perform(post("/api/admin/question-bank/cleanup/runs/" + runId + "/reverse")
                        .header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk()).andReturn());
        assertFalse(reversed.get("alreadyReversed").asBoolean());
        assertTrue(reversed.get("restoredQuestions").asInt() >= 1);
        assertEquals(categoryChangeCount, reversed.get("revertedCategoryChanges").asInt());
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
        JsonNode afterReverseJob = analyzeReady(admin, false);
        assertFalse(afterReverseJob.get("preview").get("alreadyClean").asBoolean());
    }

    @Test
    void applyRequiresFingerprintAndRejectsStalePlan() throws Exception {
        String admin = loginAdmin();
        JsonNode readyJob = analyzeReady(admin, false);
        long jobId = readyJob.get("id").asLong();
        String fingerprint = readyJob.get("preview").get("fingerprint").asText();
        assertFalse(fingerprint.isBlank());

        JsonNode missing = read(mockMvc.perform(post("/api/admin/question-bank/cleanup/jobs/" + jobId + "/apply")
                        .header("Authorization", "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest()).andReturn());
        assertEquals("CLEANUP_FINGERPRINT_REQUIRED", missing.get("code").asText());

        JsonNode blank = read(mockMvc.perform(post("/api/admin/question-bank/cleanup/jobs/" + jobId + "/apply")
                        .header("Authorization", "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"fingerprint\":\"   \"}"))
                .andExpect(status().isBadRequest()).andReturn());
        assertEquals("CLEANUP_FINGERPRINT_REQUIRED", blank.get("code").asText());

        JsonNode stale = read(mockMvc.perform(post("/api/admin/question-bank/cleanup/jobs/" + jobId + "/apply")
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

    @Test
    void analysisBatchesCheckpointInterruptAndResumeWithoutDuplicateExecution() throws Exception {
        String admin = loginAdmin();
        appProperties.getCleanup().setSchedulerEnabled(false);
        appProperties.getCleanup().setMaxBatchesPerTick(2);

        JsonNode started = startJob(admin, false);
        long jobId = started.get("id").asLong();
        assertEquals(jobId, startJob(admin, false).get("id").asLong(),
                "starting twice while active must return the same persistent job");

        Instant now = Instant.now();
        assertEquals(1, jobRepository.claim(jobId, "test-owner-a", now.plusSeconds(60), now));
        assertEquals(0, jobRepository.claim(jobId, "test-owner-b", now.plusSeconds(60), now),
                "a second worker must not be able to claim a leased active job");
        assertEquals(0, jobRepository.release(jobId, "test-owner-b", now));
        assertEquals(1, jobRepository.release(jobId, "test-owner-a", now));

        jobWorker.runCycle();
        JsonNode firstCheckpoint = getJob(admin, jobId);
        assertEquals("ANALYZING", firstCheckpoint.get("status").asText());
        assertEquals("SNAPSHOT", firstCheckpoint.get("phase").asText());
        assertEquals(20, firstCheckpoint.get("processedQuestions").asInt());
        assertEquals(20, count("SELECT count(*) FROM question_cleanup_job_items WHERE job_id = ?", jobId));

        // Simulate the Render process dying between batches: its DB lease expires.
        jdbcTemplate.update("UPDATE question_cleanup_jobs SET lease_owner = 'dead-worker', "
                + "lease_until = now() - interval '5 seconds' WHERE id = ?", jobId);
        assertTrue(jobRepository.recoverStaleJobs("Cleanup job was interrupted by a server restart or outage.", Instant.now()) >= 1);
        QuestionCleanupJob interrupted = jobRepository.findById(jobId).orElseThrow();
        assertEquals("INTERRUPTED", interrupted.getStatus());
        assertTrue(interrupted.isAutoResume());
        assertFalse(interrupted.getLastError().isBlank());
        JsonNode interruptedView = getJob(admin, jobId);
        assertEquals("INTERRUPTED", interruptedView.get("status").asText());
        assertEquals("SNAPSHOT", interruptedView.get("phase").asText());

        appProperties.getCleanup().setMaxBatchesPerTick(200);
        JsonNode ready = driveWorkerUntil(admin, jobId, "READY_TO_APPLY");
        assertNotNull(ready.get("preview"));
        assertEquals(ready.get("totalQuestions").asInt(), ready.get("processedQuestions").asInt());
        assertEquals(100, ready.get("progressPercent").asInt());

        long itemCount = count("SELECT count(*) FROM question_cleanup_job_items WHERE job_id = ?", jobId);
        long distinctQuestions = count("SELECT count(DISTINCT question_id) FROM question_cleanup_job_items WHERE job_id = ?", jobId);
        long distinctPositions = count("SELECT count(DISTINCT position) FROM question_cleanup_job_items WHERE job_id = ?", jobId);
        assertEquals(ready.get("totalQuestions").asInt(), itemCount);
        assertEquals(itemCount, distinctQuestions, "resume must not snapshot a question twice");
        assertEquals(itemCount, distinctPositions, "resume must not reuse or skip a batch position");

        JsonNode latest = read(mockMvc.perform(get("/api/admin/question-bank/cleanup/jobs/latest")
                        .header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk()).andReturn());
        assertEquals(jobId, latest.get("id").asLong());
        assertEquals("READY_TO_APPLY", latest.get("status").asText());
        assertNotNull(latest.get("preview"));
    }

    @Test
    void analysisFailureStoresSanitizedErrorAndResumesFromCheckpoint() throws Exception {
        String admin = loginAdmin();
        appProperties.getCleanup().setSchedulerEnabled(false);
        appProperties.getCleanup().setMaxBatchesPerTick(2);

        long jobId = startJob(admin, false).get("id").asLong();
        jobWorker.runCycle();
        assertEquals(20, count("SELECT count(*) FROM question_cleanup_job_items WHERE job_id = ?", jobId));

        jobProcessor.recordFailure(jobId, "test-owner",
                "Operation failed for JDBC connection password=super-secret-value token=abc123 "
                        + "Authorization: Bearer bearer-secret \"token\":\"json-secret\" "
                        + "url=jdbc:postgresql://admin:dbpass@db.internal/academy");
        JsonNode failed = getJob(admin, jobId);
        assertEquals("FAILED", failed.get("status").asText());
        assertEquals(1, failed.get("errorCount").asInt());
        String lastError = failed.get("lastError").asText();
        assertFalse(lastError.contains("super-secret-value"));
        assertFalse(lastError.contains("abc123"));
        assertFalse(lastError.contains("bearer-secret"));
        assertFalse(lastError.contains("json-secret"));
        assertFalse(lastError.contains("dbpass"));
        assertFalse(lastError.contains("jdbc:postgresql://"));
        assertTrue(lastError.contains("password=***"));

        JsonNode resumed = read(mockMvc.perform(post("/api/admin/question-bank/cleanup/jobs/" + jobId + "/resume")
                        .header("Authorization", "Bearer " + admin))
                .andExpect(status().isAccepted()).andReturn());
        assertEquals("QUEUED", resumed.get("status").asText());
        JsonNode ready = driveWorkerUntil(admin, jobId, "READY_TO_APPLY");
        assertNotNull(ready.get("preview"));
        assertFalse(ready.get("preview").get("alreadyClean").asBoolean());
        assertEquals(ready.get("totalQuestions").asInt(),
                count("SELECT count(*) FROM question_cleanup_job_items WHERE job_id = ?", jobId));
        assertEquals(ready.get("totalQuestions").asInt(),
                count("SELECT count(DISTINCT position) FROM question_cleanup_job_items WHERE job_id = ?", jobId));
    }

    @Test
    void partialApplyFailureResumesIdempotentlyWithoutDuplicateArchivesOrCategories() throws Exception {
        String admin = loginAdmin();
        String marker = "zz" + UUID.randomUUID().toString().replace("-", "").substring(0, 10);
        Subject coreJava = subjectRepository.findBySlug("core-java").orElseThrow();
        Topic collections = topicRepository.findBySubjectIdAndSlug(coreJava.getId(), "collections").orElseThrow();
        SeededQuestion retained = seedQuestion("retry-1-" + marker,
                "Retry duplicate cleanup question " + marker + "?",
                coreJava, collections, "Quick retry answer", "Detailed retry answer for " + marker,
                "Real world retry answer", "PUBLISHED", "System.out.println(\"retry\");");
        SeededQuestion duplicate = seedQuestion("retry-2-" + marker,
                "Q3. Retry duplicate cleanup question " + marker,
                coreJava, collections, "Quick retry answer", "Shorter retry answer for " + marker,
                "Real world retry answer", "PUBLISHED", null);

        appProperties.getCleanup().setSchedulerEnabled(false);
        appProperties.getCleanup().setMaxBatchesPerTick(20);
        long jobId = startJob(admin, false).get("id").asLong();
        JsonNode ready = driveWorkerUntil(admin, jobId, "READY_TO_APPLY");
        JsonNode preview = ready.get("preview");
        JsonNode group = array(preview.get("exactDuplicateGroups")).stream()
                .filter(g -> g.get("retained").get("id").asLong() == retained.id())
                .findFirst().orElseThrow(() -> new AssertionError("expected exact duplicate group: " + preview));
        assertTrue(array(group.get("duplicates")).stream().anyMatch(d -> d.get("id").asLong() == duplicate.id()));
        assertTrue(preview.get("recommendedCategoryChangesCount").asInt() > 0);

        JsonNode acceptedApply = applyJob(admin, jobId, preview.get("fingerprint").asText());
        assertEquals("APPLYING", acceptedApply.get("status").asText());
        assertTrue(acceptedApply.get("applyTotal").asInt() >= 2);
        long runId = acceptedApply.get("runId").asLong();

        // Process only a couple of apply batches, then simulate a crash mid-apply.
        appProperties.getCleanup().setMaxBatchesPerTick(2);
        jobWorker.runCycle();
        jobWorker.runCycle();
        JsonNode partial = getJob(admin, jobId);
        assertEquals("APPLYING", partial.get("status").asText());
        assertTrue(partial.get("applyProcessed").asInt() > 0);
        assertTrue(partial.get("applyProcessed").asInt() < partial.get("applyTotal").asInt());
        assertTrue(questionRepository.findById(duplicate.id()).orElseThrow().isArchived());
        assertEquals(1, count("SELECT count(*) FROM audit_logs WHERE action = 'QUESTION_ARCHIVED' AND entity_id = ?", duplicate.id()));

        jdbcTemplate.update("UPDATE question_cleanup_jobs SET lease_owner = 'dead-worker', "
                + "lease_until = now() - interval '5 seconds' WHERE id = ?", jobId);
        assertTrue(jobRepository.recoverStaleJobs("Cleanup job was interrupted while applying changes.", Instant.now()) >= 1);
        JsonNode interrupted = getJob(admin, jobId);
        assertEquals("INTERRUPTED", interrupted.get("status").asText());
        assertFalse(interrupted.get("lastError").asText().isBlank());

        JsonNode resumed = read(mockMvc.perform(post("/api/admin/question-bank/cleanup/jobs/" + jobId + "/resume")
                        .header("Authorization", "Bearer " + admin))
                .andExpect(status().isAccepted()).andReturn());
        assertEquals("APPLYING", resumed.get("status").asText());

        // A batch failure records a sanitized state but preserves checkpoints for resume.
        jobProcessor.recordFailure(jobId, "test-owner",
                "Database timeout password=apply-secret token=apply-token jdbc:postgresql://u:p@host/db");
        JsonNode failed = getJob(admin, jobId);
        assertEquals("FAILED", failed.get("status").asText());
        String lastError = failed.get("lastError").asText();
        assertFalse(lastError.contains("apply-secret"));
        assertFalse(lastError.contains("apply-token"));
        assertFalse(lastError.contains("jdbc:postgresql://"));
        assertEquals("FAILED", failed.get("run").get("status").asText());

        JsonNode resumedAgain = read(mockMvc.perform(post("/api/admin/question-bank/cleanup/jobs/" + jobId + "/resume")
                        .header("Authorization", "Bearer " + admin))
                .andExpect(status().isAccepted()).andReturn());
        assertEquals("APPLYING", resumedAgain.get("status").asText());
        appProperties.getCleanup().setMaxBatchesPerTick(200);
        JsonNode completed = driveWorkerUntil(admin, jobId, "COMPLETED");
        assertEquals("APPLIED", completed.get("run").get("status").asText());
        assertEquals(100, completed.get("progressPercent").asInt());
        assertEquals(runId, completed.get("runId").asLong());
        assertTrue(completed.get("resultMessage").asText().contains("Archived"));

        long pendingOps = count("SELECT count(*) FROM question_cleanup_job_operations WHERE job_id = ? AND status = 'PENDING'", jobId);
        long doneOps = count("SELECT count(*) FROM question_cleanup_job_operations WHERE job_id = ? AND status = 'DONE'", jobId);
        assertEquals(0, pendingOps);
        assertEquals(completed.get("applyTotal").asInt(), doneOps);
        assertEquals(1, count("SELECT count(*) FROM audit_logs WHERE action = 'QUESTION_ARCHIVED' AND entity_id = ?", duplicate.id()),
                "resuming partial apply must not archive the duplicate twice");
        assertEquals(completed.get("archivedAppliedCount").asInt(),
                count("SELECT count(*) FROM audit_logs WHERE action = 'QUESTION_ARCHIVED' AND details LIKE ?",
                        "%runId=" + runId + "%"));
        assertEquals(completed.get("categoryChangesAppliedCount").asInt(),
                count("SELECT count(*) FROM audit_logs WHERE action = 'QUESTION_CLEANUP_CATEGORY_UPDATED' AND details LIKE ?",
                        "%runId=" + runId + "%"));
        assertEquals(0, count("SELECT count(*) FROM (SELECT entity_id FROM audit_logs "
                + "WHERE action = 'QUESTION_CLEANUP_CATEGORY_UPDATED' AND details LIKE ? "
                + "GROUP BY entity_id HAVING count(*) > 1) duplicates", "%runId=" + runId + "%"),
                "resuming partial apply must not update a category twice");

        // Re-confirming a completed apply is idempotent.
        JsonNode reapply = applyJob(admin, jobId, preview.get("fingerprint").asText());
        assertEquals("COMPLETED", reapply.get("status").asText());
        assertEquals(runId, reapply.get("runId").asLong());
        assertEquals(1, count("SELECT count(*) FROM audit_logs WHERE action = 'QUESTION_ARCHIVED' AND entity_id = ?", duplicate.id()));

        JsonNode reversed = read(mockMvc.perform(post("/api/admin/question-bank/cleanup/runs/" + runId + "/reverse")
                        .header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk()).andReturn());
        assertEquals("REVERSED", reversed.get("run").get("status").asText());
        assertFalse(questionRepository.findById(duplicate.id()).orElseThrow().isArchived());
    }

    private long count(String sql, Object... args) {
        Long value = jdbcTemplate.queryForObject(sql, Long.class, args);
        return value == null ? 0 : value;
    }
}
