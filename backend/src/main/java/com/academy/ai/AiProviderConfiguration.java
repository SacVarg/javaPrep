package com.academy.ai;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

@Entity
@Table(name = "ai_provider_configuration")
@Getter
@Setter
@NoArgsConstructor
public class AiProviderConfiguration {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "provider_name", nullable = false, length = 80)
    private String providerName = "openai-compatible";

    @Column(name = "base_url", nullable = false, length = 400)
    private String baseUrl = "https://api.openai.com/v1";

    @Column(nullable = false, length = 120)
    private String model = "gpt-4o-mini";

    @Column(name = "api_key_env_var", nullable = false, length = 80)
    private String apiKeyEnvVar = "AI_API_KEY";

    @Column(name = "is_enabled", nullable = false)
    private boolean enabled = true;

    @Column(name = "is_active", nullable = false)
    private boolean active = true;

    @Column(name = "max_output_tokens", nullable = false)
    private int maxOutputTokens = 700;

    @Column(nullable = false)
    private double temperature = 0.2;

    @Column(name = "daily_request_limit", nullable = false)
    private int dailyRequestLimit = 40;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    @PreUpdate
    void preUpdate() {
        updatedAt = Instant.now();
    }
}
