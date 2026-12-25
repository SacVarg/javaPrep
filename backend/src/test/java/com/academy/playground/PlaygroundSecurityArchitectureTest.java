package com.academy.playground;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Guards the core safety invariant: the Spring Boot API must never compile or run
 * untrusted code in-process. Execution is delegated to the separate sandbox runner
 * whose hardening assumptions are checked here as well.
 */
class PlaygroundSecurityArchitectureTest {

    @Test
    void backendSourcesNeverExecuteProcessesOrInvokeJavaCompiler() throws IOException {
        Path src = Path.of("src/main/java");
        assertTrue(Files.isDirectory(src), "backend source directory should exist");
        List<String> forbidden = List.of("ProcessBuilder", "Runtime.getRuntime", "ToolProvider",
                "javax.tools.JavaCompiler", "ScriptEngine", "GroovyShell");
        try (Stream<Path> files = Files.walk(src)) {
            List<Path> javaFiles = files.filter(p -> p.toString().endsWith(".java")).toList();
            assertFalse(javaFiles.isEmpty());
            for (Path file : javaFiles) {
                String content = Files.readString(file);
                for (String token : forbidden) {
                    assertFalse(content.contains(token),
                            "Backend source " + file + " must not reference " + token
                                    + ": code execution belongs only in the isolated sandbox runner");
                }
            }
        }
    }

    @Test
    void runnerEnforcesResourceLimitsTimeoutsAuthAndIsolationHygiene() throws IOException {
        Path runnerPath = Path.of("../sandbox/runner.py");
        assertTrue(Files.isRegularFile(runnerPath), "sandbox runner.py should exist next to the backend module");
        String runner = Files.readString(runnerPath);
        for (String required : List.of(
                "hmac.compare_digest",
                "resource.setrlimit",
                "RLIMIT_CPU",
                "RLIMIT_FSIZE",
                "RLIMIT_NOFILE",
                "RLIMIT_NPROC",
                "RLIMIT_CORE",
                "os.setsid",
                "os.killpg",
                "TimeoutExpired",
                "shutil.rmtree",
                "RUNNER_TOKEN",
                "MAX_OUTPUT_BYTES",
                "MAX_CODE_CHARS")) {
            assertTrue(runner.contains(required), "runner must enforce/handle " + required);
        }
        assertFalse(runner.contains("shell=True"), "runner must never spawn a shell");
        assertFalse(runner.contains("os.system("), "runner must not use os.system");
        assertFalse(runner.contains("eval("), "runner must not eval input");

        Path dockerfile = Path.of("../sandbox/Dockerfile");
        String docker = Files.readString(dockerfile);
        assertTrue(docker.contains("USER 10001:10001"), "sandbox image must run as a non-root user");
        assertTrue(docker.contains("PYTHONDONTWRITEBYTECODE=1"));
    }

    @Test
    void applicationConfigDisablesRunnerByDefault() throws IOException {
        String yaml = Files.readString(Path.of("src/main/resources/application.yml"));
        assertTrue(yaml.contains("runner-enabled: ${PLAYGROUND_RUNNER_ENABLED:false}"),
                "the playground runner must be disabled unless explicitly configured");
        String testYaml = Files.readString(Path.of("src/test/resources/application-test.yml"));
        assertFalse(testYaml.contains("runner-enabled: true"),
                "tests must not require a live sandbox runner");
    }
}
