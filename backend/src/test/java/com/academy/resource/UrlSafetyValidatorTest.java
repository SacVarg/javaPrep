package com.academy.resource;

import com.academy.common.ApiException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.*;

class UrlSafetyValidatorTest {

    private final UrlSafetyValidator validator = new UrlSafetyValidator();

    @ParameterizedTest
    @ValueSource(strings = {
            "",
            "   ",
            "not a url",
            "ftp://example.com/resource",
            "file:///etc/passwd",
            "javascript:alert(1)",
            "mailto:test@example.com",
            "http://user:password@example.com/",
            "https://example.com:8443/path",
            "http://localhost/",
            "http://localhost:8080/",
            "http://metadata.google.internal/computeMetadata/v1/",
            "http://169.254.169.254/latest/meta-data/",
            "http://127.0.0.1:80/",
            "http://10.0.0.5/internal",
            "http://172.16.0.1/",
            "http://192.168.1.1/",
            "http://100.64.0.1/",
            "http://0.0.0.0/",
            "http://[::1]/",
            "http://[fc00::1]/",
            "http://[fe80::1]/",
            "http://service.local/",
            "http://printer.internal/",
            "http://127.0.0.1./"
    })
    void rejectsUnsafeOrInvalidUrls(String url) {
        assertThrows(ApiException.class, () -> validator.validate(url));
    }

    @Test
    void rejectsOverlyLongUrls() {
        String url = "http://example.com/" + "a".repeat(900);
        assertThrows(ApiException.class, () -> validator.validate(url));
    }

    @Test
    void errorCodesExplainTheReason() {
        ApiException scheme = assertThrows(ApiException.class, () -> validator.validate("ftp://example.com"));
        assertEquals("INVALID_URL_SCHEME", scheme.getCode());

        ApiException creds = assertThrows(ApiException.class,
                () -> validator.validate("http://user:pass@example.com"));
        assertEquals("INVALID_URL", creds.getCode());

        ApiException port = assertThrows(ApiException.class,
                () -> validator.validate("https://example.com:9000"));
        assertEquals("INVALID_URL_PORT", port.getCode());

        ApiException localhost = assertThrows(ApiException.class,
                () -> validator.validate("http://localhost/"));
        assertEquals("BLOCKED_HOST", localhost.getCode());

        ApiException loopback = assertThrows(ApiException.class,
                () -> validator.validate("http://127.0.0.1/"));
        assertEquals("BLOCKED_ADDRESS", loopback.getCode());
    }

    @Test
    void assertSafeHostNormalizesTrailingDotAndBrackets() {
        assertThrows(ApiException.class, () -> validator.assertSafeHost("[::1]"));
        assertThrows(ApiException.class, () -> validator.assertSafeHost("LOCALHOST."));
        assertThrows(ApiException.class, () -> validator.assertSafeHost("foo.localhost"));
    }
}
