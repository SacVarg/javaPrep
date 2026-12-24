package com.academy;

import com.academy.common.enums.*;
import com.academy.question.*;
import com.academy.resource.IngestionClassifier;
import com.academy.resource.LearningResource;
import com.academy.resource.LearningResourceRepository;
import com.academy.resource.ResourceIngestionJob;
import com.academy.resource.ResourceIngestionJobRepository;
import com.academy.resource.QuestionKeys;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.List;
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

    @Autowired
    private SubjectRepository subjectRepository;

    @Autowired
    private TopicRepository topicRepository;

    @Autowired
    private QuestionRepository questionRepository;

    @Autowired
    private QuestionAnswerRepository answerRepository;

    @Autowired
    private FollowUpQuestionRepository followUpRepository;

    @Autowired
    private ResourceIngestionJobRepository jobRepository;

    @Autowired
    private LearningResourceRepository resourceRepository;

    @Autowired
    private IngestionClassifier ingestionClassifier;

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

    @Test
    void adminUserManagementAndUsernameLoginFlow() throws Exception {
        String adminToken = loginAdmin();
        String suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 8);
        String username = "priya" + suffix;

        JsonNode created = objectMapper.readTree(mockMvc.perform(post("/api/admin/users")
                        .header("Authorization", bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "username", username,
                                "password", "TempPass123",
                                "displayName", "Priya Candidate",
                                "email", username + "@test.local"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.username").value(username))
                .andExpect(jsonPath("$.role").value("USER"))
                .andExpect(jsonPath("$.active").value(true))
                .andReturn().getResponse().getContentAsString());
        long userId = created.get("id").asLong();

        mockMvc.perform(post("/api/admin/users")
                        .header("Authorization", bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "username", username.toUpperCase(),
                                "password", "TempPass123"))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("USERNAME_TAKEN"));

        mockMvc.perform(post("/api/admin/users")
                        .header("Authorization", bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"alice" + suffix + "\",\"password\":\"onlyletters\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("WEAK_PASSWORD"));

        String userToken = objectMapper.readTree(mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", username, "password", "TempPass123"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.user.username").value(username))
                .andExpect(jsonPath("$.token").isNotEmpty())
                .andReturn().getResponse().getContentAsString()).get("token").asText();

        mockMvc.perform(get("/api/admin/users").header("Authorization", bearer(userToken)))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/admin/questions").header("Authorization", bearer(userToken)))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/admin/resources/jobs").header("Authorization", bearer(userToken)))
                .andExpect(status().isForbidden());

        long questionId = firstQuestion(userToken).get("id").asLong();
        mockMvc.perform(post("/api/bookmarks").header("Authorization", bearer(userToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"entityType\":\"QUESTION\",\"entityId\":" + questionId + "}"))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/api/admin/users/" + userId + "/reset-password")
                        .header("Authorization", bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"newPassword\":\"NewPass456\"}"))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", username, "password", "TempPass123"))))
                .andExpect(status().isUnauthorized());

        JsonNode relogin = objectMapper.readTree(mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", username, "password", "NewPass456"))))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());
        String freshToken = relogin.get("token").asText();

        mockMvc.perform(patch("/api/admin/users/" + userId + "/active")
                        .header("Authorization", bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"active\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false));

        mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", username, "password", "NewPass456"))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCOUNT_DISABLED"));
        mockMvc.perform(get("/api/auth/me").header("Authorization", bearer(freshToken)))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(patch("/api/admin/users/" + userId + "/active")
                        .header("Authorization", bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"active\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(true));

        assertEquals(1, getJson("/api/bookmarks", freshToken).get("totalElements").asInt());

        JsonNode users = getJson("/api/admin/users", adminToken);
        long adminId = -1;
        for (JsonNode u : users) {
            if (u.get("email").asText("").equals("admin@test.local")) adminId = u.get("id").asLong();
        }
        assertTrue(adminId > 0);
        mockMvc.perform(patch("/api/admin/users/" + adminId + "/active")
                        .header("Authorization", bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"active\":false}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("CANNOT_DEACTIVATE_SELF"));
        mockMvc.perform(delete("/api/admin/users/" + adminId)
                        .header("Authorization", bearer(adminToken)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("CANNOT_DELETE_SELF"));

        mockMvc.perform(delete("/api/admin/users/" + userId)
                        .header("Authorization", bearer(adminToken)))
                .andExpect(status().isNoContent());
        mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", username, "password", "NewPass456"))))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void adminQuestionReviewEditPublishAndFiltersFlow() throws Exception {
        String adminToken = loginAdmin();
        TestUser user = registerUser();
        String suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 8);
        String marker = "reviewmarker" + suffix;
        String slug = "admin-review-" + suffix;
        Subject subject = subjectRepository.findBySlug("core-java").orElseThrow();
        Topic topic = topicRepository.findBySubjectIdAndSlug(subject.getId(), "collections").orElseThrow();

        Question q = new Question();
        q.setSubjectId(subject.getId());
        q.setTopicId(topic.getId());
        q.setSlug(slug);
        q.setTitle("Draft scenario " + marker);
        q.setDifficulty(Difficulty.EXPERT);
        q.setExperienceLevel(ExperienceLevel.SENIOR);
        q.setQuestionType(QuestionType.SCENARIO);
        q.setTags("draft,review");
        q.setPracticalExample("Initial practical example");
        q.setCodeExample("// initial");
        q.setCommonMistakes("Initial mistakes");
        q.setInterviewerExpectations("Initial expectations");
        q.setReferencesJson("[]");
        q.setPublicationStatus("DRAFT");
        q.setFrequentlyAsked(true);
        q.setSortOrder(9999);
        q.setCreatedAt(Instant.now());
        q.setUpdatedAt(Instant.now());
        q = questionRepository.save(q);
        long questionId = q.getId();
        for (AnswerFormat format : AnswerFormat.values()) {
            QuestionAnswer answer = new QuestionAnswer();
            answer.setQuestionId(questionId);
            answer.setAnswerFormat(format);
            answer.setContent("Draft " + format.name() + " content");
            answerRepository.save(answer);
        }
        FollowUpQuestion existingFollowUp = new FollowUpQuestion();
        existingFollowUp.setQuestionId(questionId);
        existingFollowUp.setPrompt("Old prompt");
        existingFollowUp.setAnswer("Old answer");
        existingFollowUp.setSortOrder(1);
        followUpRepository.save(existingFollowUp);

        try {
            JsonNode draftSearch = getJson("/api/questions?search=" + marker, user.token());
            assertEquals(0, draftSearch.get("totalElements").asInt());
            mockMvc.perform(get("/api/questions/" + slug).header("Authorization", bearer(user.token())))
                    .andExpect(status().isNotFound());

            JsonNode adminList = getJson("/api/admin/questions?status=DRAFT&search=" + marker, adminToken);
            assertTrue(adminList.isArray() && adminList.size() == 1);
            assertEquals(questionId, adminList.get(0).get("id").asLong());

            JsonNode detail = getJson("/api/admin/questions/" + questionId, adminToken);
            assertEquals("DRAFT", detail.get("publicationStatus").asText());
            assertEquals(1, detail.get("followUps").size());
            assertFalse(detail.get("answers").get("detailed").asText().isBlank());

            Map<String, Object> update = new java.util.LinkedHashMap<>();
            update.put("title", "Edited scenario " + marker);
            update.put("subjectId", subject.getId());
            update.put("topicId", topic.getId());
            update.put("difficulty", "HARD");
            update.put("experienceLevel", "SENIOR");
            update.put("questionType", "SCENARIO");
            update.put("javaVersion", "Java 21");
            update.put("springVersion", "Spring Boot 3.3");
            update.put("tags", List.of("java", "concurrency", marker));
            update.put("quick", "Edited quick answer for " + marker);
            update.put("detailed", "Edited detailed answer with internals and trade-offs.");
            update.put("realWorld", "Edited real-world explanation from production experience.");
            update.put("practicalExample", "Edited practical example");
            update.put("codeExample", "var executor = Executors.newVirtualThreadPerTaskExecutor();");
            update.put("commonMistakes", "Edited common mistakes");
            update.put("interviewerExpectations", "Edited expectations");
            update.put("followUps", List.of(
                    Map.of("prompt", "First follow-up?", "answer", "First follow-up answer."),
                    Map.of("prompt", "Second follow-up?", "answer", "Second follow-up answer.")));
            update.put("references", List.of(Map.of("title", "Java docs", "url", "https://docs.oracle.com/en/java/")));
            update.put("frequentlyAsked", true);
            update.put("publicationStatus", "DRAFT");

            JsonNode updated = objectMapper.readTree(mockMvc.perform(put("/api/admin/questions/" + questionId)
                            .header("Authorization", bearer(adminToken))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(update)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.title").value("Edited scenario " + marker))
                    .andExpect(jsonPath("$.followUps.length()").value(2))
                    .andExpect(jsonPath("$.publicationStatus").value("DRAFT"))
                    .andReturn().getResponse().getContentAsString());
            assertEquals("Edited quick answer for " + marker, updated.get("answers").get("quick").asText());

            mockMvc.perform(post("/api/admin/questions/" + questionId + "/publish")
                            .header("Authorization", bearer(adminToken)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.publicationStatus").value("PUBLISHED"));

            JsonNode filtered = getJson("/api/questions?size=10&search=" + marker
                    + "&frequentlyAsked=true&difficulty=HARD&scenario=true&type=SCENARIO", user.token());
            assertEquals(1, filtered.get("totalElements").asInt());
            assertEquals(questionId, filtered.get("content").get(0).get("id").asLong());
            assertTrue(filtered.get("content").get(0).get("frequentlyAsked").asBoolean());

            JsonNode publicDetail = getJson("/api/questions/" + slug, user.token());
            assertEquals("Edited scenario " + marker, publicDetail.get("title").asText());
            assertEquals(2, publicDetail.get("followUps").size());
            assertEquals("Edited detailed answer with internals and trade-offs.",
                    publicDetail.get("answers").get("detailed").asText());

            mockMvc.perform(post("/api/admin/questions/" + questionId + "/unpublish")
                            .header("Authorization", bearer(adminToken)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.publicationStatus").value("DRAFT"));
            mockMvc.perform(get("/api/questions/" + slug).header("Authorization", bearer(user.token())))
                    .andExpect(status().isNotFound());
        } finally {
            if (questionRepository.existsById(questionId)) {
                mockMvc.perform(delete("/api/admin/questions/" + questionId)
                        .header("Authorization", bearer(adminToken)));
            }
            questionRepository.findById(questionId).ifPresent(questionRepository::delete);
        }
    }

    @Test
    void adminIngestionReviewRetryPublishAndDeleteFlow() throws Exception {
        String adminToken = loginAdmin();
        TestUser user = registerUser();
        long adminId = getJson("/api/auth/me", adminToken).get("id").asLong();
        String suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 8);
        String marker = "ingestedmarker" + suffix;
        String url = "https://example.com/imported/" + suffix;
        Subject subject = subjectRepository.findBySlug("core-java").orElseThrow();
        Topic topic = topicRepository.findBySubjectIdAndSlug(subject.getId(), "collections").orElseThrow();

        ResourceIngestionJob job = new ResourceIngestionJob();
        job.setUrl(url);
        job.setStatus("REVIEW");
        job.setRequestedBy(adminId);
        job.setSubjectId(subject.getId());
        job.setTopicLabel(topic.getTitle());
        job.setTitle("Imported resource " + suffix);
        job.setSummary("Summary of imported resource " + suffix);
        job.setGenerationStatus("FAILED");
        job.setGenerationMessage("Previous extraction attempt failed.");
        job.setQuestionCount(0);
        job.setStartedAt(Instant.now());
        job.setCompletedAt(Instant.now());
        job = jobRepository.save(job);
        long jobId = job.getId();

        LearningResource resource = new LearningResource();
        resource.setUrl(url);
        resource.setTitle("Imported resource " + suffix);
        resource.setSubjectId(subject.getId());
        resource.setTopicLabel(topic.getTitle());
        resource.setSummary("Summary of imported resource " + suffix);
        resource.setExtractedContent("""
                Q: How does HashMap resize buckets in Java %s?
                A: HashMap doubles its table capacity when size exceeds capacity multiplied by the load factor and rehashes entries for %s.

                Q: Why is ConcurrentHashMap size weakly consistent in Java %s?
                A: ConcurrentHashMap computes size estimates without locking the whole map, so concurrent updates may not be reflected for %s.
                """.formatted(marker, marker, marker, marker));
        resource.setSourceType(ResourceSourceType.INGESTED);
        resource.setVerified(true);
        resource.setAttribution("Source: " + url);
        resource.setCreatedBy(adminId);
        resource.setPublicationStatus("DRAFT");
        resource.setIngestionJobId(jobId);
        resource = resourceRepository.save(resource);
        long resourceId = resource.getId();
        job.setResourceId(resourceId);
        job = jobRepository.save(job);

        JsonNode detail = getJson("/api/admin/resources/jobs/" + jobId, adminToken);
        assertEquals(jobId, detail.get("job").get("id").asLong());
        assertEquals(resourceId, detail.get("resource").get("id").asLong());
        assertTrue(detail.get("resource").get("extractedContent").asText().contains(marker));
        assertEquals(0, detail.get("questions").size());

        JsonNode duplicate = objectMapper.readTree(mockMvc.perform(post("/api/admin/resources/ingest")
                        .header("Authorization", bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("url", url))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DUPLICATE"))
                .andExpect(jsonPath("$.duplicate").value(true))
                .andExpect(jsonPath("$.questionCount").value(0))
                .andReturn().getResponse().getContentAsString());
        assertTrue(duplicate.get("message").asText().contains("already imported"));

        JsonNode retried = objectMapper.readTree(mockMvc.perform(post("/api/admin/resources/jobs/" + jobId + "/retry")
                        .header("Authorization", bearer(adminToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.generationStatus").value("EXTRACTED"))
                .andExpect(jsonPath("$.questionCount").value(2))
                .andExpect(jsonPath("$.duplicate").value(false))
                .andReturn().getResponse().getContentAsString());
        assertFalse(retried.get("message").asText().isBlank());
        assertFalse(retried.get("generationMessage").asText().isBlank());
        assertTrue(retried.get("generationMessage").asText().contains("existing question-and-answer pair"));

        LearningResource refreshed = resourceRepository.findById(resourceId).orElseThrow();
        assertEquals("DRAFT", refreshed.getPublicationStatus());
        assertTrue(refreshed.getExtractedContent().contains(marker));

        JsonNode extractedDetail = getJson("/api/admin/resources/jobs/" + jobId, adminToken);
        assertEquals("EXTRACTED", extractedDetail.get("job").get("generationStatus").asText());
        assertEquals(2, extractedDetail.get("questions").size());
        JsonNode firstDraft = extractedDetail.get("questions").get(0);
        assertEquals("DRAFT", firstDraft.get("publicationStatus").asText());
        assertEquals(resourceId, firstDraft.get("sourceResourceId").asLong());
        assertEquals(jobId, firstDraft.get("ingestionJobId").asLong());
        long firstDraftId = firstDraft.get("id").asLong();
        String firstDraftSlug = firstDraft.get("slug").asText();
        JsonNode firstDraftDetail = getJson("/api/admin/questions/" + firstDraftId, adminToken);
        assertTrue(firstDraftDetail.get("references").toString().contains(url),
                "imported question must preserve its original source URL");
        assertEquals(subject.getId().longValue(), firstDraftDetail.get("subjectId").asLong());
        assertEquals(topic.getId().longValue(), firstDraftDetail.get("topicId").asLong());
        assertTrue(firstDraftDetail.get("answers").get("detailed").asText().contains(marker));
        assertFalse(firstDraftDetail.get("answers").get("quick").asText().isBlank());
        assertFalse(firstDraftDetail.get("answers").get("realWorld").asText().isBlank());

        JsonNode updatedResource = objectMapper.readTree(mockMvc.perform(put("/api/admin/resources/" + resourceId)
                        .header("Authorization", bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "title", "Reviewed resource " + marker,
                                "summary", "Reviewed summary " + marker,
                                "extractedContent", refreshed.getExtractedContent(),
                                "topicLabel", topic.getTitle(),
                                "author", "Academy Reviewer",
                                "sourceType", "INGESTED"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Reviewed resource " + marker))
                .andReturn().getResponse().getContentAsString());
        assertEquals("DRAFT", updatedResource.get("publicationStatus").asText());

        JsonNode beforePublishQuestions = getJson("/api/questions?search=" + marker, user.token());
        assertEquals(0, beforePublishQuestions.get("totalElements").asInt());
        JsonNode beforePublishResources = getJson("/api/resources?search=" + marker, user.token());
        assertEquals(0, beforePublishResources.size());

        mockMvc.perform(post("/api/admin/resources/jobs/" + jobId + "/publish")
                        .header("Authorization", bearer(adminToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.publishedQuestions").value(2))
                .andExpect(jsonPath("$.job.status").value("PUBLISHED"))
                .andExpect(jsonPath("$.resource.publicationStatus").value("PUBLISHED"));

        JsonNode afterPublishQuestions = getJson("/api/questions?search=" + marker, user.token());
        assertEquals(2, afterPublishQuestions.get("totalElements").asInt());
        JsonNode inMatchingLearningSection = getJson("/api/questions?subject=core-java&topicId=" + topic.getId()
                + "&search=" + marker, user.token());
        assertEquals(2, inMatchingLearningSection.get("totalElements").asInt());
        JsonNode publishedQuestion = getJson("/api/questions/" + firstDraftSlug, user.token());
        assertEquals(subject.getSlug(), publishedQuestion.get("subjectSlug").asText());
        assertEquals(topic.getTitle(), publishedQuestion.get("topicTitle").asText());
        assertTrue(publishedQuestion.get("references").toString().contains(url));
        JsonNode afterPublishResources = getJson("/api/resources?search=" + marker, user.token());
        assertEquals(1, afterPublishResources.size());
        assertEquals("Reviewed resource " + marker, afterPublishResources.get(0).get("title").asText());

        JsonNode publishedDetail = getJson("/api/admin/resources/jobs/" + jobId, adminToken);
        assertEquals("PUBLISHED", publishedDetail.get("job").get("status").asText());
        assertFalse(publishedDetail.get("job").get("approvedAt").isNull());
        assertEquals(2, publishedDetail.get("questions").size());

        // Retrying an already-published import must not unpublish it or recreate draft copies.
        objectMapper.readTree(mockMvc.perform(post("/api/admin/resources/jobs/" + jobId + "/retry")
                        .header("Authorization", bearer(adminToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PUBLISHED"))
                .andExpect(jsonPath("$.generationStatus").value("EXTRACTED"))
                .andExpect(jsonPath("$.questionCount").value(2))
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("already published")))
                .andReturn().getResponse().getContentAsString());
        assertEquals("PUBLISHED", resourceRepository.findById(resourceId).orElseThrow().getPublicationStatus());
        assertEquals(2, getJson("/api/questions?search=" + marker, user.token()).get("totalElements").asInt());

        mockMvc.perform(delete("/api/admin/resources/jobs/" + jobId)
                        .header("Authorization", bearer(adminToken)))
                .andExpect(status().isNoContent());
        mockMvc.perform(get("/api/admin/resources/jobs/" + jobId).header("Authorization", bearer(adminToken)))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/questions/" + firstDraftSlug).header("Authorization", bearer(user.token())))
                .andExpect(status().isNotFound());
        assertFalse(questionRepository.existsById(firstDraftId));
        assertFalse(resourceRepository.existsById(resourceId));
        assertEquals(0, getJson("/api/resources?search=" + marker, user.token()).size());
    }

    @Test
    void ingestionRetryDeduplicatesAndReportsExtractionFailures() throws Exception {
        String adminToken = loginAdmin();
        TestUser user = registerUser();
        long adminId = getJson("/api/auth/me", adminToken).get("id").asLong();
        String suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 8);
        String marker = "dedupemarker" + suffix;
        Subject subject = subjectRepository.findBySlug("core-java").orElseThrow();
        Topic topic = topicRepository.findBySubjectIdAndSlug(subject.getId(), "collections").orElseThrow();
        Question existing = questionRepository.findAll().stream()
                .filter(q -> "PUBLISHED".equals(q.getPublicationStatus()))
                .filter(q -> q.getTitle().length() >= 12 && q.getTitle().length() <= 500)
                .findFirst().orElseThrow();

        String uniqueQuestion = "How does a custom classloader delegate for " + marker + "?";
        String url = "https://example.com/dedupe/" + suffix;
        ResourceIngestionJob job = seedReviewJobWithResource(adminId, subject, topic, url,
                "Dedupe import " + marker,
                "Q: " + existing.getTitle() + "\n"
                        + "A: Existing answer text used to test duplicate detection for " + marker + ".\n\n"
                        + "Q: " + uniqueQuestion + "\n"
                        + "A: A custom classloader delegates to its parent first unless it overrides loadClass for plugin isolation.");
        long jobId = job.getId();
        long resourceId = job.getResourceId();

        JsonNode retried = objectMapper.readTree(mockMvc.perform(post("/api/admin/resources/jobs/" + jobId + "/retry")
                        .header("Authorization", bearer(adminToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.generationStatus").value("EXTRACTED"))
                .andExpect(jsonPath("$.questionCount").value(1))
                .andReturn().getResponse().getContentAsString());
        assertTrue(retried.get("generationMessage").asText().contains("Skipped 1 duplicate"));
        JsonNode jobDetail = getJson("/api/admin/resources/jobs/" + jobId, adminToken);
        assertEquals(1, jobDetail.get("questions").size());
        assertEquals(uniqueQuestion, jobDetail.get("questions").get(0).get("title").asText());
        assertEquals(1, questionRepository.findAll().stream()
                .filter(q -> QuestionKeys.normalizeTitle(q.getTitle())
                        .equals(QuestionKeys.normalizeTitle(existing.getTitle()))).count());

        String duplicateUrl = "https://example.com/dedupe-duplicate/" + suffix;
        ResourceIngestionJob duplicateJob = seedReviewJobWithResource(adminId, subject, topic, duplicateUrl,
                "All duplicate import " + marker,
                "Q: " + existing.getTitle() + "\n"
                        + "A: Another extracted answer text that should not create a duplicate question " + marker + ".");
        JsonNode duplicateResult = objectMapper.readTree(mockMvc.perform(post("/api/admin/resources/jobs/" + duplicateJob.getId() + "/retry")
                        .header("Authorization", bearer(adminToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.generationStatus").value("DUPLICATES"))
                .andExpect(jsonPath("$.questionCount").value(0))
                .andReturn().getResponse().getContentAsString());
        assertTrue(duplicateResult.get("generationMessage").asText().contains("already exists"));
        assertEquals(0, getJson("/api/admin/resources/jobs/" + duplicateJob.getId(), adminToken)
                .get("questions").size());

        String emptyUrl = "https://example.com/no-qa/" + suffix;
        ResourceIngestionJob emptyJob = seedReviewJobWithResource(adminId, subject, topic, emptyUrl,
                "No Q&A import " + marker,
                "This is a general overview article about Java with prose only and no interview questions or answers.");
        mockMvc.perform(post("/api/admin/resources/jobs/" + emptyJob.getId() + "/retry")
                        .header("Authorization", bearer(adminToken)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("QA_EXTRACTION_FAILED"))
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("No existing question-and-answer pairs")));
        JsonNode failedJob = getJson("/api/admin/resources/jobs/" + emptyJob.getId(), adminToken);
        assertEquals("FAILED", failedJob.get("job").get("generationStatus").asText());
        assertEquals("FAILED", failedJob.get("job").get("status").asText());
        assertTrue(failedJob.get("job").get("errorMessage").asText().contains("No existing question-and-answer pairs"));
        assertEquals(0, failedJob.get("questions").size());

        // Verify the imported draft is visible only in admin review until published, then visible in learning sections.
        assertEquals(0, getJson("/api/questions?search=" + marker, user.token()).get("totalElements").asInt());
        assertNotNull(resourceRepository.findById(resourceId).orElse(null));

        for (ResourceIngestionJob j : List.of(job, duplicateJob, emptyJob)) {
            mockMvc.perform(delete("/api/admin/resources/jobs/" + j.getId())
                            .header("Authorization", bearer(adminToken)))
                    .andExpect(status().isNoContent());
        }
        assertEquals(0, getJson("/api/admin/resources/jobs", adminToken).findValues("url").stream()
                .filter(value -> value.asText().contains(suffix)).count());
    }

    private ResourceIngestionJob seedReviewJobWithResource(long adminId, Subject subject, Topic topic,
                                                          String url, String title, String extractedContent) {
        ResourceIngestionJob job = new ResourceIngestionJob();
        job.setUrl(url);
        job.setStatus("REVIEW");
        job.setRequestedBy(adminId);
        job.setSubjectId(subject.getId());
        job.setTopicLabel(topic.getTitle());
        job.setTitle(title);
        job.setSummary(title + " summary");
        job.setGenerationStatus("FAILED");
        job.setGenerationMessage("Previous extraction attempt failed.");
        job.setQuestionCount(0);
        job.setStartedAt(Instant.now());
        job.setCompletedAt(Instant.now());
        job = jobRepository.save(job);

        LearningResource resource = new LearningResource();
        resource.setUrl(url);
        resource.setTitle(title);
        resource.setSubjectId(subject.getId());
        resource.setTopicLabel(topic.getTitle());
        resource.setSummary(title + " summary");
        resource.setExtractedContent(extractedContent);
        resource.setSourceType(ResourceSourceType.INGESTED);
        resource.setVerified(true);
        resource.setAttribution("Source: " + url);
        resource.setCreatedBy(adminId);
        resource.setPublicationStatus("DRAFT");
        resource.setIngestionJobId(job.getId());
        resource = resourceRepository.save(resource);
        job.setResourceId(resource.getId());
        return jobRepository.save(job);
    }

    @Test
    void ingestionClassifierDetectsSubjectsAndTopicsWithoutAi() {
        IngestionClassifier.Classification java = ingestionClassifier.classify(
                "HashMap resize, load factor and collections performance in Java",
                "HashMap resizing and hashCode collisions in Java collections. HashMap performance and ArrayList trade-offs.",
                "https://example.com/core-java-hashmap", null, null);
        assertEquals("core-java", java.subjectSlug());
        assertNotNull(java.topicSlug());

        IngestionClassifier.Classification spring = ingestionClassifier.classify(
                "Spring Boot actuator health probes for Kubernetes readiness",
                "Spring Boot actuator health endpoint, liveness and readiness probes, graceful shutdown, auto-configuration.",
                "https://example.com/spring-boot-health", null, null);
        assertEquals("spring-boot", spring.subjectSlug());

        IngestionClassifier.Classification kafka = ingestionClassifier.classify(
                "Kafka consumer group lag and rebalancing in production",
                "Apache Kafka consumer groups, offset commits, consumer lag, rebalancing and partitions.",
                "https://example.com/kafka-lag", null, null);
        assertEquals("kafka-messaging", kafka.subjectSlug());

        IngestionClassifier.Classification systemDesign = ingestionClassifier.classify(
                "System design: URL shortener capacity estimation and sharding",
                "High-level system design for a URL shortener with sharding, caching, load balancer and availability trade-offs.",
                "https://example.com/system-design", null, null);
        assertEquals("system-design", systemDesign.subjectSlug());
    }
}
