package com.academy.ai;

import com.academy.common.ApiException;
import com.academy.common.AuditService;
import com.academy.configuration.AppProperties;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;

@Slf4j
@Service
public class AiService {

    public record AiStatus(boolean enabled, boolean keyConfigured, boolean available, String provider, String model,
                           int dailyLimitPerUser, long requestsToday, long remainingToday, String message) {
    }

    public record AdminAiConfig(String providerName, String baseUrl, String model, String apiKeyEnvVar,
                                boolean enabled, int maxOutputTokens, double temperature, int dailyRequestLimit,
                                boolean keyConfigured, boolean available, String message) {
    }

    public record UpdateAiConfigRequest(String baseUrl, String model, Boolean enabled, Integer maxOutputTokens,
                                        Double temperature, Integer dailyRequestLimit) {
    }

    private final AiProviderConfigurationRepository configRepository;
    private final AiUsageRepository usageRepository;
    private final AiChatClient chatClient;
    private final AppProperties properties;
    private final AuditService auditService;

    public AiService(AiProviderConfigurationRepository configRepository, AiUsageRepository usageRepository,
                     AiChatClient chatClient, AppProperties properties, AuditService auditService) {
        this.configRepository = configRepository;
        this.usageRepository = usageRepository;
        this.chatClient = chatClient;
        this.properties = properties;
        this.auditService = auditService;
    }

    @Transactional(readOnly = true)
    public AiStatus status(Long userId) {
        AiProviderConfiguration config = activeConfig();
        if (config == null) {
            return new AiStatus(false, false, false, null, null, 0, 0, 0,
                    "AI provider is not configured on this server.");
        }
        boolean globallyEnabled = properties.getAi().isEnabled();
        boolean enabled = globallyEnabled && config.isEnabled();
        boolean keyConfigured = !resolveApiKey(config).isBlank();
        long requestsToday = usageRepository.countByUserIdAndCreatedAtAfter(userId, startOfToday());
        long remaining = Math.max(0, config.getDailyRequestLimit() - requestsToday);
        boolean available = enabled && keyConfigured && remaining > 0;
        String message;
        if (!globallyEnabled) {
            message = "AI features are disabled by the server administrator.";
        } else if (!config.isEnabled()) {
            message = "The AI provider is disabled in the admin configuration.";
        } else if (!keyConfigured) {
            message = "AI provider is not configured. Set AI_API_KEY on the backend to enable AI mock interviews.";
        } else if (remaining == 0) {
            message = "Daily AI request limit reached. Try again tomorrow or use a rule-based mock interview.";
        } else {
            message = "AI provider is ready (" + config.getModel() + ").";
        }
        return new AiStatus(enabled, keyConfigured, available, config.getProviderName(), config.getModel(),
                config.getDailyRequestLimit(), requestsToday, remaining, message);
    }

    /**
     * Sends a chat request and records usage. Throws an ApiException when AI is not
     * available; never returns fabricated content.
     */
    @Transactional
    public String chat(Long userId, String endpoint, String systemPrompt, String userPrompt) {
        AiProviderConfiguration config = activeConfig();
        AiStatus status = status(userId);
        if (!status.available()) {
            HttpStatus httpStatus = status.remainingToday() == 0 && status.keyConfigured() && status.enabled()
                    ? HttpStatus.TOO_MANY_REQUESTS : HttpStatus.CONFLICT;
            String code = status.remainingToday() == 0 && status.keyConfigured() && status.enabled()
                    ? "AI_LIMIT_REACHED" : "AI_NOT_CONFIGURED";
            throw new ApiException(httpStatus, code, status.message());
        }
        String apiKey = resolveApiKey(config);
        try {
            String response = chatClient.chat(config, apiKey, systemPrompt, userPrompt);
            recordUsage(userId, config.getProviderName(), endpoint, true, null);
            return response;
        } catch (AiProviderException ex) {
            recordUsage(userId, config.getProviderName(), endpoint, false, ex.getMessage());
            log.warn("AI request failed for user {} on {}: {}", userId, endpoint, ex.getMessage());
            throw new ApiException(HttpStatus.BAD_GATEWAY, "AI_PROVIDER_ERROR",
                    "The AI provider request failed, so no evaluation was generated. Please retry or use a rule-based interview.");
        }
    }

    @Transactional(readOnly = true)
    public AdminAiConfig adminConfig() {
        AiProviderConfiguration config = activeConfig();
        if (config == null) {
            throw ApiException.notFound("AI configuration");
        }
        AiStatus probe = probe(config);
        return new AdminAiConfig(config.getProviderName(), config.getBaseUrl(), config.getModel(),
                config.getApiKeyEnvVar(), config.isEnabled() && properties.getAi().isEnabled(), config.getMaxOutputTokens(),
                config.getTemperature(), config.getDailyRequestLimit(), probe.keyConfigured(), probe.available(), probe.message());
    }

