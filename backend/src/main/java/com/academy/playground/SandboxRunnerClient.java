package com.academy.playground;

import com.academy.configuration.AppProperties;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Proxy to a separately deployed, hardened code-execution sandbox.
 * The main Spring Boot process never compiles or runs submitted code.
 * By default the runner is disabled; production URLs must use HTTPS.
 */
@Slf4j
@Component
public class SandboxRunnerClient {

    private static final int MAX_OUTPUT_CHARS = 64_000;

    public record RunnerResult(
            boolean executed, String status, String stdout, String stderr, String compilerOutput,
            Integer exitCode, long durationMs, boolean timedOut, String message
    ) {
        public static RunnerResult unavailable(String message) {
            return new RunnerResult(false, "UNAVAILABLE", "", "", "", null, 0, false, message);
        }

        public static RunnerResult error(String message) {
            return new RunnerResult(false, "ERROR", "", "", "", null, 0, false, message);
        }
    }

    private final AppProperties properties;
    private final ObjectMapper objectMapper;

    public SandboxRunnerClient(AppProperties properties, ObjectMapper objectMapper) {
        this.properties = properties;
        this.objectMapper = objectMapper;
    }

    public RunnerResult run(String language, String code, String stdin) {
        return run(language, code, stdin, "Main.java", "Main");
    }

