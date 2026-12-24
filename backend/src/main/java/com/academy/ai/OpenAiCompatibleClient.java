package com.academy.ai;

import com.academy.configuration.AppProperties;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

/**
 * Minimal OpenAI-compatible /chat/completions client built on java.net.http.
 * Works with any provider that implements the OpenAI chat completions contract
 * (OpenAI, Groq, OpenRouter, Together, local Ollama/vLLM gateways, ...).
 */
@Component
public class OpenAiCompatibleClient implements AiChatClient {

    private final ObjectMapper objectMapper;
    private final AppProperties properties;

    public OpenAiCompatibleClient(ObjectMapper objectMapper, AppProperties properties) {
        this.objectMapper = objectMapper;
        this.properties = properties;
    }

    @Override
    public String chat(AiProviderConfiguration config, String apiKey, String systemPrompt, String userPrompt) {
        String baseUrl = config.getBaseUrl() == null ? "" : config.getBaseUrl().trim().replaceAll("/+$", "");
        if (!baseUrl.startsWith("https://") && !baseUrl.startsWith("http://")) {
            throw new AiProviderException("AI provider base URL must start with http:// or https://");
        }
        try {
            ObjectNode body = objectMapper.createObjectNode();
            body.put("model", config.getModel());
            body.put("temperature", config.getTemperature());
            body.put("max_tokens", config.getMaxOutputTokens());
            ArrayNode messages = body.putArray("messages");
            messages.addObject().put("role", "system").put("content", systemPrompt);
            messages.addObject().put("role", "user").put("content", userPrompt);

            Duration timeout = Duration.ofSeconds(Math.max(5, properties.getAi().getTimeoutSeconds()));
            HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
            HttpRequest request = HttpRequest.newBuilder(URI.create(baseUrl + "/chat/completions"))
                    .timeout(timeout)
                    .header("Authorization", "Bearer " + apiKey)
                    .header("Content-Type", "application/json")
                    .header("Accept", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(body)))
                    .build();
            HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                throw new AiProviderException("AI provider returned HTTP " + response.statusCode());
            }
            JsonNode root = objectMapper.readTree(response.body());
            JsonNode content = root.path("choices").path(0).path("message").path("content");
            if (!content.isTextual() || content.asText().isBlank()) {
                throw new AiProviderException("AI provider returned an empty response");
            }
            return content.asText();
        } catch (AiProviderException ex) {
            throw ex;
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new AiProviderException("AI provider request was interrupted");
        } catch (Exception ex) {
            throw new AiProviderException("AI provider request failed: " + ex.getClass().getSimpleName());
        }
    }
}
