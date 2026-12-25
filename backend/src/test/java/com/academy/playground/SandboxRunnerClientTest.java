package com.academy.playground;

import com.academy.configuration.AppProperties;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class SandboxRunnerClientTest {

    private final ObjectMapper mapper = new ObjectMapper();
    private HttpServer server;

    @AfterEach
    void tearDown() {
        if (server != null) server.stop(0);
    }

    private AppProperties properties(boolean enabled, String url, String token) {
        AppProperties props = new AppProperties();
        props.getPlayground().setRunnerEnabled(enabled);
        props.getPlayground().setRunnerUrl(url);
        props.getPlayground().setRunnerToken(token);
        props.getPlayground().setConnectTimeoutSeconds(1);
        props.getPlayground().setRequestTimeoutSeconds(2);
        props.getPlayground().setRunTimeoutSeconds(3);
        return props;
    }

    private SandboxRunnerClient client(boolean enabled, String url, String token) {
        return new SandboxRunnerClient(properties(enabled, url, token), mapper);
    }

    @Test
    void refusesToExecuteWhenDisabledOrMisconfigured() {
        var disabled = client(false, "https://runner.example", "0123456789abcdef").run("JAVA", "code", "");
        assertFalse(disabled.executed());
        assertEquals("UNAVAILABLE", disabled.status());
        assertTrue(disabled.message().contains("PLAYGROUND_RUNNER_ENABLED=false"));

        var noUrl = client(true, "", "0123456789abcdef").run("JAVA", "code", "");
        assertFalse(noUrl.executed());
        assertEquals("UNAVAILABLE", noUrl.status());

        var shortToken = client(true, "https://runner.example", "short").run("JAVA", "code", "");
        assertFalse(shortToken.executed());
        assertEquals("UNAVAILABLE", shortToken.status());
        assertTrue(shortToken.message().contains("16+"));
    }

    @Test
    void refusesNonHttpsRemoteUrlsAndEmbeddedCredentials() {
        var plainRemote = client(true, "http://runner.internal:8080", "0123456789abcdef").run("JAVA", "code", "");
        assertFalse(plainRemote.executed());
        assertEquals("UNAVAILABLE", plainRemote.status());
        assertTrue(plainRemote.message().contains("HTTPS"));

        var withCreds = client(true, "https://user:pass@runner.example", "0123456789abcdef").run("JAVA", "code", "");
        assertFalse(withCreds.executed());
        assertEquals("UNAVAILABLE", withCreds.status());
        assertTrue(withCreds.message().contains("credentials"));

        var badScheme = client(true, "ftp://runner.example", "0123456789abcdef").run("JAVA", "code", "");
        assertFalse(badScheme.executed());
        assertEquals("UNAVAILABLE", badScheme.status());
    }

    @Test
    void prettyPrintsSelectedScalarPayloadsAndDisablesRunnerByDefault() throws Exception {
        AtomicReference<String> auth = new AtomicReference<>();
        AtomicReference<String> path = new AtomicReference<>();
        AtomicReference<String> payload = new AtomicReference<>();
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/run", exchange -> {
            path.set(exchange.getRequestURI().getPath());
            auth.set(exchange.getRequestHeaders().getFirst("Authorization"));
            payload.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            byte[] response = mapper.writeValueAsBytes(Map.of(
                    "status", "COMPLETED",
                    "stdout", "5\n",
                    "stderr", "",
                    "compilerOutput", "",
                    "exitCode", 0,
                    "durationMs", 123,
                    "timedOut", false,
                    "message", "Executed in the isolated sandbox."));
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, response.length);
            exchange.getResponseBody().write(response);
            exchange.close();
        });
        server.start();
        String url = "http://127.0.0.1:" + server.getAddress().getPort();
        String token = "0123456789abcdef-strong-token";

        var result = client(true, url, token).run("JAVA", "public class Solution {}", "2 3\n",
                "Solution.java", "Main");
        assertTrue(result.executed());
        assertEquals("COMPLETED", result.status());
        assertEquals("5\n", result.stdout());
        assertEquals(0, result.exitCode());
        assertEquals(123, result.durationMs());
        assertFalse(result.timedOut());
        assertEquals("/run", path.get());
        assertEquals("Bearer " + token, auth.get());
        JsonNode sent = mapper.readTree(payload.get());
        assertEquals("JAVA", sent.get("language").asText());
        assertEquals("public class Solution {}", sent.get("code").asText());
        assertEquals("2 3\n", sent.get("stdin").asText());
        assertEquals("Solution.java", sent.get("fileName").asText());
        assertEquals("Main", sent.get("mainClass").asText());
        assertEquals(3, sent.get("timeoutSeconds").asInt());
        assertEquals(256, sent.get("limits").get("memoryMb").asInt());
        assertEquals(65_536, sent.get("limits").get("outputBytes").asInt());
    }

    @Test
    void reportsAuthenticationFailureServerFailureAndRedirectsAsErrorsWithoutFollowing() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/unauthorized", exchange -> {
            exchange.sendResponseHeaders(401, -1);
            exchange.close();
        });
        server.createContext("/error", exchange -> {
            exchange.sendResponseHeaders(500, -1);
            exchange.close();
        });
        server.createContext("/redirect", exchange -> {
            exchange.getResponseHeaders().add("Location", "/elsewhere");
            exchange.sendResponseHeaders(302, -1);
            exchange.close();
        });
        server.createContext("/badjson", exchange -> {
            byte[] body = "not-json".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        String base = "http://127.0.0.1:" + server.getAddress().getPort();
        String token = "0123456789abcdef-strong-token";

        var unauthorized = client(true, base + "/unauthorized", token).run("JAVA", "code", "");
        assertFalse(unauthorized.executed());
        assertEquals("ERROR", unauthorized.status());
        assertTrue(unauthorized.message().contains("credentials"));

        var failed = client(true, base + "/error", token).run("JAVA", "code", "");
        assertFalse(failed.executed());
        assertTrue(failed.message().contains("HTTP 500"));

        var redirect = client(true, base + "/redirect", token).run("JAVA", "code", "");
        assertFalse(redirect.executed());
        assertTrue(redirect.message().contains("HTTP 302"));

        var badJson = client(true, base + "/badjson", token).run("JAVA", "code", "");
        assertFalse(badJson.executed());
        assertEquals("ERROR", badJson.status());
        assertTrue(badJson.message().contains("could not be processed"));
    }

    @Test
    void unreachableRunnerReturnsUnavailableInsteadOfThrowing() throws Exception {
        int freePort;
        try (ServerSocket socket = new ServerSocket(0)) {
            freePort = socket.getLocalPort();
        }
        var result = client(true, "http://127.0.0.1:" + freePort, "0123456789abcdef-strong-token")
                .run("JAVA", "code", "");
        assertFalse(result.executed());
        assertEquals("UNAVAILABLE", result.status());
        assertTrue(result.message().contains("unreachable"));
    }

    @Test
    void parsesTimeoutFlagAndStatus() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/run", exchange -> {
            byte[] response = mapper.writeValueAsBytes(Map.of(
                    "status", "TIMEOUT", "stdout", "", "stderr", "", "compilerOutput", "",
                    "durationMs", 5000, "timedOut", true));
            exchange.sendResponseHeaders(200, response.length);
            exchange.getResponseBody().write(response);
            exchange.close();
        });
        server.start();
        var result = client(true, "http://127.0.0.1:" + server.getAddress().getPort(),
                "0123456789abcdef-strong-token").run("JAVA", "while(true){}", "");
        assertTrue(result.executed());
        assertEquals("TIMEOUT", result.status());
        assertTrue(result.timedOut());
        assertTrue(result.message().toLowerCase().contains("timed out"));
    }
}