    public RunnerResult run(String language, String code, String stdin, String fileName, String mainClass) {
        AppProperties.Playground cfg = properties.getPlayground();
        if (!cfg.isRunnerEnabled()) {
            return RunnerResult.unavailable("The isolated sandbox runner is not enabled on this deployment "
                    + "(PLAYGROUND_RUNNER_ENABLED=false). No code was executed.");
        }
        String baseUrl = cfg.getRunnerUrl() == null ? "" : cfg.getRunnerUrl().trim();
        String token = cfg.getRunnerToken() == null ? "" : cfg.getRunnerToken().trim();
        if (baseUrl.isBlank() || token.length() < 16) {
            return RunnerResult.unavailable("The isolated sandbox runner is not fully configured. "
                    + "Set PLAYGROUND_RUNNER_URL and a strong PLAYGROUND_RUNNER_TOKEN (16+ characters). "
                    + "No code was executed.");
        }
        URI base;
        try {
            base = URI.create(baseUrl);
        } catch (Exception ex) {
            return RunnerResult.unavailable("The configured sandbox runner URL is invalid. No code was executed.");
        }
        if (!"https".equalsIgnoreCase(base.getScheme()) && !"http".equalsIgnoreCase(base.getScheme())) {
            return RunnerResult.unavailable("The sandbox runner URL must use HTTPS. No code was executed.");
        }
        String host = base.getHost() == null ? "" : base.getHost().toLowerCase(java.util.Locale.ROOT);
        boolean loopback = host.equals("localhost") || host.equals("127.0.0.1") || host.equals("::1");
        if (!"https".equalsIgnoreCase(base.getScheme()) && !loopback) {
            return RunnerResult.unavailable("The sandbox runner URL must use HTTPS for non-local hosts. "
                    + "No code was executed.");
        }
        if (base.getUserInfo() != null) {
            return RunnerResult.unavailable("The sandbox runner URL must not contain embedded credentials. No code was executed.");
        }
        String endpoint = baseUrl.endsWith("/") ? baseUrl + "run" : baseUrl + "/run";
        try {
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("language", language);
            payload.put("code", code);
            payload.put("stdin", stdin);
            payload.put("fileName", fileName == null || fileName.isBlank() ? "Main.java" : fileName);
            payload.put("mainClass", mainClass == null || mainClass.isBlank() ? "Main" : mainClass);
            payload.put("timeoutSeconds", Math.max(1, Math.min(30, cfg.getRunTimeoutSeconds())));
            Map<String, Object> limits = new LinkedHashMap<>();
            limits.put("memoryMb", 256);
            limits.put("cpuSeconds", Math.max(1, Math.min(30, cfg.getRunTimeoutSeconds())));
            limits.put("outputBytes", 65_536);
            payload.put("limits", limits);

            HttpClient client = HttpClient.newBuilder()
                    .connectTimeout(Duration.ofSeconds(Math.max(1, cfg.getConnectTimeoutSeconds())))
                    .followRedirects(HttpClient.Redirect.NEVER)
                    .build();
            // The runner may spend up to its compile budget (10s) plus the requested
            // execution timeout before replying. Always leave margin so the backend
            // does not abandon a valid request while the runner still holds the sandbox.
            int requestTimeoutSeconds = Math.max(cfg.getRequestTimeoutSeconds(),
                    Math.max(1, Math.min(30, cfg.getRunTimeoutSeconds())) + 15);
            HttpRequest request = HttpRequest.newBuilder(URI.create(endpoint))
                    .timeout(Duration.ofSeconds(Math.max(2, requestTimeoutSeconds)))
                    .header("Content-Type", "application/json")
                    .header("Authorization", "Bearer " + token)
                    .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(payload)))
                    .build();
            HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() == 401 || response.statusCode() == 403) {
                log.warn("Sandbox runner rejected authentication (HTTP {})", response.statusCode());
                return RunnerResult.error("The sandbox runner rejected the configured service credentials.");
            }
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                log.warn("Sandbox runner returned HTTP {}", response.statusCode());
                return RunnerResult.error("The sandbox runner could not execute the request (HTTP "
                        + response.statusCode() + ").");
            }
            Map<String, Object> body = objectMapper.readValue(response.body(),
                    new TypeReference<Map<String, Object>>() {});
            String status = stringValue(body.get("status"), "COMPLETED").toUpperCase(java.util.Locale.ROOT);
            String stdout = truncate(stringValue(body.get("stdout"), ""));
            String stderr = truncate(stringValue(body.get("stderr"), ""));
            String compilerOutput = truncate(stringValue(body.get("compilerOutput"), ""));
            Integer exitCode = intValue(body.get("exitCode"));
            long durationMs = longValue(body.get("durationMs"), 0L);
            boolean timedOut = Boolean.TRUE.equals(body.get("timedOut")) || "TIMEOUT".equals(status);
            String message = stringValue(body.get("message"),
                    timedOut ? "Execution timed out in the isolated sandbox." : "Executed in the isolated sandbox.");
            return new RunnerResult(true, status, stdout, stderr, compilerOutput, exitCode,
                    Math.max(0, durationMs), timedOut, message);
        } catch (HttpTimeoutException ex) {
            return RunnerResult.error("The sandbox runner did not respond in time; the request was cancelled.");
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return RunnerResult.error("The sandbox runner request was interrupted.");
        } catch (com.fasterxml.jackson.core.JsonProcessingException ex) {
            log.warn("Sandbox runner returned invalid JSON: {}", ex.getClass().getSimpleName());
            return RunnerResult.error("The sandbox runner response could not be processed. No code was executed in the app server.");
        } catch (java.io.IOException ex) {
            log.warn("Sandbox runner unavailable: {}", ex.getClass().getSimpleName());
            return RunnerResult.unavailable("The isolated sandbox runner is unreachable right now. No code was executed.");
        } catch (Exception ex) {
            log.warn("Sandbox runner proxy failure: {}", ex.getClass().getSimpleName());
            return RunnerResult.error("The sandbox runner response could not be processed. No code was executed in the app server.");
        }
    }

    private static String stringValue(Object value, String fallback) {
        return value == null ? fallback : String.valueOf(value);
    }

    private static Integer intValue(Object value) {
        if (value instanceof Number n) return n.intValue();
        if (value == null) return null;
        try {
            return Integer.parseInt(String.valueOf(value));
        } catch (Exception ex) {
            return null;
        }
    }

    private static long longValue(Object value, long fallback) {
        if (value instanceof Number n) return n.longValue();
        if (value == null) return fallback;
        try {
            return Long.parseLong(String.valueOf(value));
        } catch (Exception ex) {
            return fallback;
        }
    }

    private static String truncate(String value) {
        if (value == null) return "";
        return value.length() <= MAX_OUTPUT_CHARS ? value
                : value.substring(0, MAX_OUTPUT_CHARS) + "\n…[output truncated]";
    }
}
