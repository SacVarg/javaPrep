package com.academy.configuration;

import com.academy.ai.AiProviderConfiguration;
import com.academy.ai.AiProviderConfigurationRepository;
import com.academy.user.User;
import com.academy.user.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;

/**
 * Creates optional accounts from environment variables and the default AI provider
 * configuration row. No credentials are hardcoded here; if env variables are absent
 * nothing is created and users register through the public registration endpoint.
 */
@Slf4j
@Component
@Order(5)
@RequiredArgsConstructor
public class DataInitializer implements ApplicationRunner {

    private final AppProperties properties;
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final AiProviderConfigurationRepository aiConfigRepository;

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (properties.getSeed().isOnly()) {
            return;
        }
        syncBootstrapAdmin(properties.getBootstrapAdmin().getEmail(), properties.getBootstrapAdmin().getPassword(),
                properties.getBootstrapAdmin().getDisplayName());
        createUserIfConfigured(properties.getDemoUser().getEmail(), properties.getDemoUser().getPassword(),
                properties.getDemoUser().getDisplayName(), "USER");
        ensureAiConfiguration();
    }

    /**
     * Keeps the configured bootstrap administrator authoritative on every startup.
     * If the environment email or password changes, the matching account is created/updated
     * and any previous active ADMIN account is deactivated so old bootstrap credentials
     * can no longer sign in. Existing data is preserved (accounts are never deleted).
     */
    private void syncBootstrapAdmin(String rawEmail, String password, String displayName) {
        if (rawEmail == null || rawEmail.isBlank() || password == null || password.isBlank()) {
            return;
        }
        String email = rawEmail.trim().toLowerCase(Locale.ROOT);
        if (password.length() < 8) {
            log.warn("Skipping bootstrap ADMIN account {}: configured password is shorter than 8 characters", email);
            return;
        }
        User user = userRepository.findByEmailIgnoreCase(email).orElse(null);
        boolean created = user == null;
        if (created) {
            user = new User();
            user.setEmail(email);
        }
        boolean passwordChanged = created || user.getPasswordHash() == null
                || !passwordEncoder.matches(password, user.getPasswordHash());
        if (passwordChanged) {
            user.setPasswordHash(passwordEncoder.encode(password));
        }
        if (displayName != null && !displayName.isBlank()) {
            user.setDisplayName(displayName.trim());
        } else if (created || user.getDisplayName() == null || user.getDisplayName().isBlank()) {
            user.setDisplayName("Academy Admin");
        }
        user.setRole("ADMIN");
        user.setActive(true);
        user = userRepository.save(user);
        if (created) {
            log.info("Created bootstrap ADMIN account {}", email);
        } else {
            log.info("Synchronized bootstrap ADMIN account {}", email);
        }
        for (User other : userRepository.findAll()) {
            if (other.isAdmin() && other.isActive() && !other.getId().equals(user.getId())) {
                other.setActive(false);
                userRepository.save(other);
                log.info("Deactivated superseded ADMIN account {}", other.getId());
            }
        }
    }

    private void createUserIfConfigured(String rawEmail, String password, String displayName, String role) {
        if (rawEmail == null || rawEmail.isBlank() || password == null || password.isBlank()) {
            return;
        }
        String email = rawEmail.trim().toLowerCase(Locale.ROOT);
        if (userRepository.existsByEmailIgnoreCase(email)) {
            return;
        }
        if (password.length() < 8) {
            log.warn("Skipping bootstrap account {}: configured password is shorter than 8 characters", email);
            return;
        }
        User user = new User();
        user.setEmail(email);
        user.setDisplayName(displayName == null || displayName.isBlank() ? "Academy User" : displayName.trim());
        user.setPasswordHash(passwordEncoder.encode(password));
        user.setRole(role);
        userRepository.save(user);
        log.info("Created bootstrap {} account {}", role, email);
    }

    private void ensureAiConfiguration() {
        if (aiConfigRepository.count() > 0) {
            return;
        }
        AppProperties.Ai ai = properties.getAi();
        AiProviderConfiguration config = new AiProviderConfiguration();
        config.setProviderName("openai-compatible");
        config.setBaseUrl(ai.getBaseUrl());
        config.setModel(ai.getModel());
        config.setApiKeyEnvVar(ai.getApiKeyEnvVar());
        config.setEnabled(ai.isEnabled());
        config.setActive(true);
        config.setMaxOutputTokens(ai.getMaxOutputTokens());
        config.setTemperature(ai.getTemperature());
        config.setDailyRequestLimit(ai.getDailyRequestLimit());
        aiConfigRepository.save(config);
    }
}
