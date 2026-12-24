package com.academy.configuration;

import org.junit.jupiter.api.Test;
import org.springframework.boot.SpringApplication;
import org.springframework.mock.env.MockEnvironment;

import static org.junit.jupiter.api.Assertions.assertEquals;

class DatabaseUrlEnvironmentPostProcessorTest {

    private final DatabaseUrlEnvironmentPostProcessor processor = new DatabaseUrlEnvironmentPostProcessor();

    @Test
    void convertsPostgresSchemeToJdbc() {
        MockEnvironment env = new MockEnvironment();
        env.setProperty("DB_URL", "postgres://user:pass@db.example.com:5432/academy?sslmode=require");

        processor.postProcessEnvironment(env, new SpringApplication());

        assertEquals("jdbc:postgresql://user:pass@db.example.com:5432/academy?sslmode=require", env.getProperty("DB_URL"));
        assertEquals("jdbc:postgresql://user:pass@db.example.com:5432/academy?sslmode=require", env.getProperty("spring.datasource.url"));
    }

    @Test
    void convertsPostgresqlSchemeToJdbc() {
        MockEnvironment env = new MockEnvironment();
        env.setProperty("DB_URL", "postgresql://user:pass@db.example.com/academy");

        processor.postProcessEnvironment(env, new SpringApplication());

        assertEquals("jdbc:postgresql://user:pass@db.example.com/academy", env.getProperty("DB_URL"));
    }

    @Test
    void leavesJdbcUrlUntouched() {
        MockEnvironment env = new MockEnvironment();
        env.setProperty("DB_URL", "jdbc:postgresql://localhost:5432/academy");

        processor.postProcessEnvironment(env, new SpringApplication());

        assertEquals("jdbc:postgresql://localhost:5432/academy", env.getProperty("DB_URL"));
        assertEquals(null, env.getProperty("spring.datasource.url"));
    }

    @Test
    void noOpWithoutUrl() {
        MockEnvironment env = new MockEnvironment();
        processor.postProcessEnvironment(env, new SpringApplication());
        assertEquals(null, env.getProperty("DB_URL"));
    }
}
