package com.academy.resource;

import com.academy.common.ApiException;
import com.academy.common.AuditService;
import com.academy.common.JsonUtils;
import com.academy.common.enums.ResourceSourceType;
import com.academy.configuration.AppProperties;
import com.academy.question.SubjectRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Ingests public learning resources on explicit admin request. Stores only
 * bibliographic metadata, attribution and a short summary - never the full page.
 * All outbound requests are SSRF-checked (every redirect hop is re-validated),
 * byte-limited, timeout-bounded and respect robots.txt for the specific path.
 */
@Slf4j
@Service
public class ResourceIngestionService {

    public record ResourceView(Long id, String url, String title, String publisher, String author,
                               String publicationDate, Instant retrievedAt, Long subjectId, String topicLabel,
                               String summary, ResourceSourceType sourceType, boolean verified, String attribution) {
    }

    public record JobView(Long id, String url, String status, String errorMessage, Integer httpStatus,
                          String contentType, String title, String summary, Long resourceId, Long requestedBy,
                          Instant createdAt, Instant startedAt, Instant completedAt) {
    }

    public record IngestResult(Long jobId, String status, boolean duplicate, ResourceView resource, String message) {
    }

    private static final Set<String> ALLOWED_CONTENT_TYPES = Set.of("text/html", "application/xhtml+xml", "text/plain");
    private static final int MAX_REDIRECTS = 3;
    private static final int MAX_FETCH_BYTES = 524_288;
    private static final int MAX_ROBOTS_BYTES = 65_536;
    private static final int INGEST_PER_MINUTE = 10;

    private static final Pattern TITLE = Pattern.compile("(?is)<title[^>]*>(.*?)</title>");
    private static final Pattern META = Pattern.compile("(?is)<meta\\s+([^>]*?)/?>");
    private static final Pattern ATTR = Pattern.compile("(?is)([a-zA-Z_:][-a-zA-Z0-9_:.]*)\\s*=\\s*(\"([^\"]*)\"|'([^']*)'|([^\\s\"'>]+))");
    private static final Pattern PARAGRAPH = Pattern.compile("(?is)<p[^>]*>(.*?)</p>");
    private static final Pattern TAG = Pattern.compile("(?s)<[^>]+>");
    private static final Pattern SCRIPT_STYLE = Pattern.compile("(?is)<(script|style|noscript|svg)[^>]*>.*?</\\1>");
    private static final Pattern LINK = Pattern.compile("(?is)<link\\s+([^>]*?)/?>");

    private final AppProperties properties;
    private final UrlSafetyValidator safetyValidator;
    private final LearningResourceRepository resourceRepository;
    private final ResourceIngestionJobRepository jobRepository;
    private final SubjectRepository subjectRepository;
    private final JsonUtils json;
    private final AuditService auditService;
    private final HttpClient httpClient;
    private final Map<Long, Deque<Long>> ingestWindows = new ConcurrentHashMap<>();

