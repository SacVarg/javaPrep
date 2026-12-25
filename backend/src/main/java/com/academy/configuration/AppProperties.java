package com.academy.configuration;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

@Getter
@Setter
@ConfigurationProperties(prefix = "app")
public class AppProperties {

    private Jwt jwt = new Jwt();
    private Cors cors = new Cors();
    private Registration registration = new Registration();
    private String adminEmail = "";
    private Seed seed = new Seed();
    private DemoUser demoUser = new DemoUser();
    private BootstrapAdmin bootstrapAdmin = new BootstrapAdmin();
    private RateLimit rateLimit = new RateLimit();
    private Ai ai = new Ai();
    private Ingestion ingestion = new Ingestion();
    private Playground playground = new Playground();
    private Cleanup cleanup = new Cleanup();

    @Getter
    @Setter
    public static class Jwt {
        private String secret = "";
        private long expirationMinutes = 1440;
        private String issuer = "backend-interview-academy";
    }

    @Getter
    @Setter
    public static class Cors {
        private String allowedOrigins = "http://localhost:5173";
    }

    @Getter
    @Setter
    public static class Registration {
        private boolean enabled = false;
    }

    @Getter
    @Setter
    public static class Seed {
        private boolean enabled = true;
        private boolean only = false;
    }

    @Getter
    @Setter
    public static class DemoUser {
        private String email = "";
        private String password = "";
        private String displayName = "Demo Engineer";
    }

    @Getter
    @Setter
    public static class BootstrapAdmin {
        private String email = "";
        private String password = "";
        private String displayName = "Academy Admin";
    }

    @Getter
    @Setter
    public static class RateLimit {
        private int authPerMinute = 30;
    }

    @Getter
    @Setter
    public static class Ai {
        private String apiKey = "";
        private String baseUrl = "https://api.openai.com/v1";
        private String model = "gpt-4o-mini";
        private String apiKeyEnvVar = "AI_API_KEY";
        private boolean enabled = true;
        private int maxOutputTokens = 700;
        private double temperature = 0.2;
        private int dailyRequestLimit = 40;
        private int timeoutSeconds = 45;
    }

    @Getter
    @Setter
    public static class Playground {
        private boolean runnerEnabled = false;
        private String runnerUrl = "";
        private String runnerToken = "";
        private int connectTimeoutSeconds = 3;
        private int requestTimeoutSeconds = 15;
        private int runTimeoutSeconds = 5;
        private int maxCodeChars = 20_000;
        private int maxStdinChars = 20_000;
    }

    @Getter
    @Setter
    public static class Cleanup {
        private int batchSize = 25;
        private int pairBatchSize = 500;
        private int maxBatchesPerTick = 20;
        private long pollIntervalMs = 1000;
        private int leaseSeconds = 30;
        private boolean schedulerEnabled = true;
    }

    @Getter
    @Setter
    public static class Ingestion {
        private int connectTimeoutSeconds = 5;
        private int requestTimeoutSeconds = 8;
        private int maxBytes = 2_000_000;
        private int maxRedirects = 3;
        private int maxSummaryChars = 700;
        private int maxContentChars = 20000;
    }
}
