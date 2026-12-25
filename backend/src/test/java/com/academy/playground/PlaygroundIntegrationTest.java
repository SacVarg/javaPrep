package com.academy.playground;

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

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class PlaygroundIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;

    private String registerUser() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        MvcResult result = mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", "playground-" + suffix + "@test.local",
                                "password", "Password123", "displayName", "Playground User " + suffix))))
                .andExpect(status().isCreated()).andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).get("token").asText();
    }

    private JsonNode read(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString());
    }

    @Test
    void listsSeededJavaExercisesWithSamplesSolutionsAndHints() throws Exception {
        mockMvc.perform(get("/api/playground/exercises")).andExpect(status().isUnauthorized());

        String token = registerUser();
        JsonNode exercises = read(mockMvc.perform(get("/api/playground/exercises")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk()).andReturn());
        assertTrue(exercises.isArray());
        assertTrue(exercises.size() >= 4, "expected seeded Java playground exercises");
        JsonNode first = null;
        for (JsonNode e : exercises) {
            assertEquals("JAVA", e.get("language").asText());
            assertTrue(e.get("sampleCount").asInt() >= 1);
            if ("java-sum-two-numbers".equals(e.get("slug").asText())) first = e;
        }
        assertNotNull(first, "seeded sum exercise must exist");

        JsonNode detail = read(mockMvc.perform(get("/api/playground/exercises/java-sum-two-numbers")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk()).andReturn());
        assertEquals("JAVA", detail.get("language").asText());
        assertFalse(detail.get("starterCode").asText().isBlank());
        assertFalse(detail.get("solutionCode").asText().isBlank());
        assertTrue(detail.get("hints").isArray() && detail.get("hints").size() > 0);
        JsonNode sample = detail.get("samples").get(0);
        assertEquals("2 3\n", sample.get("input").asText());
        assertEquals("5", sample.get("expectedOutput").asText());
        assertTrue(detail.get("description").asText().contains("Main"));

        mockMvc.perform(get("/api/playground/exercises/does-not-exist")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isNotFound());
    }

    @Test
    void runReturnsUnavailableByDefaultWithoutExecutingCode() throws Exception {
        String token = registerUser();
        JsonNode detail = read(mockMvc.perform(get("/api/playground/exercises/java-sum-two-numbers")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk()).andReturn());
        long sampleId = detail.get("samples").get(0).get("id").asLong();

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("language", "JAVA");
        body.put("code", detail.get("solutionCode").asText());
        body.put("stdin", detail.get("samples").get(0).get("input").asText());
        body.put("exerciseSlug", "java-sum-two-numbers");
        body.put("sampleId", sampleId);

        JsonNode result = read(mockMvc.perform(post("/api/playground/run")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)))
                .andExpect(status().isOk()).andReturn());
        assertEquals("UNAVAILABLE", result.get("status").asText());
        assertFalse(result.get("executed").asBoolean());
        assertEquals("JAVA", result.get("language").asText());
        assertEquals("", result.get("stdout").asText());
        assertEquals("", result.get("stderr").asText());
        assertEquals("", result.get("compilerOutput").asText());
        assertEquals("5", result.get("expectedOutput").asText());
        assertTrue(result.path("outputMatches").isMissingNode() || result.path("outputMatches").isNull());
        assertTrue(result.get("comparisonMessage").asText().contains("Not compared"));
        String message = result.get("message").asText();
        assertTrue(message.contains("isolated sandbox runner"));
        assertTrue(message.contains("PLAYGROUND_RUNNER_ENABLED=true"));
        assertTrue(message.contains("sandbox/README.md"));
    }

    @Test
    void codingPracticeRunReturnsUnavailableByDefaultWithoutExecuting() throws Exception {
        String token = registerUser();
        JsonNode result = read(mockMvc.perform(post("/api/coding/problems/two-sum/run")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"public class Solution {}\"}"))
                .andExpect(status().isOk()).andReturn());
        assertEquals("UNAVAILABLE", result.get("status").asText());
        assertFalse(result.get("executed").asBoolean());
        assertEquals(0, result.get("passedCount").asInt());
        assertTrue(result.get("totalCount").asInt() >= 1);
        assertTrue(result.get("cases").isArray() && result.get("cases").isEmpty());
        assertTrue(result.get("message").asText().contains("PLAYGROUND_RUNNER_ENABLED=false"));

        mockMvc.perform(post("/api/coding/problems/two-sum/run")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"public class Solution {}\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void runValidatesLanguageSampleSizeAndPayloadLimits() throws Exception {
        String token = registerUser();
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("language", "PYTHON");
        body.put("code", "print(1)");
        body.put("stdin", "");

        JsonNode unsupported = read(mockMvc.perform(post("/api/playground/run")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)))
                .andExpect(status().isBadRequest()).andReturn());
        assertEquals("UNSUPPORTED_LANGUAGE", unsupported.get("code").asText());

        body.put("language", "JAVA");
        body.put("sampleId", 999_999L);
        JsonNode invalidSample = read(mockMvc.perform(post("/api/playground/run")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)))
                .andExpect(status().isBadRequest()).andReturn());
        assertEquals("INVALID_SAMPLE", invalidSample.get("code").asText());

        body.remove("sampleId");
        body.put("code", "x".repeat(20_001));
        JsonNode tooLong = read(mockMvc.perform(post("/api/playground/run")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)))
                .andExpect(status().isBadRequest()).andReturn());
        assertEquals("CODE_TOO_LONG", tooLong.get("code").asText());

        body.put("code", "class Main {}");
        body.put("stdin", "y".repeat(20_001));
        JsonNode stdinTooLong = read(mockMvc.perform(post("/api/playground/run")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)))
                .andExpect(status().isBadRequest()).andReturn());
        assertEquals("STDIN_TOO_LONG", stdinTooLong.get("code").asText());
    }
}