    @Transactional
    public AdminAiConfig updateConfig(Long adminId, UpdateAiConfigRequest request) {
        AiProviderConfiguration config = activeConfig();
        if (config == null) throw ApiException.notFound("AI configuration");
        if (request.baseUrl() != null) {
            String url = request.baseUrl().trim();
            if (!(url.startsWith("https://") || url.startsWith("http://localhost") || url.startsWith("http://127.0.0.1"))) {
                throw ApiException.badRequest("INVALID_BASE_URL", "Base URL must use https:// (http is allowed only for localhost)");
            }
            if (url.length() > 380) throw ApiException.badRequest("INVALID_BASE_URL", "Base URL is too long");
            config.setBaseUrl(url.replaceAll("/+$", ""));
        }
        if (request.model() != null) {
            String model = request.model().trim();
            if (model.isEmpty() || model.length() > 120) throw ApiException.badRequest("INVALID_MODEL", "Model name must be 1-120 characters");
            config.setModel(model);
        }
        if (request.enabled() != null) config.setEnabled(request.enabled());
        if (request.maxOutputTokens() != null) {
            if (request.maxOutputTokens() < 128 || request.maxOutputTokens() > 4096) {
                throw ApiException.badRequest("INVALID_MAX_TOKENS", "maxOutputTokens must be between 128 and 4096");
            }
            config.setMaxOutputTokens(request.maxOutputTokens());
        }
        if (request.temperature() != null) {
            if (request.temperature() < 0 || request.temperature() > 1.5) {
                throw ApiException.badRequest("INVALID_TEMPERATURE", "temperature must be between 0 and 1.5");
            }
            config.setTemperature(request.temperature());
        }
        if (request.dailyRequestLimit() != null) {
            if (request.dailyRequestLimit() < 1 || request.dailyRequestLimit() > 500) {
                throw ApiException.badRequest("INVALID_DAILY_LIMIT", "dailyRequestLimit must be between 1 and 500");
            }
            config.setDailyRequestLimit(request.dailyRequestLimit());
        }
        config = configRepository.save(config);
        auditService.record(adminId, "AI_CONFIG_UPDATED", "AI_PROVIDER_CONFIGURATION", config.getId(),
                "enabled=" + config.isEnabled() + ", model=" + config.getModel());
        return adminConfig();
    }

    private AiProviderConfiguration activeConfig() {
        return configRepository.findFirstByActiveTrueOrderByIdAsc().orElse(null);
    }

    private AiStatus probe(AiProviderConfiguration config) {
        boolean globallyEnabled = properties.getAi().isEnabled();
        boolean enabled = globallyEnabled && config.isEnabled();
        boolean keyConfigured = !resolveApiKey(config).isBlank();
        long requestsToday = usageRepository.countByCreatedAtAfter(startOfToday());
        long remaining = Math.max(0, config.getDailyRequestLimit() - requestsToday);
        boolean available = enabled && keyConfigured && remaining > 0;
        String message;
        if (!globallyEnabled) message = "AI features are disabled by AI_ENABLED=false on the server.";
        else if (!config.isEnabled()) message = "The AI provider is disabled in this configuration.";
        else if (!keyConfigured) message = "No API key found. Set " + config.getApiKeyEnvVar() + " in the backend environment.";
        else message = "AI provider is configured (" + config.getModel() + ").";
        return new AiStatus(enabled, keyConfigured, available, config.getProviderName(), config.getModel(),
                config.getDailyRequestLimit(), requestsToday, remaining, message);
    }

    private String resolveApiKey(AiProviderConfiguration config) {
        String envName = config.getApiKeyEnvVar();
        String fromEnv = envName == null || envName.isBlank() ? null : System.getenv(envName);
        if (fromEnv != null && !fromEnv.isBlank()) return fromEnv.trim();
        String fromProps = properties.getAi().getApiKey();
        return fromProps == null ? "" : fromProps.trim();
    }

    private void recordUsage(Long userId, String provider, String endpoint, boolean success, String error) {
        AiUsage usage = new AiUsage();
        usage.setUserId(userId);
        usage.setProvider(provider);
        usage.setEndpoint(endpoint);
        usage.setSuccess(success);
        usage.setErrorMessage(error == null ? null : error.substring(0, Math.min(500, error.length())));
        usageRepository.save(usage);
    }

    private Instant startOfToday() {
        return LocalDate.now(ZoneOffset.UTC).atStartOfDay(ZoneOffset.UTC).toInstant();
    }
}
