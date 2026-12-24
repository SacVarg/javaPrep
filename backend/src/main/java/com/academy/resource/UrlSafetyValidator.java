package com.academy.resource;

import com.academy.common.ApiException;
import org.springframework.stereotype.Component;

import java.net.InetAddress;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.UnknownHostException;
import java.util.List;
import java.util.Locale;

/**
 * SSRF guard for admin-triggered resource ingestion. Rejects non-HTTP schemes,
 * embedded credentials, non-standard ports, local hostnames and any hostname that
 * resolves to a private, loopback, link-local, multicast or otherwise reserved
 * address. Redirect targets are re-validated by the caller.
 */
@Component
public class UrlSafetyValidator {

    private static final List<String> BLOCKED_HOSTNAMES = List.of(
            "localhost", "localhost.localdomain", "metadata.google.internal", "metadata",
            "instance-data", "169.254.169.254", "host.docker.internal", "gateway.docker.internal");

    public URI validate(String rawUrl) {
        if (rawUrl == null || rawUrl.isBlank()) {
            throw ApiException.badRequest("INVALID_URL", "A URL is required");
        }
        String trimmed = rawUrl.trim();
        if (trimmed.length() > 900) {
            throw ApiException.badRequest("INVALID_URL", "URL is too long");
        }
        URI uri;
        try {
            uri = new URI(trimmed);
        } catch (URISyntaxException ex) {
            throw ApiException.badRequest("INVALID_URL", "The URL is not valid");
        }
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
        if (!scheme.equals("http") && !scheme.equals("https")) {
            throw ApiException.badRequest("INVALID_URL_SCHEME", "Only http:// and https:// URLs can be ingested");
        }
        if (uri.getHost() == null || uri.getHost().isBlank()) {
            throw ApiException.badRequest("INVALID_URL", "The URL is missing a hostname");
        }
        if (uri.getRawUserInfo() != null) {
            throw ApiException.badRequest("INVALID_URL", "URLs with embedded credentials are not allowed");
        }
        int port = uri.getPort();
        if (port != -1 && port != 80 && port != 443) {
            throw ApiException.badRequest("INVALID_URL_PORT", "Only default HTTP/HTTPS ports are allowed");
        }
        assertSafeHost(uri.getHost());
        return uri;
    }

    public void assertSafeHost(String host) {
        String normalized = host.toLowerCase(Locale.ROOT);
        if (normalized.startsWith("[") && normalized.endsWith("]")) {
            normalized = normalized.substring(1, normalized.length() - 1);
        }
        if (normalized.endsWith(".")) normalized = normalized.substring(0, normalized.length() - 1);
        if (BLOCKED_HOSTNAMES.contains(normalized) || normalized.endsWith(".local")
                || normalized.endsWith(".internal") || normalized.endsWith(".localhost")) {
            throw ApiException.badRequest("BLOCKED_HOST", "This hostname cannot be fetched by the server");
        }
        InetAddress[] addresses;
        try {
            addresses = InetAddress.getAllByName(normalized);
        } catch (UnknownHostException ex) {
            throw ApiException.badRequest("UNRESOLVABLE_HOST", "The hostname could not be resolved");
        }
        if (addresses.length == 0) {
            throw ApiException.badRequest("UNRESOLVABLE_HOST", "The hostname could not be resolved");
        }
        for (InetAddress address : addresses) {
            if (isUnsafeAddress(address)) {
                throw ApiException.badRequest("BLOCKED_ADDRESS",
                        "The hostname resolves to a private or reserved network address");
            }
        }
    }

    private boolean isUnsafeAddress(InetAddress address) {
        if (address.isAnyLocalAddress() || address.isLoopbackAddress() || address.isLinkLocalAddress()
                || address.isSiteLocalAddress() || address.isMulticastAddress()) {
            return true;
        }
        byte[] raw = address.getAddress();
        if (raw.length == 4) {
            int first = raw[0] & 0xff;
            int second = raw[1] & 0xff;
            if (first == 0 || first == 10 || first == 127) return true;
            if (first == 169 && second == 254) return true;
            if (first == 172 && second >= 16 && second <= 31) return true;
            if (first == 192 && second == 168) return true;
            if (first == 100 && second >= 64 && second <= 127) return true; // CGNAT
            if (first == 192 && second == 0 && (raw[2] & 0xff) == 0) return true;
            if (first >= 224) return true; // multicast + reserved
            return false;
        }
        if (raw.length == 16) {
            int first = raw[0] & 0xff;
            int second = raw[1] & 0xff;
            if ((first & 0xfe) == 0xfc) return true; // unique local fc00::/7
            if (first == 0xfe && (second & 0xc0) == 0x80) return true; // link-local fe80::/10
            if (first == 0xff) return true; // multicast
            // IPv4-mapped IPv6 (::ffff:a.b.c.d) -> validate the embedded IPv4 address
            boolean mapped = true;
            for (int i = 0; i < 10; i++) if (raw[i] != 0) mapped = false;
            if (mapped && (raw[10] & 0xff) == 0xff && (raw[11] & 0xff) == 0xff) {
                try {
                    byte[] v4 = new byte[]{raw[12], raw[13], raw[14], raw[15]};
                    return isUnsafeAddress(InetAddress.getByAddress(v4));
                } catch (UnknownHostException ignored) {
                    return true;
                }
            }
            // If every byte except the last four is zero, still reserve unless it is a mapped v4
            return false;
        }
        return true;
    }
}
