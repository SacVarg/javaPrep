package com.academy.playground;

import com.academy.common.ApiException;
import com.academy.configuration.AppProperties;
import org.springframework.stereotype.Service;

import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Single backend entry point for delegating Java execution to the isolated sandbox runner.
 * Both Coding Practice and Coding Playground use this service; nothing here ever compiles or
 * executes submitted code inside the Spring Boot process.
 */
@Service
public class CodeExecutionService {

    public static final String DEFAULT_LANGUAGE = "JAVA";
    public static final String DEFAULT_FILE_NAME = "Main.java";
    public static final String DEFAULT_MAIN_CLASS = "Main";
    private static final Set<String> SUPPORTED_LANGUAGES = Set.of("JAVA");
    private static final Pattern JAVA_IDENTIFIER = Pattern.compile("[A-Za-z_$][A-Za-z0-9_$]*");

    private final SandboxRunnerClient runnerClient;
    private final AppProperties properties;

    public CodeExecutionService(SandboxRunnerClient runnerClient, AppProperties properties) {
        this.runnerClient = runnerClient;
        this.properties = properties;
    }

    public String normalizeLanguage(String raw, boolean required) {
        String value = raw == null || raw.isBlank() ? (required ? DEFAULT_LANGUAGE : null)
                : raw.trim().toUpperCase(Locale.ROOT);
        if (value == null) return null;
        if (!SUPPORTED_LANGUAGES.contains(value)) {
            throw ApiException.badRequest("UNSUPPORTED_LANGUAGE",
                    "Only Java (JAVA) is supported in the playground right now; the exercise and runner contracts are extensible to more languages.");
        }
        return value;
    }

    public void validateSubmission(String language, String code, String stdin) {
        normalizeLanguage(language, true);
        String safeCode = code == null ? "" : code;
        String safeStdin = stdin == null ? "" : stdin;
        AppProperties.Playground cfg = properties.getPlayground();
        int maxCode = Math.max(1000, cfg.getMaxCodeChars());
        int maxStdin = Math.max(1000, cfg.getMaxStdinChars());
        if (safeCode.length() > maxCode) {
            throw ApiException.badRequest("CODE_TOO_LONG",
                    "Submitted code exceeds the maximum of " + maxCode + " characters");
        }
        if (safeStdin.length() > maxStdin) {
            throw ApiException.badRequest("STDIN_TOO_LONG",
                    "Standard input exceeds the maximum of " + maxStdin + " characters");
        }
    }

    public SandboxRunnerClient.RunnerResult executeJava(String source, String stdin, String fileName, String mainClass) {
        String safeFileName = fileName == null || fileName.isBlank() ? DEFAULT_FILE_NAME : fileName.trim();
        String safeMainClass = mainClass == null || mainClass.isBlank() ? DEFAULT_MAIN_CLASS : mainClass.trim();
        if (!safeFileName.endsWith(".java")
                || !JAVA_IDENTIFIER.matcher(safeFileName.substring(0, safeFileName.length() - 5)).matches()) {
            throw ApiException.badRequest("INVALID_SOURCE_FILE", "The sandbox source file name is invalid");
        }
        if (!JAVA_IDENTIFIER.matcher(safeMainClass).matches()) {
            throw ApiException.badRequest("INVALID_MAIN_CLASS", "The sandbox main class is invalid");
        }
        return runnerClient.run(DEFAULT_LANGUAGE, source == null ? "" : source, stdin == null ? "" : stdin,
                safeFileName, safeMainClass);
    }

    public static String unavailableMessage(String runnerMessage) {
        return runnerMessage
                + " Code execution requires the separate hardened sandbox service described in sandbox/README.md; "
                + "deploy it and set PLAYGROUND_RUNNER_ENABLED=true, PLAYGROUND_RUNNER_URL and PLAYGROUND_RUNNER_TOKEN. "
                + "The editor, stdin, sample solutions and output comparison remain available for learning.";
    }

    /** Normalizes line endings and trailing whitespace/newlines for forgiving output comparison. */
    public static String normalizeOutput(String value) {
        if (value == null) return "";
        String[] lines = value.replace("\r\n", "\n").replace('\r', '\n').split("\n", -1);
        StringBuilder builder = new StringBuilder();
        int start = 0;
        int end = lines.length;
        while (start < end && lines[start].stripTrailing().isEmpty()) start++;
        while (end > start && lines[end - 1].stripTrailing().isEmpty()) end--;
        for (int i = start; i < end; i++) {
            if (i > start) builder.append('\n');
            builder.append(lines[i].stripTrailing());
        }
        return builder.toString();
    }
}
