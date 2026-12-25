package com.academy.playground;

import com.academy.coding.CodingHarness;
import com.academy.coding.CodingService;
import com.academy.configuration.AppProperties;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;

import java.io.IOException;
import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Exercises the real isolated sandbox runner process (Python + javac/java) end to end.
 * Requires python3 and a JDK on PATH; skipped automatically when they are unavailable.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class RealSandboxRunnerTest {

    private static final String TOKEN = "real-runner-test-token-0123456789abcdef";
    private static Process runnerProcess;
    private static Path runnerLog;
    private static int port;
    private static CodeExecutionService executionService;

    @BeforeAll
    void startRunner() throws Exception {
        Path script = Path.of("..", "sandbox", "runner.py");
        if (!Files.isRegularFile(script)) script = Path.of("sandbox", "runner.py");
        Assumptions.assumeTrue(Files.isRegularFile(script), "sandbox/runner.py not found");
        Assumptions.assumeTrue(commandAvailable("python3"), "python3 not available");
        Assumptions.assumeTrue(commandAvailable("javac"), "javac not available");
        Assumptions.assumeTrue(commandAvailable("java"), "java not available");

        try (ServerSocket socket = new ServerSocket(0)) {
            port = socket.getLocalPort();
        }
        runnerLog = Files.createTempFile("runner-test-", ".log");
        ProcessBuilder builder = new ProcessBuilder("python3", script.toAbsolutePath().toString());
        builder.redirectErrorStream(true);
        builder.redirectOutput(runnerLog.toFile());
        var env = builder.environment();
        env.clear();
        env.put("PATH", System.getenv().getOrDefault("PATH", "/usr/local/bin:/usr/bin:/bin"));
        env.put("PORT", String.valueOf(port));
        env.put("RUNNER_TOKEN", TOKEN);
        env.put("RUNNER_TMP_DIR", Files.createTempDirectory("runner-work-").toString());
        env.put("RUNNER_MAX_TIMEOUT_SECONDS", "2");
        env.put("RUNNER_COMPILE_TIMEOUT_SECONDS", "10");
        env.put("RUNNER_MAX_CODE_CHARS", "40000");
        env.put("RUNNER_MAX_PROCESSES", "4096");
        runnerProcess = builder.start();

        HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(1)).build();
        boolean up = false;
        long deadline = System.currentTimeMillis() + 15_000;
        while (System.currentTimeMillis() < deadline) {
            if (!runnerProcess.isAlive()) break;
            try {
                HttpResponse<String> health = client.send(HttpRequest.newBuilder(
                                URI.create("http://127.0.0.1:" + port + "/health"))
                        .timeout(Duration.ofSeconds(1)).GET().build(), HttpResponse.BodyHandlers.ofString());
                if (health.statusCode() == 200 && health.body().contains("playground-sandbox")) {
                    up = true;
                    break;
                }
            } catch (IOException ignored) {
                // still starting
            }
            Thread.sleep(100);
        }
        if (!up) {
            runnerProcess.destroyForcibly();
            fail("sandbox runner did not become healthy. Log:\n" + Files.readString(runnerLog));
        }

        AppProperties properties = new AppProperties();
        properties.getPlayground().setRunnerEnabled(true);
        properties.getPlayground().setRunnerUrl("http://127.0.0.1:" + port);
        properties.getPlayground().setRunnerToken(TOKEN);
        properties.getPlayground().setConnectTimeoutSeconds(2);
        properties.getPlayground().setRequestTimeoutSeconds(10);
        properties.getPlayground().setRunTimeoutSeconds(2);
        SandboxRunnerClient runnerClient = new SandboxRunnerClient(properties, new ObjectMapper());
        executionService = new CodeExecutionService(runnerClient, properties);
    }

    @AfterAll
    void stopRunner() {
        if (runnerProcess != null) runnerProcess.destroyForcibly();
    }

    private static boolean commandAvailable(String command) {
        try {
            Process p = new ProcessBuilder(command, command.equals("javac") ? "-version" : "--version")
                    .redirectErrorStream(true).start();
            p.getInputStream().readAllBytes();
            return p.waitFor() == 0;
        } catch (Exception ex) {
            return false;
        }
    }

    @Test
    void runsHelloWorldAndStdinPrograms() {
        var hello = executionService.executeJava("""
                public class Main {
                    public static void main(String[] args) {
                        System.out.println("Hello World");
                    }
                }
                """, "", "Main.java", "Main");
        assertTrue(hello.executed());
        assertEquals("COMPLETED", hello.status());
        assertEquals("Hello World\n", hello.stdout());
        assertEquals("", hello.stderr());
        assertEquals(0, hello.exitCode());

        var stdin = executionService.executeJava("""
                import java.util.Scanner;
                public class Main {
                    public static void main(String[] args) {
                        Scanner scanner = new Scanner(System.in);
                        System.out.println(scanner.nextInt() + scanner.nextInt());
                    }
                }
                """, "17 25\n", "Main.java", "Main");
        assertTrue(stdin.executed());
        assertEquals("42\n", stdin.stdout());
        assertEquals(0, stdin.exitCode());
    }

    @Test
    void reportsCompilationErrorRuntimeExceptionAndTimeout() {
        var compile = executionService.executeJava("""
                public class Main {
                    public static void main(String[] args) {
                        System.out.println("missing semicolon")
                    }
                }
                """, "", "Main.java", "Main");
        assertTrue(compile.executed());
        assertEquals("FAILED", compile.status());
        assertFalse(compile.compilerOutput().isBlank());
        assertTrue(compile.compilerOutput().contains("error"));
        assertNotEquals(0, compile.exitCode());

        var runtime = executionService.executeJava("""
                public class Main {
                    public static void main(String[] args) {
                        throw new RuntimeException("boom-from-sandbox");
                    }
                }
                """, "", "Main.java", "Main");
        assertTrue(runtime.executed());
        assertEquals("COMPLETED", runtime.status());
        assertNotEquals(0, runtime.exitCode());
        assertTrue(runtime.stderr().contains("boom-from-sandbox"));

        var timeout = executionService.executeJava("""
                public class Main {
                    public static void main(String[] args) {
                        while (true) {}
                    }
                }
                """, "", "Main.java", "Main");
        assertTrue(timeout.executed());
        assertTrue(timeout.timedOut());
        assertEquals("TIMEOUT", timeout.status());
        assertTrue(timeout.message().toLowerCase().contains("limit"));
    }


    @Test
    void runsEverySeededReferenceSolutionAgainstEverySampleCase() throws Exception {
        JsonNode problems;
        try (var in = getClass().getClassLoader().getResourceAsStream("seed/coding-problems.yml")) {
            assertNotNull(in, "seed/coding-problems.yml must be on the test classpath");
            problems = new ObjectMapper(new YAMLFactory()).readTree(in);
        }
        assertNotNull(problems);
        assertTrue(problems.isArray() && problems.size() >= 19);
        int executedCases = 0;
        for (JsonNode problem : problems) {
            String slug = problem.get("slug").asText();
            CodingHarness.Spec harness = CodingHarness.forSlug(slug);
            assertNotNull(harness, "Missing harness for " + slug);
            String solution = problem.get("javaSolution").asText();
            for (JsonNode testCase : problem.get("testCases")) {
                String input = testCase.get("input").asText();
                String expected = testCase.get("expectedOutput").asText();
                var result = executionService.executeJava(
                        solution + "\n" + harness.harnessSource(), input,
                        harness.fileName(), harness.mainClass());
                String context = slug + " input=" + input + " compiler=" + result.compilerOutput()
                        + " stderr=" + result.stderr();
                assertTrue(result.executed(), context);
                assertEquals("COMPLETED", result.status(), context);
                assertEquals(0, result.exitCode(), context);
                assertTrue(CodingService.outputsMatch(slug, result.stdout(), expected),
                        context + " stdout=" + result.stdout() + " expected=" + expected);
                executedCases++;
            }
        }
        assertTrue(executedCases >= 50, "Expected all seeded sample cases to run, got " + executedCases);
    }

    @Test
    void runsCodingPracticeMethodSkeletonsThroughTheSameSandbox() {
        CodingHarness.Spec harness = CodingHarness.forSlug("two-sum");
        assertNotNull(harness);
        String userCode = """
                import java.util.*;
                public class Solution {
                    public int[] twoSum(int[] nums, int target) {
                        Map<Integer, Integer> seen = new HashMap<>();
                        for (int i = 0; i < nums.length; i++) {
                            Integer j = seen.get(target - nums[i]);
                            if (j != null) return new int[]{j, i};
                            seen.put(nums[i], i);
                        }
                        return new int[]{};
                    }
                }
                """;
        var result = executionService.executeJava(userCode + "\n" + harness.harnessSource(),
                "2 7 11 15\n9", harness.fileName(), harness.mainClass());
        assertTrue(result.executed());
        assertEquals("COMPLETED", result.status());
        assertEquals("0 1\n", result.stdout());
        assertEquals(0, result.exitCode());
    }

    @Test
    void enforcesBearerTokenAndRejectsUnsafeSourceFileNames() throws Exception {
        HttpClient client = HttpClient.newHttpClient();
        String endpoint = "http://127.0.0.1:" + port + "/run";
        String payload = "{\"language\":\"JAVA\",\"code\":\"public class Main {}\",\"stdin\":\"\"}";

        HttpResponse<String> unauthorized = client.send(HttpRequest.newBuilder(URI.create(endpoint))
                .header("Content-Type", "application/json")
                .header("Authorization", "Bearer wrong-token-0123456789")
                .POST(HttpRequest.BodyPublishers.ofString(payload)).build(), HttpResponse.BodyHandlers.ofString());
        assertEquals(401, unauthorized.statusCode());

        HttpResponse<String> traversal = client.send(HttpRequest.newBuilder(URI.create(endpoint))
                .header("Content-Type", "application/json")
                .header("Authorization", "Bearer " + TOKEN)
                .POST(HttpRequest.BodyPublishers.ofString(
                        "{\"language\":\"JAVA\",\"code\":\"public class Main {}\",\"stdin\":\"\",\"fileName\":\"../Main.java\"}"))
                .build(), HttpResponse.BodyHandlers.ofString());
        assertEquals(400, traversal.statusCode());
        assertTrue(traversal.body().contains("invalid_file_name"));
    }
}
