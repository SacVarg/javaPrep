package com.academy;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AcademyApiIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    private record TestUser(String email, String password, String token) {
    }

    private TestUser registerUser() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        String email = "user-" + suffix + "@test.local";
        String password = "Password123";
        String body = objectMapper.writeValueAsString(Map.of(
                "email", email, "password", password, "displayName", "Test User " + suffix));
        String response = mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.token").isNotEmpty())
                .andExpect(jsonPath("$.user.role").value("USER"))
                .andReturn().getResponse().getContentAsString();
        String token = objectMapper.readTree(response).get("token").asText();
        return new TestUser(email, password, token);
    }

    private String loginAdmin() throws Exception {
        String body = objectMapper.writeValueAsString(Map.of(
                "email", "admin@test.local", "password", "AdminPass123!"));
        String response = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.user.role").value("ADMIN"))
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(response).get("token").asText();
    }

    private String bearer(String token) {
        return "Bearer " + token;
    }

    private JsonNode getJson(String path, String token) throws Exception {
        String content = mockMvc.perform(get(path).header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(content);
    }

    private JsonNode firstQuestion(String token) throws Exception {
        JsonNode page = getJson("/api/questions?subject=core-java&size=3", token);
        JsonNode content = page.get("content");
        assertTrue(content.isArray() && content.size() > 0, "expected seeded core-java questions");
        return content.get(0);
    }

    @Test
    void registrationLoginAndProfileFlow() throws Exception {
        TestUser user = registerUser();

        mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", user.email(), "password", user.password()))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").isNotEmpty());

        mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", user.email(), "password", "WrongPassword1"))))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));

        mockMvc.perform(get("/api/auth/me").header("Authorization", bearer(user.token())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(user.email()));

        mockMvc.perform(get("/api/subjects"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", user.email(), "password", "Password123", "displayName", "Dup"))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("EMAIL_TAKEN"));

        mockMvc.perform(get("/api/admin/ai/config").header("Authorization", bearer(user.token())))
                .andExpect(status().isForbidden());
    }

    @Test
    void curriculumAndQuestionDetailExposeAllAnswerFormats() throws Exception {
        TestUser user = registerUser();

        JsonNode subjects = getJson("/api/subjects", user.token());
        assertTrue(subjects.isArray() && subjects.size() >= 18);
        assertEquals("core-java", subjects.get(0).get("slug").asText());

        JsonNode subject = getJson("/api/subjects/core-java", user.token());
        assertTrue(subject.get("topics").size() > 0);

        JsonNode summary = firstQuestion(user.token());
        long id = summary.get("id").asLong();

        JsonNode detail = getJson("/api/questions/" + id, user.token());
        assertEquals("core-java", detail.get("subjectSlug").asText());
        assertFalse(detail.get("answers").get("quick").asText().isBlank());
        assertFalse(detail.get("answers").get("detailed").asText().isBlank());
        assertFalse(detail.get("answers").get("realWorld").asText().isBlank());
        assertEquals("NOT_STARTED", detail.get("progress").get("status").asText());

        mockMvc.perform(get("/api/questions/does-not-exist").header("Authorization", bearer(user.token())))
                .andExpect(status().isNotFound());

        mockMvc.perform(get("/api/questions/" + id + "/adjacent").header("Authorization", bearer(user.token())))
                .andExpect(status().isOk());
    }

    @Test
    void attemptUpdatesProgressAndRevisionSchedule() throws Exception {
        TestUser user = registerUser();
        long questionId = firstQuestion(user.token()).get("id").asLong();

        String attemptBody = objectMapper.writeValueAsString(Map.of(
                "rating", 4, "confidence", 4, "answerText", "My answer", "timeSpentSeconds", 90));
        mockMvc.perform(post("/api/questions/" + questionId + "/attempt")
                        .header("Authorization", bearer(user.token()))
                        .contentType(MediaType.APPLICATION_JSON).content(attemptBody))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("MASTERED"))
                .andExpect(jsonPath("$.attemptsCount").value(1))
                .andExpect(jsonPath("$.nextReviewAt").isNotEmpty());

        mockMvc.perform(put("/api/questions/" + questionId + "/progress")
                        .header("Authorization", bearer(user.token()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"NEEDS_REVISION\",\"confidence\":2}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("NEEDS_REVISION"));

        JsonNode stats = getJson("/api/revision/stats", user.token());
        assertEquals(1, stats.get("tracked").asInt());
        assertTrue(stats.get("dueNow").asInt() >= 1);

        JsonNode due = getJson("/api/revision/due", user.token());
        assertTrue(due.isArray() && due.size() >= 1);
        assertEquals(questionId, due.get(0).get("questionId").asLong());

        mockMvc.perform(post("/api/revision/" + questionId + "/review")
                        .header("Authorization", bearer(user.token()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"rating\":5,\"confidence\":4,\"answerText\":\"Revised\",\"timeSpentSeconds\":45}"))
                .andExpect(status().isOk());

        JsonNode upcoming = getJson("/api/revision/upcoming?days=14", user.token());
        assertTrue(upcoming.isArray());

        JsonNode dashboard = getJson("/api/dashboard", user.token());
        assertTrue(dashboard.get("hasActivity").asBoolean());
        assertTrue(dashboard.get("readinessScore").asDouble() >= 0);

        JsonNode analytics = getJson("/api/analytics?days=7", user.token());
        assertEquals(7, analytics.get("days").asInt());
        assertEquals(7, analytics.get("activity").size());
    }

    @Test
    void genericProgressEndpointWorksForCodingProblem() throws Exception {
        TestUser user = registerUser();
        JsonNode codingPage = getJson("/api/coding/problems?size=1", user.token());
        long problemId = codingPage.get("content").get(0).get("id").asLong();

        mockMvc.perform(put("/api/progress").header("Authorization", bearer(user.token()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"entityType\":\"CODING_PROBLEM\",\"entityId\":" + problemId
                                + ",\"status\":\"LEARNING\",\"confidence\":3}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.entityType").value("CODING_PROBLEM"))
                .andExpect(jsonPath("$.status").value("LEARNING"));
    }

    @Test
    void bookmarksAndNotesAreScopedToUser() throws Exception {
        TestUser user = registerUser();
        TestUser other = registerUser();
        long questionId = firstQuestion(user.token()).get("id").asLong();

        String bookmarkBody = "{\"entityType\":\"QUESTION\",\"entityId\":" + questionId + "}";
        mockMvc.perform(post("/api/bookmarks").header("Authorization", bearer(user.token()))
                        .contentType(MediaType.APPLICATION_JSON).content(bookmarkBody))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.entityId").value(questionId));

        JsonNode bookmarks = getJson("/api/bookmarks", user.token());
        assertEquals(1, bookmarks.get("totalElements").asInt());
        assertTrue(bookmarks.get("content").get(0).get("title").asText().length() > 5);

        assertEquals(0, getJson("/api/bookmarks", other.token()).get("totalElements").asInt());

        mockMvc.perform(delete("/api/bookmarks/QUESTION/" + questionId)
                        .header("Authorization", bearer(user.token())))
                .andExpect(status().isNoContent());
        assertEquals(0, getJson("/api/bookmarks", user.token()).get("totalElements").asInt());

        mockMvc.perform(put("/api/notes").header("Authorization", bearer(user.token()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"entityType\":\"QUESTION\",\"entityId\":" + questionId
                                + ",\"content\":\"Remember the happens-before details\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").value("Remember the happens-before details"));

        JsonNode notes = getJson("/api/notes", user.token());
        assertEquals(1, notes.get("totalElements").asInt());
        assertEquals(0, getJson("/api/notes", other.token()).get("totalElements").asInt());

        mockMvc.perform(delete("/api/notes/QUESTION/" + questionId).header("Authorization", bearer(user.token())))
                .andExpect(status().isNoContent());
    }

    @Test
    void codingAndSqlPracticeEndpoints() throws Exception {
        TestUser user = registerUser();

        JsonNode codingPage = getJson("/api/coding/problems?size=50", user.token());
        assertTrue(codingPage.get("totalElements").asInt() >= 19);
        JsonNode problem = codingPage.get("content").get(0);
        String slug = problem.get("slug").asText();

        String detailContent = mockMvc.perform(get("/api/coding/problems/" + slug)
                        .header("Authorization", bearer(user.token())))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        JsonNode detail = objectMapper.readTree(detailContent);
        assertTrue(detail.get("javaSolution") == null || detail.get("javaSolution").isNull(),
                "solution should be hidden unless includeSolution=true");
        assertTrue(detail.get("testCases").size() > 0);

        JsonNode withSolution = getJson("/api/coding/problems/" + slug + "?includeSolution=true", user.token());
        assertFalse(withSolution.get("javaSolution").asText().isBlank());

        mockMvc.perform(post("/api/coding/problems/" + slug + "/attempts")
                        .header("Authorization", bearer(user.token()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"class Solution {}\",\"selfReportedPassed\":true,\"timeSpentSeconds\":300}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.attemptId").isNumber())
                .andExpect(jsonPath("$.progress.attemptsCount").value(1));

        JsonNode topics = getJson("/api/coding/topics", user.token());
        assertTrue(topics.isArray() && topics.size() > 0);

        JsonNode sql = getJson("/api/sql-exercises", user.token());
        assertTrue(sql.isArray() && sql.size() >= 10);
        String sqlSlug = sql.get(0).get("slug").asText();
        JsonNode sqlDetail = getJson("/api/sql-exercises/" + sqlSlug, user.token());
        assertFalse(sqlDetail.get("solutionSql").asText().isBlank());
        assertFalse(sqlDetail.get("schemaSql").asText().isBlank());
    }

    @Test
    void systemDesignScenariosAndSearchEndpoints() throws Exception {
        TestUser user = registerUser();

        JsonNode designs = getJson("/api/system-design", user.token());
        assertTrue(designs.isArray() && designs.size() >= 8);
        String designSlug = designs.get(0).get("slug").asText();
        JsonNode design = getJson("/api/system-design/" + designSlug, user.token());
        assertFalse(design.get("summary").asText().isBlank());

        JsonNode scenarios = getJson("/api/scenarios?size=5", user.token());
        assertTrue(scenarios.get("content").size() > 0);
        String scenarioSlug = scenarios.get("content").get(0).get("slug").asText();
        JsonNode scenario = getJson("/api/scenarios/" + scenarioSlug, user.token());
        assertFalse(scenario.get("problemDescription").asText().isBlank());

        JsonNode search = getJson("/api/search?q=volatile", user.token());
        assertTrue(search.get("content").size() > 0);

        JsonNode resources = getJson("/api/resources?subject=core-java", user.token());
        assertTrue(resources.isArray() && resources.size() > 0);
    }

    @Test
    void roadmapGenerationTaskUpdateAndAdapt() throws Exception {
        TestUser user = registerUser();

        String body = objectMapper.writeValueAsString(Map.of(
                "pathType", "THIRTY_DAY", "goalType", "FULL_INTERVIEW", "dailyMinutes", 45));
        String created = mockMvc.perform(post("/api/roadmaps")
                        .header("Authorization", bearer(user.token()))
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.summary.durationDays").value(30))
                .andReturn().getResponse().getContentAsString();
        JsonNode detail = objectMapper.readTree(created);
        long roadmapId = detail.get("summary").get("id").asLong();
        JsonNode tasks = detail.get("tasks");
        assertTrue(tasks.size() > 0);
        long taskId = tasks.get(0).get("id").asLong();

        mockMvc.perform(patch("/api/roadmaps/tasks/" + taskId)
                        .header("Authorization", bearer(user.token()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"COMPLETED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"));

        JsonNode list = getJson("/api/roadmaps", user.token());
        assertEquals(1, list.size());

        mockMvc.perform(post("/api/roadmaps/" + roadmapId + "/adapt")
                        .header("Authorization", bearer(user.token())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.summary.id").value(roadmapId));
    }

    @Test
    void ruleBasedMockInterviewFlowAndAiUnavailable() throws Exception {
        TestUser user = registerUser();

        String startBody = "{\"mode\":\"FULL_TECHNICAL\",\"evaluator\":\"RULE_BASED\",\"questionCount\":3}";
        String started = mockMvc.perform(post("/api/mock-interviews")
                        .header("Authorization", bearer(user.token()))
                        .contentType(MediaType.APPLICATION_JSON).content(startBody))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("IN_PROGRESS"))
                .andExpect(jsonPath("$.questionCount").value(3))
                .andReturn().getResponse().getContentAsString();
        JsonNode detail = objectMapper.readTree(started);
        long interviewId = detail.get("id").asLong();
        JsonNode current = detail.get("currentQuestion");
        assertNotNull(current);
        assertTrue(current.get("mockQuestionId").isNumber());

        String answer = "synchronized provides mutual exclusion, visibility and atomicity using a monitor lock, "
                + "so only one thread enters a block at a time. volatile guarantees visibility and ordering "
                + "for a single variable because writes are flushed and reads refresh, but it does not make "
                + "compound operations atomic. In production I used volatile for a shutdown flag and a lock "
                + "for counters; metrics showed the race was fixed, and we kept critical sections small to "
                + "avoid latency under load. The tradeoff is that locks can block threads, while volatile is "
                + "cheaper but limited to simple state flags.";

        boolean completed = false;
        for (int i = 0; i < 3; i++) {
            long mockQuestionId = current.get("mockQuestionId").asLong();
            JsonNode response = objectMapper.readTree(mockMvc.perform(
                            post("/api/mock-interviews/" + interviewId + "/questions/" + mockQuestionId + "/answer")
                                    .header("Authorization", bearer(user.token()))
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content(objectMapper.writeValueAsString(Map.of("answerText", answer))))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.answer.evaluator").value("RULE_BASED"))
                    .andExpect(jsonPath("$.answer.feedback").isNotEmpty())
                    .andReturn().getResponse().getContentAsString());
            assertTrue(response.get("answer").get("scores").get("technicalAccuracy").asDouble() >= 0);
            completed = response.get("completed").asBoolean();
            current = response.get("nextQuestion");
            if (completed) break;
        }
        assertTrue(completed, "answering all questions should complete the interview");

        JsonNode finished = getJson("/api/mock-interviews/" + interviewId, user.token());
        assertEquals("COMPLETED", finished.get("status").asText());
        assertEquals(3, finished.get("answeredCount").asInt());
        assertTrue(finished.get("totalScore").asDouble() > 0);

        JsonNode list = getJson("/api/mock-interviews", user.token());
        assertTrue(list.size() >= 1);

        mockMvc.perform(post("/api/mock-interviews").header("Authorization", bearer(user.token()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"mode\":\"CORE_JAVA\",\"evaluator\":\"AI\",\"questionCount\":3}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("AI_NOT_CONFIGURED"));

        JsonNode status = getJson("/api/ai/status", user.token());
        assertFalse(status.get("keyConfigured").asBoolean());
        assertFalse(status.get("available").asBoolean());

        mockMvc.perform(post("/api/ai/chat").header("Authorization", bearer(user.token()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"Explain volatile vs synchronized\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("AI_NOT_CONFIGURED"));
    }

    @Test
    void adminResourceIngestionGuardsAndManualCreation() throws Exception {
        TestUser user = registerUser();
        String adminToken = loginAdmin();

        mockMvc.perform(post("/api/admin/resources/ingest").header("Authorization", bearer(user.token()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"url\":\"https://example.com/article\"}"))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/admin/resources/ingest").header("Authorization", bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"url\":\"http://127.0.0.1/secret\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BLOCKED_ADDRESS"));

        mockMvc.perform(post("/api/admin/resources/ingest").header("Authorization", bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"url\":\"http://169.254.169.254/latest/meta-data/\"}"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/admin/resources/ingest").header("Authorization", bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"url\":\"https://example.com:8443/\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_URL_PORT"));

        String unique = UUID.randomUUID().toString().substring(0, 8);
        String manual = objectMapper.writeValueAsString(Map.of(
                "url", "https://example.com/test-manual-" + unique,
                "title", "Manual test resource " + unique,
                "publisher", "Test Publisher",
                "summary", "A manually curated resource for integration testing.",
                "sourceType", "EDUCATIONAL"));
        mockMvc.perform(post("/api/admin/resources").header("Authorization", bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON).content(manual))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.title").value("Manual test resource " + unique))
                .andExpect(jsonPath("$.url").value("https://example.com/test-manual-" + unique));

        JsonNode jobs = getJson("/api/admin/resources/jobs", adminToken);
        assertTrue(jobs.isArray());

        JsonNode config = getJson("/api/admin/ai/config", adminToken);
        assertEquals("openai-compatible", config.get("providerName").asText());
        assertFalse(config.get("available").asBoolean());
    }
}