    public ResourceIngestionService(AppProperties properties, UrlSafetyValidator safetyValidator,
                                    LearningResourceRepository resourceRepository,
                                    ResourceIngestionJobRepository jobRepository,
                                    SubjectRepository subjectRepository, JsonUtils json,
                                    AuditService auditService) {
        this.properties = properties;
        this.safetyValidator = safetyValidator;
        this.resourceRepository = resourceRepository;
        this.jobRepository = jobRepository;
        this.subjectRepository = subjectRepository;
        this.json = json;
        this.auditService = auditService;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(Math.max(2, properties.getIngestion().getConnectTimeoutSeconds())))
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
    }

    @Transactional(readOnly = true)
    public List<ResourceView> listResources(Long subjectId, String sourceType, String search) {
        String needle = search == null ? "" : search.trim().toLowerCase(Locale.ROOT);
        ResourceSourceType type = null;
        if (sourceType != null && !sourceType.isBlank()) {
            try {
                type = ResourceSourceType.valueOf(sourceType.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException ex) {
                throw ApiException.badRequest("INVALID_SOURCE_TYPE", "Unknown resource source type");
            }
        }
        ResourceSourceType desiredType = type;
        return resourceRepository.findAllByOrderByCreatedAtDesc().stream()
                .filter(r -> subjectId == null || subjectId.equals(r.getSubjectId()))
                .filter(r -> desiredType == null || r.getSourceType() == desiredType)
                .filter(r -> needle.isEmpty() || contains(r.getTitle(), needle) || contains(r.getPublisher(), needle)
                        || contains(r.getSummary(), needle) || contains(r.getTopicLabel(), needle)
                        || contains(r.getAuthor(), needle))
                .map(this::toView)
                .toList();
    }

    @Transactional(readOnly = true)
    public ResourceView getResource(Long id) {
        return toView(resourceRepository.findById(id).orElseThrow(() -> ApiException.notFound("Resource")));
    }

    @Transactional(readOnly = true)
    public List<JobView> recentJobs() {
        return jobRepository.findTop50ByOrderByCreatedAtDesc().stream().map(this::toJobView).toList();
    }

    @Transactional
    public ResourceView createManual(Long adminId, String url, String title, String publisher, String author,
                                     String publicationDate, Long subjectId, String topicLabel, String summary,
                                     String attribution, String sourceType) {
        URI uri = safetyValidator.validate(url);
        String normalized = normalizeUrl(uri);
        if (resourceRepository.existsByUrl(normalized)) {
            throw ApiException.conflict("DUPLICATE_RESOURCE", "A resource with this URL already exists");
        }
        if (title == null || title.isBlank() || title.length() > 300) {
            throw ApiException.badRequest("INVALID_TITLE", "Title is required and must be at most 300 characters");
        }
        if (summary == null || summary.isBlank()) {
            throw ApiException.badRequest("INVALID_SUMMARY", "A short original summary is required");
        }
        if (subjectId != null && !subjectRepository.existsById(subjectId)) {
            throw ApiException.badRequest("INVALID_SUBJECT", "Subject does not exist");
        }
        LearningResource resource = new LearningResource();
        resource.setUrl(normalized);
        resource.setTitle(title.trim());
        resource.setPublisher(trimToLength(publisher, 160));
        resource.setAuthor(trimToLength(author, 160));
        resource.setPublicationDate(trimToLength(publicationDate, 60));
        resource.setSubjectId(subjectId);
        resource.setTopicLabel(trimToLength(topicLabel, 140));
        resource.setSummary(trimToLength(summary.trim(),
                Math.max(properties.getIngestion().getMaxSummaryChars(), 200) * 2));
        resource.setSourceType(parseSourceType(sourceType));
        resource.setVerified(true);
        resource.setAttribution(trimToLength(attribution == null ? publisher : attribution, 1000));
        resource.setCreatedBy(adminId);
        resource = resourceRepository.save(resource);
        auditService.record(adminId, "RESOURCE_CREATED", "RESOURCE", resource.getId(), normalized);
        return toView(resource);
    }

    public IngestResult ingestUrl(Long adminId, String rawUrl, Long subjectId, String topicLabel,
                                  String sourceType, String publisher) {
        enforceRateLimit(adminId);
        URI initial = safetyValidator.validate(rawUrl);
        String normalized = normalizeUrl(initial);
        if (subjectId != null && !subjectRepository.existsById(subjectId)) {
            throw ApiException.badRequest("INVALID_SUBJECT", "Subject does not exist");
        }
        Optional<LearningResource> existing = resourceRepository.findByUrl(normalized);
        if (existing.isPresent()) {
            ResourceIngestionJob duplicateJob = new ResourceIngestionJob();
            duplicateJob.setUrl(normalized);
            duplicateJob.setStatus("DUPLICATE");
            duplicateJob.setResourceId(existing.get().getId());
            duplicateJob.setTitle(existing.get().getTitle());
            duplicateJob.setRequestedBy(adminId);
            duplicateJob.setStartedAt(Instant.now());
            duplicateJob.setCompletedAt(Instant.now());
            duplicateJob = jobRepository.save(duplicateJob);
            return new IngestResult(duplicateJob.getId(), "DUPLICATE", true, toView(existing.get()),
                    "This URL is already in the resource library.");
        }

        ResourceIngestionJob job = new ResourceIngestionJob();
        job.setUrl(normalized);
        job.setStatus("RUNNING");
        job.setRequestedBy(adminId);
        job.setStartedAt(Instant.now());
        job = jobRepository.save(job);

        try {
            FetchResult page = fetchWithRedirects(initial, false);
            job.setHttpStatus(page.status());
            job.setContentType(page.contentType());
            if (page.status() < 200 || page.status() >= 300) {
                throw new ApiException(HttpStatus.BAD_GATEWAY, "FETCH_FAILED",
                        "The page returned HTTP " + page.status() + " and was not ingested");
            }
            if (!page.contentType().isEmpty() && !isAllowedContentType(page.contentType())) {
                throw ApiException.badRequest("UNSUPPORTED_CONTENT_TYPE",
                        "Only HTML or plain text pages can be ingested (got " + page.contentType() + ")");
            }
            if (!robotsAllows(page.finalUri())) {
                throw ApiException.badRequest("ROBOTS_DISALLOWED",
                        "The site's robots.txt disallows fetching this path");
            }
            String body = new String(page.body(), page.charset());
            ExtractedMeta meta = extractMeta(body, page.contentType());
            String title = meta.title == null || meta.title.isBlank()
                    ? page.finalUri().getHost() + " resource" : meta.title;
            int maxSummary = Math.max(120, properties.getIngestion().getMaxSummaryChars());
            String summary = meta.description == null || meta.description.isBlank()
                    ? "No meta description was found on the page. Review the source directly before relying on it."
                    : meta.description;
            summary = trimToLength(summary.replaceAll("\\s+", " ").trim(), maxSummary);

            if (resourceRepository.existsByUrl(normalized)) {
                throw ApiException.conflict("DUPLICATE_RESOURCE", "This URL was ingested concurrently");
            }
            LearningResource resource = new LearningResource();
            resource.setUrl(normalized);
            resource.setTitle(trimToLength(title, 300));
            resource.setPublisher(trimToLength(publisher == null || publisher.isBlank() ? meta.siteName : publisher, 160));
            resource.setAuthor(trimToLength(meta.author, 160));
            resource.setPublicationDate(trimToLength(meta.publishedTime, 60));
            resource.setSubjectId(subjectId);
            resource.setTopicLabel(trimToLength(topicLabel, 140));
            resource.setSummary(summary);
            resource.setSourceType(parseSourceType(sourceType));
            resource.setVerified(true);
            resource.setAttribution("Source: " + title + " (" + page.finalUri() + "). Only metadata and a short summary are stored; follow the link for the full content.");
            resource.setCreatedBy(adminId);
            resource = resourceRepository.save(resource);

            job.setResourceId(resource.getId());
            job.setTitle(resource.getTitle());
            job.setSummary(summary);
            job.setStatus("COMPLETED");
            job.setCompletedAt(Instant.now());
            jobRepository.save(job);
            auditService.record(adminId, "RESOURCE_INGESTED", "RESOURCE", resource.getId(), page.finalUri().toString());
            return new IngestResult(job.getId(), "COMPLETED", false, toView(resource),
                    "Resource metadata and summary were saved.");
        } catch (ApiException ex) {
            failJob(job, ex.getMessage());
            throw ex;
        } catch (Exception ex) {
            log.warn("Resource ingestion failed for {}: {}", normalized, ex.toString());
            failJob(job, "Unexpected ingestion failure");
            throw new ApiException(HttpStatus.BAD_GATEWAY, "INGESTION_FAILED",
                    "The page could not be ingested. Check the URL and try again later.");
        }
    }

    private void failJob(ResourceIngestionJob job, String message) {
        job.setStatus("FAILED");
        job.setErrorMessage(trimToLength(message, 800));
        job.setCompletedAt(Instant.now());
        jobRepository.save(job);
    }

    private record FetchResult(URI finalUri, int status, String contentType, byte[] body, Charset charset) {
    }

    private FetchResult fetchWithRedirects(URI start, boolean robots) {
        URI current = start;
        int redirects = 0;
        while (true) {
            safetyValidator.assertSafeHost(current.getHost());
            HttpRequest request = HttpRequest.newBuilder(current)
                    .timeout(Duration.ofSeconds(Math.max(2, properties.getIngestion().getRequestTimeoutSeconds())))
                    .header("User-Agent", "BackendInterviewAcademyBot/1.0 (+curated educational resource metadata; admin-triggered)")
                    .header("Accept", "text/html,application/xhtml+xml,text/plain;q=0.9,*/*;q=0.1")
                    .GET()
                    .build();
            try {
                HttpResponse<InputStream> response = httpClient.send(request, HttpResponse.BodyHandlers.ofInputStream());
                int status = response.statusCode();
                String location = response.headers().firstValue("Location").orElse(null);
                String contentType = response.headers().firstValue("Content-Type").orElse("");
                if (status >= 300 && status < 400 && location != null) {
                    try (InputStream ignored = response.body()) {
                        // discard redirect body
                    }
                    if (robots) {
                        return new FetchResult(current, status, contentType, new byte[0], StandardCharsets.UTF_8);
                    }
                    if (++redirects > MAX_REDIRECTS) {
                        throw new ApiException(HttpStatus.BAD_GATEWAY, "TOO_MANY_REDIRECTS",
                                "The URL redirected more than " + MAX_REDIRECTS + " times");
                    }
                    URI next;
                    try {
                        next = current.resolve(location.trim());
                    } catch (IllegalArgumentException ex) {
                        throw new ApiException(HttpStatus.BAD_GATEWAY, "INVALID_REDIRECT", "Invalid redirect target");
                    }
                    if (next.getScheme() == null || !(next.getScheme().equalsIgnoreCase("http")
                            || next.getScheme().equalsIgnoreCase("https"))) {
                        throw new ApiException(HttpStatus.BAD_REQUEST, "BLOCKED_REDIRECT",
                                "Redirects to non-HTTP schemes are blocked");
                    }
                    if (next.getRawUserInfo() != null || (next.getPort() != -1 && next.getPort() != 80 && next.getPort() != 443)) {
                        throw new ApiException(HttpStatus.BAD_REQUEST, "BLOCKED_REDIRECT",
                                "The redirect target uses a disallowed authority");
                    }
                    safetyValidator.assertSafeHost(next.getHost());
                    current = next;
                    continue;
                }
                int limit = robots ? MAX_ROBOTS_BYTES : Math.min(MAX_FETCH_BYTES, Math.max(1024, properties.getIngestion().getMaxBytes()));
                byte[] body;
                try (InputStream stream = response.body()) {
                    body = readLimited(stream, limit);
                }
                return new FetchResult(current, status, contentType, body, charsetFrom(contentType));
            } catch (ApiException ex) {
                throw ex;
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                throw new ApiException(HttpStatus.BAD_GATEWAY, "FETCH_FAILED", "The fetch was interrupted");
            } catch (Exception ex) {
                throw new ApiException(HttpStatus.BAD_GATEWAY, "FETCH_FAILED",
                        "The page could not be fetched (" + ex.getClass().getSimpleName() + ")");
            }
        }
    }

    private boolean robotsAllows(URI target) {
        URI robotsUri = URI.create(target.getScheme() + "://" + target.getHost()
                + (target.getPort() == -1 ? "" : ":" + target.getPort()) + "/robots.txt");
        try {
            FetchResult result = fetchWithRedirects(robotsUri, true);
            if (result.status() < 200 || result.status() >= 300) return true;
            String text = new String(result.body(), StandardCharsets.UTF_8);
            String path = target.getRawPath() == null || target.getRawPath().isEmpty() ? "/" : target.getRawPath();
            if (target.getRawQuery() != null) path += "?" + target.getRawQuery();
            return robotsAllowsPath(text, path);
        } catch (Exception ex) {
            return true;
        }
    }

    boolean robotsAllowsPath(String robotsTxt, String path) {
        boolean applies = false;
        boolean inRules = false;
        boolean sawAgent = false;
        int bestLength = -1;
        boolean bestAllowed = true;
        for (String rawLine : robotsTxt.split("\\r?\\n")) {
            String line = rawLine.trim();
            int hash = line.indexOf('#');
            if (hash >= 0) line = line.substring(0, hash).trim();
            if (line.isEmpty()) continue;
            int colon = line.indexOf(':');
            if (colon <= 0) continue;
            String key = line.substring(0, colon).trim().toLowerCase(Locale.ROOT);
            String value = line.substring(colon + 1).trim();
            if (key.equals("user-agent")) {
                if (inRules) {
                    applies = false;
                    inRules = false;
                }
                sawAgent = true;
                if (value.equals("*")) {
                    applies = true;
                    inRules = true;
                } else {
                    applies = false;
                }
            } else if (key.equals("disallow") || key.equals("allow")) {
                if (!sawAgent) continue;
                if (!applies) {
                    if (!key.equals("user-agent")) inRules = true;
                    continue;
                }
                inRules = true;
                if (value.isEmpty()) continue;
                if (path.startsWith(value) && value.length() >= bestLength) {
                    if (value.length() > bestLength || key.equals("allow")) {
                        bestLength = value.length();
                        bestAllowed = key.equals("allow");
                    }
                }
            } else {
                if (sawAgent) inRules = true;
            }
        }
        return bestAllowed;
    }

    private byte[] readLimited(InputStream stream, int limit) throws java.io.IOException {
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int total = 0;
        int read;
        while ((read = stream.read(buffer)) != -1) {
            total += read;
            if (total > limit) {
                throw new ApiException(HttpStatus.PAYLOAD_TOO_LARGE, "RESPONSE_TOO_LARGE",
                        "The page exceeds the ingestion size limit (" + limit + " bytes)");
            }
            out.write(buffer, 0, read);
        }
        return out.toByteArray();
    }

    private record ExtractedMeta(String title, String description, String siteName, String author, String publishedTime) {
    }

    private ExtractedMeta extractMeta(String html, String contentType) {
        String clean = SCRIPT_STYLE.matcher(html).replaceAll(" ");
        String title = null;
        String description = null;
        String siteName = null;
        String author = null;
        String published = null;

        Matcher tm = TITLE.matcher(clean);
        if (tm.find()) {
            title = decodeEntities(TAG.matcher(tm.group(1)).replaceAll(" ")).replaceAll("\\s+", " ").trim();
        }
        String ogTitle = null;
        String ogDescription = null;
        String metaDescription = null;

        Matcher mm = META.matcher(clean);
        while (mm.find()) {
            Map<String, String> attrs = parseAttributes(mm.group(1));
            String name = lower(attrs.get("name") != null ? attrs.get("name") : attrs.get("property"));
            String content = decodeEntities(attrs.get("content") == null ? "" : attrs.get("content"))
                    .replaceAll("\\s+", " ").trim();
            if (content.isEmpty()) continue;
            switch (name) {
                case "description" -> metaDescription = content;
                case "og:description" -> ogDescription = content;
                case "og:title" -> ogTitle = content;
                case "og:site_name" -> siteName = content;
                case "author" -> author = content;
                case "article:published_time", "date", "datepublished", "og:updated_time" -> published = content;
                default -> {
                }
            }
        }
        if (title == null || title.isBlank()) title = ogTitle;
        if (title == null || title.isBlank()) title = firstHeadingOrParagraph(clean);
        description = describe(metaDescription, ogDescription, firstParagraph(clean));
        return new ExtractedMeta(cleanText(title, 280), description, cleanText(siteName, 140),
                cleanText(author, 140), cleanText(published, 50));
    }

    private String describe(String metaDescription, String ogDescription, String paragraph) {
        if (metaDescription != null && metaDescription.length() >= 20) return metaDescription;
        if (ogDescription != null && ogDescription.length() >= 20) return ogDescription;
        if (metaDescription != null && !metaDescription.isBlank()) return metaDescription;
        if (ogDescription != null && !ogDescription.isBlank()) return ogDescription;
        return paragraph;
    }

    private String firstHeadingOrParagraph(String html) {
        String paragraph = firstParagraph(html);
        if (paragraph != null && !paragraph.isBlank()) return paragraph;
        return null;
    }

    private String firstParagraph(String html) {
        Matcher pm = PARAGRAPH.matcher(html);
        int count = 0;
        while (pm.find() && count < 8) {
            String text = decodeEntities(TAG.matcher(pm.group(1)).replaceAll(" ")).replaceAll("\\s+", " ").trim();
            count++;
            if (text.length() >= 40) return text;
        }
        return null;
    }

    private Map<String, String> parseAttributes(String raw) {
        Map<String, String> attrs = new LinkedHashMap<>();
        Matcher m = ATTR.matcher(raw);
        while (m.find()) {
            String value = m.group(3) != null ? m.group(3) : m.group(4) != null ? m.group(4) : m.group(5);
            attrs.put(m.group(1).toLowerCase(Locale.ROOT), value == null ? "" : value);
        }
        return attrs;
    }

    private String cleanText(String value, int max) {
        if (value == null) return null;
        String cleaned = value.replaceAll("\\s+", " ").trim();
        if (cleaned.isEmpty()) return null;
        return cleaned.length() <= max ? cleaned : cleaned.substring(0, max - 1) + "…";
    }

    private String decodeEntities(String text) {
        if (text == null) return "";
        String result = text
                .replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">")
                .replace("&quot;", "\"").replace("&#39;", "'").replace("&apos;", "'")
                .replace("&nbsp;", " ").replace("&mdash;", "—").replace("&ndash;", "–")
                .replace("&hellip;", "…").replace("&rsquo;", "’").replace("&lsquo;", "‘")
                .replace("&ldquo;", "“").replace("&rdquo;", "”");
        Matcher numeric = Pattern.compile("&#(x?)([0-9a-fA-F]+);").matcher(result);
        StringBuilder sb = new StringBuilder();
        while (numeric.find()) {
            try {
                int code = Integer.parseInt(numeric.group(2), numeric.group(1).isEmpty() ? 10 : 16);
                if (code > 0 && code < 0x110000 && !(code >= 0xD800 && code <= 0xDFFF)) {
                    numeric.appendReplacement(sb, Matcher.quoteReplacement(new String(Character.toChars(code))));
                } else {
                    numeric.appendReplacement(sb, "");
                }
            } catch (NumberFormatException ex) {
                numeric.appendReplacement(sb, "");
            }
        }
        numeric.appendTail(sb);
        return sb.toString();
    }

    private boolean isAllowedContentType(String contentType) {
        String base = contentType.split(";")[0].trim().toLowerCase(Locale.ROOT);
        return ALLOWED_CONTENT_TYPES.contains(base);
    }

    private Charset charsetFrom(String contentType) {
        if (contentType == null) return StandardCharsets.UTF_8;
        for (String part : contentType.split(";")) {
            String trimmed = part.trim();
            if (trimmed.toLowerCase(Locale.ROOT).startsWith("charset=")) {
                String name = trimmed.substring("charset=".length()).trim().replace("\"", "");
                try {
                    return Charset.forName(name);
                } catch (Exception ignored) {
                    return StandardCharsets.UTF_8;
                }
            }
        }
        return StandardCharsets.UTF_8;
    }

    private void enforceRateLimit(Long adminId) {
        long now = System.currentTimeMillis();
        Deque<Long> window = ingestWindows.computeIfAbsent(adminId, k -> new ArrayDeque<>());
        synchronized (window) {
            while (!window.isEmpty() && now - window.peekFirst() > 60_000L) window.pollFirst();
            if (window.size() >= INGEST_PER_MINUTE) {
                throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "INGESTION_RATE_LIMITED",
                        "Too many ingestion requests. Wait a minute before trying again.");
            }
            window.addLast(now);
        }
    }

    private String normalizeUrl(URI uri) {
        String scheme = uri.getScheme().toLowerCase(Locale.ROOT);
        String host = uri.getHost().toLowerCase(Locale.ROOT);
        int port = uri.getPort();
        StringBuilder sb = new StringBuilder(scheme).append("://").append(host);
        if (port != -1 && !(scheme.equals("http") && port == 80) && !(scheme.equals("https") && port == 443)) {
            sb.append(':').append(port);
        }
        String path = uri.getRawPath() == null || uri.getRawPath().isEmpty() ? "/" : uri.getRawPath();
        sb.append(path);
        if (uri.getRawQuery() != null) sb.append('?').append(uri.getRawQuery());
        return sb.toString();
    }

    private ResourceSourceType parseSourceType(String value) {
        if (value == null || value.isBlank()) return ResourceSourceType.EDUCATIONAL;
        try {
            return ResourceSourceType.valueOf(value.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw ApiException.badRequest("INVALID_SOURCE_TYPE",
                    "sourceType must be one of OFFICIAL, EDUCATIONAL, COMMUNITY, INGESTED");
        }
    }

    private ResourceView toView(LearningResource r) {
        return new ResourceView(r.getId(), r.getUrl(), r.getTitle(), r.getPublisher(), r.getAuthor(),
                r.getPublicationDate(), r.getRetrievedAt(), r.getSubjectId(), r.getTopicLabel(), r.getSummary(),
                r.getSourceType(), r.isVerified(), r.getAttribution());
    }

    private JobView toJobView(ResourceIngestionJob j) {
        return new JobView(j.getId(), j.getUrl(), j.getStatus(), j.getErrorMessage(), j.getHttpStatus(),
                j.getContentType(), j.getTitle(), j.getSummary(), j.getResourceId(), j.getRequestedBy(),
                j.getCreatedAt(), j.getStartedAt(), j.getCompletedAt());
    }

    private boolean contains(String text, String needle) {
        return text != null && text.toLowerCase(Locale.ROOT).contains(needle);
    }

    private String lower(String value) {
        return value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
    }

    private String trimToLength(String value, int max) {
        if (value == null) return null;
        String trimmed = value.trim();
        return trimmed.length() <= max ? trimmed : trimmed.substring(0, Math.max(0, max - 1)) + "…";
    }
}
