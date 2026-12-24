package com.academy.configuration;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.env.EnvironmentPostProcessor;
import org.springframework.core.Ordered;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;

import java.util.HashMap;
import java.util.Map;

/**
 * Managed PostgreSQL providers (Render, Neon, Railway, Heroku) expose connection
 * strings such as {@code postgresql://user:pass@host/db?sslmode=require}. JDBC needs
 * the {@code jdbc:} prefix. This post-processor normalizes DB_URL early so provider
 * dashboards can pass their native URL without extra glue.
 */
public class DatabaseUrlEnvironmentPostProcessor implements EnvironmentPostProcessor, Ordered {

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        String raw = environment.getProperty("DB_URL");
        if (raw == null) raw = environment.getProperty("spring.datasource.url");
        if (raw == null) return;
        String trimmed = raw.trim();
        if (trimmed.startsWith("postgres://")) {
            String jdbc = "jdbc:postgresql://" + trimmed.substring("postgres://".length());
            Map<String, Object> override = new HashMap<>();
            override.put("DB_URL", jdbc);
            override.put("spring.datasource.url", jdbc);
            environment.getPropertySources().addFirst(new MapPropertySource("normalizedDatabaseUrl", override));
        } else if (trimmed.startsWith("postgresql://")) {
            String jdbc = "jdbc:" + trimmed;
            Map<String, Object> override = new HashMap<>();
            override.put("DB_URL", jdbc);
            override.put("spring.datasource.url", jdbc);
            environment.getPropertySources().addFirst(new MapPropertySource("normalizedDatabaseUrl", override));
        }
    }

    @Override
    public int getOrder() {
        return Ordered.LOWEST_PRECEDENCE;
    }
}
