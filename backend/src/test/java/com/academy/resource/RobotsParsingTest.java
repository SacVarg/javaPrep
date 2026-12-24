package com.academy.resource;

import com.academy.common.JsonUtils;
import com.academy.configuration.AppProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class RobotsParsingTest {

    private final ResourceIngestionService service = new ResourceIngestionService(
            new AppProperties(), new UrlSafetyValidator(), null, null, null,
            new JsonUtils(new ObjectMapper()), null);

    @Test
    void allowsPathWhenNoRulesMatch() {
        assertTrue(service.robotsAllowsPath("User-agent: *\nDisallow:", "/articles/java"));
    }

    @Test
    void disallowsMatchingPrefix() {
        String robots = """
                User-agent: *
                Disallow: /admin/
                Disallow: /private
                """;
        assertFalse(service.robotsAllowsPath(robots, "/admin/users"));
        assertFalse(service.robotsAllowsPath(robots, "/private/page"));
        assertTrue(service.robotsAllowsPath(robots, "/public/page"));
    }

    @Test
    void longerAllowRuleOverridesShorterDisallow() {
        String robots = """
                User-agent: *
                Disallow: /docs/
                Allow: /docs/public/
                """;
        assertTrue(service.robotsAllowsPath(robots, "/docs/public/guide"));
        assertFalse(service.robotsAllowsPath(robots, "/docs/internal/guide"));
    }

    @Test
    void ignoresRulesForOtherUserAgents() {
        String robots = """
                User-agent: Googlebot
                Disallow: /

                User-agent: *
                Allow: /
                """;
        assertTrue(service.robotsAllowsPath(robots, "/anything"));
    }

    @Test
    void commentsAndBlankLinesAreIgnored() {
        String robots = """
                # comment line
                User-agent: *   # all bots
                Disallow: /secret # private area
                """;
        assertFalse(service.robotsAllowsPath(robots, "/secret/page"));
        assertTrue(service.robotsAllowsPath(robots, "/open"));
    }

    @Test
    void queryStringIsMatchedAgainstRules() {
        String robots = """
                User-agent: *
                Disallow: /search?q=
                """;
        assertFalse(service.robotsAllowsPath(robots, "/search?q=java"));
        assertTrue(service.robotsAllowsPath(robots, "/search?lang=en"));
    }
}
