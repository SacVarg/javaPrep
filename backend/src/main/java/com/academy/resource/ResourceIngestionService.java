package com.academy.resource;

import com.academy.common.ApiException;
import com.academy.common.AuditService;
import com.academy.configuration.AppProperties;
import com.academy.question.AdminQuestionDtos.AdminQuestionSummary;
import com.academy.question.AdminQuestionService;
import com.academy.question.Question;
import com.academy.question.QuestionRepository;
import com.academy.question.Subject;
import com.academy.question.SubjectRepository;
import lombok.extern.slf4j.Slf4j;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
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

/**
 * End-to-end admin resource ingestion:
 * fetch (SSRF-safe, robots-aware, size/time bounded) -> extract readable content and
 * metadata -> classify subject/topic -> save a DRAFT resource with a limited excerpt ->
 * optionally generate DRAFT questions via AI -> admin review/edit/publish or delete.
 * Never claims success unless data was persisted, and never fakes AI generation.
 */
@Slf4j
@Service
public class ResourceIngestionService {

    public record ResourceView(Long id, String url, String title, String publisher, String author,
                               String publicationDate, Instant retrievedAt, Long subjectId, String topicLabel,
                               String summary, com.academy.common.enums.ResourceSourceType sourceType,
                               boolean verified, String attribution, String publicationStatus) {
    }

    public record AdminResourceView(Long id, String url, String title, String publisher, String author,
                                    String publicationDate, Instant retrievedAt, Long subjectId, String subjectTitle,
                                    String topicLabel, String summary,
                                    com.academy.common.enums.ResourceSourceType sourceType, boolean verified,
                                    String attribution, String publicationStatus, String extractedContent,
                                    Long ingestionJobId, Long createdBy, Instant createdAt) {
    }

    public record JobView(Long id, String url, String status, String errorMessage, Integer httpStatus,
                          String contentType, String title, String summary, Long resourceId, Long requestedBy,
                          Instant createdAt, Instant startedAt, Instant completedAt,
                          Long subjectId, String subjectSlug, String subjectTitle, String topicLabel,
                          String generationStatus, String generationMessage, int questionCount,
                          String resourceTitle, String resourceUrl, String resourcePublicationStatus,
                          boolean hasExtractedContent, Instant updatedAt, Instant approvedAt) {
    }

    public record IngestResult(Long jobId, String status, boolean duplicate, ResourceView resource, String message,
                               String generationStatus, String generationMessage, int questionCount,
                               String subjectSlug, String topicLabel) {
    }

    public record JobDetail(JobView job, AdminResourceView resource, List<AdminQuestionSummary> questions) {
    }

    public record PublishResult(String message, JobView job, AdminResourceView resource, int publishedQuestions) {
    }

    public record UpdateResourceRequest(String title, String publisher, String author, String publicationDate,
                                        Long subjectId, String topicLabel, String summary, String extractedContent,
                                        String attribution, String sourceType) {
    }

    private static final Set<String> ALLOWED_CONTENT_TYPES = Set.of("text/html", "application/xhtml+xml", "text/plain");
    private static final int MAX_REDIRECTS = 3;
    private static final int MAX_FETCH_BYTES = 2_000_000;
    private static final int MAX_ROBOTS_BYTES = 65_536;
    private static final int INGEST_PER_MINUTE = 10;

    private static final String READER_PROXY_SUFFIX = ".translate.goog";

    private final AppProperties properties;
    private final UrlSafetyValidator safetyValidator;
    private final LearningResourceRepository resourceRepository;
    private final ResourceIngestionJobRepository jobRepository;
    private final SubjectRepository subjectRepository;
    private final IngestionClassifier classifier;
    private final InterviewQaExtractor qaExtractor;
    private final GeneratedQuestionWriter questionWriter;
    private final QuestionRepository questionRepository;
    private final AdminQuestionService adminQuestionService;
    private final AuditService auditService;
    private final HttpClient httpClient;
    private final Map<Long, Deque<Long>> ingestWindows = new ConcurrentHashMap<>();

    public ResourceIngestionService(AppProperties properties, UrlSafetyValidator safetyValidator,
                                    LearningResourceRepository resourceRepository,
                                    ResourceIngestionJobRepository jobRepository,
                                    SubjectRepository subjectRepository,
                                    IngestionClassifier classifier, InterviewQaExtractor qaExtractor,
                                    GeneratedQuestionWriter questionWriter,
                                    QuestionRepository questionRepository, AdminQuestionService adminQuestionService,
                                    AuditService auditService) {
        this.properties = properties;
        this.safetyValidator = safetyValidator;
        this.resourceRepository = resourceRepository;
        this.jobRepository = jobRepository;
        this.subjectRepository = subjectRepository;
        this.classifier = classifier;
        this.qaExtractor = qaExtractor;
        this.questionWriter = questionWriter;
        this.questionRepository = questionRepository;
        this.adminQuestionService = adminQuestionService;
        this.auditService = auditService;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(Math.max(2, properties.getIngestion().getConnectTimeoutSeconds())))
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
    }

    // ------------------------------------------------------------------
    // Public learning-resource APIs
    // ------------------------------------------------------------------

    @Transactional(readOnly = true)
    public List<ResourceView> listResources(Long subjectId, String sourceType, String search) {
        String needle = search == null ? "" : search.trim().toLowerCase(Locale.ROOT);
        com.academy.common.enums.ResourceSourceType type = null;
        if (sourceType != null && !sourceType.isBlank()) {
            try {
                type = com.academy.common.enums.ResourceSourceType.valueOf(sourceType.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException ex) {
                throw ApiException.badRequest("INVALID_SOURCE_TYPE", "Unknown resource source type");
            }
        }
        com.academy.common.enums.ResourceSourceType desiredType = type;
        return resourceRepository.findByPublicationStatusOrderByCreatedAtDesc("PUBLISHED").stream()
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
        LearningResource resource = requireResource(id);
        if (!"PUBLISHED".equals(resource.getPublicationStatus())) {
            throw ApiException.notFound("Resource");
        }
        return toView(resource);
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
        resource.setPublicationStatus("PUBLISHED");
        resource = resourceRepository.save(resource);
        auditService.record(adminId, "RESOURCE_CREATED", "RESOURCE", resource.getId(), normalized);
        return toView(resource);
    }

    // ------------------------------------------------------------------
    // Admin ingestion lifecycle
    // ------------------------------------------------------------------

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
            LearningResource resource = existing.get();
            int questionCount = (int) questionRepository.findBySourceResourceId(resource.getId()).stream()
                    .filter(q -> !q.isArchived()).count();
            ResourceIngestionJob duplicate = new ResourceIngestionJob();
            Instant now = Instant.now();
            duplicate.setUrl(normalized);
            duplicate.setStatus("DUPLICATE");
            duplicate.setResourceId(resource.getId());
            duplicate.setTitle(resource.getTitle());
            duplicate.setSummary(resource.getSummary());
            duplicate.setSubjectId(resource.getSubjectId());
            duplicate.setTopicLabel(resource.getTopicLabel());
            duplicate.setRequestedBy(adminId);
            duplicate.setStartedAt(now);
            duplicate.setCompletedAt(now);
            duplicate.setGenerationStatus("SKIPPED");
            duplicate.setGenerationMessage("Already imported; no new content was fetched and no questions were extracted.");
            duplicate.setQuestionCount(questionCount);
            duplicate = jobRepository.save(duplicate);
            String message = "This URL is already imported as a " + resource.getPublicationStatus().toLowerCase(Locale.ROOT)
                    + " resource. No new content was fetched or questions extracted; open the existing import to review or publish it.";
            return new IngestResult(duplicate.getId(), "DUPLICATE", true, toView(resource), message,
                    "SKIPPED", duplicate.getGenerationMessage(), questionCount,
                    subjectSlug(resource.getSubjectId()), resource.getTopicLabel());
        }

        ResourceIngestionJob job = new ResourceIngestionJob();
        job.setUrl(normalized);
        job.setStatus("RUNNING");
        job.setRequestedBy(adminId);
        job.setStartedAt(Instant.now());
        job.setGenerationStatus("NOT_STARTED");
        job = jobRepository.save(job);
        return processExistingJob(job, initial, normalized, subjectId, topicLabel, sourceType, publisher);
    }

    private IngestResult processExistingJob(ResourceIngestionJob job, URI initial, String normalized,
                                            Long subjectId, String topicLabel, String sourceType, String publisher) {
        try {
            if (!robotsAllows(initial)) {
                throw ApiException.badRequest("ROBOTS_DISALLOWED",
                        "The site's robots.txt disallows fetching this path");
            }
            FetchAttempt attempt = fetchForIngestion(initial);
            FetchResult page = attempt.page();
            job.setHttpStatus(page.status());
            job.setContentType(trimToLength(page.contentType(), 160));
            if (page.status() < 200 || page.status() >= 300) {
                throw new ApiException(HttpStatus.BAD_GATEWAY, "FETCH_FAILED",
                        "The page returned HTTP " + page.status()
                                + (attempt.fallbackAttempted()
                                ? " directly and could not be retrieved through the alternate reader fallback either" : "")
                                + "; nothing was ingested");
            }
            if (!page.contentType().isEmpty() && !isAllowedContentType(page.contentType())) {
                throw ApiException.badRequest("UNSUPPORTED_CONTENT_TYPE",
                        "Only HTML or plain text pages can be ingested (got " + page.contentType() + ")");
            }
            if (!page.finalUri().equals(initial) && !robotsAllows(page.finalUri())) {
                throw ApiException.badRequest("ROBOTS_DISALLOWED",
                        "The site's robots.txt disallows fetching the final redirected path");
            }
            String body = new String(page.body(), page.charset());
            ExtractedPage extracted = extractPage(body, page.contentType(), page.finalUri());
            List<InterviewQaExtractor.ExtractedQa> qaPairs = qaExtractor.extract(body, page.contentType(), page.finalUri());
            boolean fallbackCheckedForExtraction = false;
            if (qaPairs.isEmpty() && !"READER_FALLBACK".equals(page.via())) {
                fallbackCheckedForExtraction = true;
                FetchResult fallback = fetchViaReaderFallback(page.finalUri());
                if (fallback != null) {
                    String fallbackBody = new String(fallback.body(), fallback.charset());
                    ExtractedPage fallbackExtracted = extractPage(fallbackBody, fallback.contentType(), fallback.finalUri());
                    List<InterviewQaExtractor.ExtractedQa> fallbackQa =
                            qaExtractor.extract(fallbackBody, fallback.contentType(), fallback.finalUri());
                    if (!fallbackQa.isEmpty()) {
                        page = fallback;
                        body = fallbackBody;
                        extracted = fallbackExtracted;
                        qaPairs = fallbackQa;
                        job.setHttpStatus(page.status());
                        job.setContentType(trimToLength(page.contentType(), 160));
                    }
                }
            }
            if (qaPairs.isEmpty()) {
                String fallbackNote = fallbackCheckedForExtraction || attempt.fallbackAttempted()
                        ? " An alternate reader fallback was also checked." : "";
                String failure = extracted.text == null || extracted.text.isBlank()
                        ? "The page was fetched (HTTP " + page.status() + "), but no readable content or question-and-answer pairs could be extracted. It may require JavaScript or login; nothing was imported." + fallbackNote
                        : "The page was fetched (HTTP " + page.status() + "), but no existing question-and-answer pairs could be extracted from its layout. It may render questions with JavaScript or use an unsupported format; nothing was imported." + fallbackNote;
                job.setGenerationStatus("FAILED");
                job.setGenerationMessage(failure);
                job.setQuestionCount(0);
                job = jobRepository.save(job);
                throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "QA_EXTRACTION_FAILED", failure);
            }
            String title = extracted.title == null || extracted.title.isBlank()
                    ? fallbackTitle(page.finalUri()) : extracted.title;
            String description = extracted.description == null || extracted.description.isBlank()
                    ? null : extracted.description.replaceAll("\\s+", " ").trim();
            int maxSummary = Math.max(120, properties.getIngestion().getMaxSummaryChars());
            int maxContent = Math.max(2000, properties.getIngestion().getMaxContentChars());
            String summary = buildSummary(description, extracted.text, maxSummary);
            String excerpt = limitText(extracted.text == null || extracted.text.isBlank() ? summary : extracted.text,
                    maxContent);
            if (excerpt == null || excerpt.isBlank()) excerpt = summary;

            IngestionClassifier.Classification classification = classifier.classify(
                    title, excerpt, normalized, subjectId, topicLabel);

            if (resourceRepository.existsByUrl(normalized)) {
                throw ApiException.conflict("DUPLICATE_RESOURCE",
                        "This URL was already imported by a concurrent request. Open the existing import instead.");
            }
            LearningResource resource = new LearningResource();
            resource.setUrl(normalized);
            resource.setTitle(trimToLength(title, 300));
            resource.setPublisher(trimToLength(publisher == null || publisher.isBlank() ? extracted.siteName : publisher, 160));
            resource.setAuthor(trimToLength(extracted.author, 160));
            resource.setPublicationDate(trimToLength(extracted.publishedTime, 60));
            resource.setSubjectId(classification.subjectId());
            resource.setTopicLabel(trimToLength(classification.topicLabel(), 140));
            resource.setSummary(summary);
            resource.setSourceType(parseSourceType(sourceType));
            resource.setVerified(true);
            resource.setAttribution("Source: " + trimToLength(title, 200) + " (" + page.finalUri()
                    + "). A limited excerpt is stored for admin review; the public library shows only metadata and a short summary. Follow the source link for the full content.");
            resource.setCreatedBy(job.getRequestedBy());
            resource.setExtractedContent(excerpt);
            resource.setPublicationStatus("DRAFT");
            resource.setIngestionJobId(job.getId());
            resource = resourceRepository.save(resource);

            job.setResourceId(resource.getId());
            job.setTitle(resource.getTitle());
            job.setSummary(resource.getSummary());
            job.setSubjectId(classification.subjectId());
            job.setTopicLabel(classification.topicLabel());
            job.setStatus("REVIEW");
            job.setCompletedAt(Instant.now());
            job = jobRepository.save(job);

            ExtractionSave saved = saveExtractedQuestions(job, resource, classification, qaPairs);
            String outcomeStatus = saved.savedCount() > 0 ? "EXTRACTED" : "DUPLICATES";
            String outcomeMessage;
            if (saved.savedCount() > 0) {
                outcomeMessage = "Extracted " + saved.savedCount() + " existing question-and-answer pair"
                        + (saved.savedCount() == 1 ? "" : "s")
                        + " and saved " + (saved.savedCount() == 1 ? "it" : "them") + " as draft question"
                        + (saved.savedCount() == 1 ? "" : "s") + "."
                        + (saved.duplicateCount() > 0
                        ? " Skipped " + saved.duplicateCount() + " duplicate question"
                        + (saved.duplicateCount() == 1 ? "" : "s") + " already in the bank." : "")
                        + similarWarningNote(saved)
                        + " Review, edit and publish them to the matching subject/topic.";
            } else {
                outcomeMessage = "Extracted " + saved.duplicateCount() + " question-and-answer pair"
                        + (saved.duplicateCount() == 1 ? "" : "s")
                        + ", but " + (saved.duplicateCount() == 1 ? "it already exists" : "they all already exist")
                        + " in the question bank. No duplicate questions were saved; edit the existing question"
                        + (saved.duplicateCount() == 1 ? "" : "s") + " or delete the import.";
            }
            job.setGenerationStatus(outcomeStatus);
            job.setGenerationMessage(outcomeMessage);
            job.setQuestionCount(saved.savedCount());
            job.setStatus("REVIEW");
            job.setCompletedAt(Instant.now());
            job = jobRepository.save(job);

            auditService.record(job.getRequestedBy(), "RESOURCE_INGESTED", "RESOURCE", resource.getId(),
                    page.finalUri().toString() + " via=" + page.via() + " status=" + outcomeStatus
                            + " questions=" + saved.savedCount() + " duplicates=" + saved.duplicateCount()
                            + " similarWarnings=" + saved.similarWarningCount());

            String retrievalNote = "READER_FALLBACK".equals(page.via())
                    ? " The site blocked direct server requests, so the page was retrieved through an alternate reader fallback." : "";
            String base = "Extracted content was saved as a draft resource"
                    + (classification.topicCreated() ? " under new topic '" + classification.topicTitle() + "'" : "")
                    + " in " + classification.subjectTitle() + "." + retrievalNote;
            String message = base + " " + outcomeMessage;
            return new IngestResult(job.getId(), job.getStatus(), false, toView(resource), message,
                    outcomeStatus, outcomeMessage, saved.savedCount(),
                    classification.subjectSlug(), classification.topicLabel());
        } catch (ApiException ex) {
            failJob(job, ex.getMessage());
            throw ex;
        } catch (Exception ex) {
            log.warn("Resource ingestion failed for {}: {}", normalized, ex.toString());
            failJob(job, "Unexpected ingestion failure (" + ex.getClass().getSimpleName() + ")");
            throw new ApiException(HttpStatus.BAD_GATEWAY, "INGESTION_FAILED",
                    "The page could not be ingested. Check the URL and try again later.");
        }
    }

    private record ExtractionSave(int savedCount, int duplicateCount, int similarWarningCount) {
    }

    private ExtractionSave saveExtractedQuestions(ResourceIngestionJob job, LearningResource resource,
                                                   IngestionClassifier.Classification classification,
                                                   List<InterviewQaExtractor.ExtractedQa> qaPairs) {
        Set<String> existingKeys = new HashSet<>();
        for (Question existing : questionRepository.findAll()) {
            if (existing.isArchived()) continue;
            String key = QuestionKeys.normalizeTitle(existing.getTitle());
            if (!key.isBlank()) existingKeys.add(key);
        }
        List<GeneratedQuestion> toSave = new ArrayList<>();
        int duplicates = 0;
        for (InterviewQaExtractor.ExtractedQa pair : qaPairs) {
            String key = QuestionKeys.normalizeTitle(pair.question());
            if (key.isBlank() || existingKeys.contains(key)) {
                duplicates++;
                continue;
            }
            existingKeys.add(key);
            toSave.add(toGeneratedQuestion(pair, resource, classification));
            if (toSave.size() >= 100) break;
        }
        List<Long> savedIds = toSave.isEmpty() ? List.of()
                : questionWriter.saveDrafts(job.getRequestedBy(), job, resource, classification, toSave);
        int saved = savedIds.size();
        int skipped = duplicates + Math.max(0, qaPairs.size() - saved - duplicates);
        int warnings = savedIds.isEmpty() ? 0 : (int) questionRepository.findByIdIn(savedIds).stream()
                .filter(q -> q.getSimilarityWarning() != null && !q.getSimilarityWarning().isBlank())
                .count();
        return new ExtractionSave(saved, skipped, warnings);
    }

    private GeneratedQuestion toGeneratedQuestion(InterviewQaExtractor.ExtractedQa pair, LearningResource resource,
                                                  IngestionClassifier.Classification classification) {
        String answer = pair.answer() == null ? "" : pair.answer().trim();
        String code = pair.codeExample() == null ? "" : pair.codeExample().trim();
        boolean hasCode = !code.isBlank();
        String lowerQuestion = pair.question().toLowerCase(Locale.ROOT);
        String lowerAnswer = answer.toLowerCase(Locale.ROOT);
        String questionType;
        if (hasCode) {
            questionType = "CODING";
        } else if (lowerQuestion.matches(".*(troubleshoot|debug|error|exception|fail|latency|slow|memory leak|outage|5\\d\\d).*")
                || lowerAnswer.matches(".*(root cause|troubleshoot|stack trace|incident|outage|memory leak).*")) {
            questionType = "TROUBLESHOOTING";
        } else if (lowerQuestion.matches(".*(design|architect|scale|capacity|trade.?off|distributed).*")) {
            questionType = "ARCHITECTURE";
        } else if (lowerQuestion.matches(".*(scenario|would you|how would you handle|production).*")) {
            questionType = "SCENARIO";
        } else {
            questionType = "CONCEPTUAL";
        }
        boolean hard = hasCode || answer.length() > 650
                || lowerAnswer.matches(".*(internals|trade.?off|memory model|distributed|protocol|implementation detail).*");
        String difficulty = hard ? "HARD" : (answer.length() > 220 ? "MEDIUM" : "EASY");
        String level = hard ? "SENIOR" : "MID";
        String quick = conciseAnswer(answer);
        String realWorld = practicalAnswer(answer);
        List<String> tags = new ArrayList<>();
        tags.add("extracted");
        if (classification.subjectSlug() != null && !classification.subjectSlug().isBlank()) {
            tags.add(classification.subjectSlug());
        }
        if (classification.topicSlug() != null && !classification.topicSlug().isBlank()) {
            tags.add(classification.topicSlug());
        }
        if (classification.topicSlug() != null && classification.topicSlug().equals("ingested-insights")) {
            tags.add("imported");
        }
        tags = tags.stream().distinct().limit(6).toList();
        boolean faq = pair.method() != null && pair.method().toLowerCase(Locale.ROOT).contains("json-ld")
                || (resource.getTitle() != null && resource.getTitle().toLowerCase(Locale.ROOT).contains("faq"))
                || (resource.getUrl() != null && resource.getUrl().toLowerCase(Locale.ROOT).contains("faq"));
        return new GeneratedQuestion(limitForQuestion(pair.question()), difficulty, level, questionType, tags,
                faq, "", "", quick, answer, realWorld, "", code, "", "", List.of(), List.of());
    }

    private String conciseAnswer(String answer) {
        if (answer == null) return "";
        String first = answer.split("\\n\\s*\\n", 2)[0].trim();
        if (first.isBlank()) first = answer.trim();
        if (first.length() > 900) {
            int cut = first.lastIndexOf(' ', 900);
            if (cut < 450) cut = 900;
            first = first.substring(0, cut).trim() + "…";
        }
        return first;
    }

    private String practicalAnswer(String answer) {
        if (answer == null) return "";
        String[] paragraphs = answer.split("\\n\\s*\\n");
        if (paragraphs.length > 1) {
            String rest = String.join("\n\n", Arrays.copyOfRange(paragraphs, 1, paragraphs.length)).trim();
            if (!rest.isBlank()) return rest;
        }
        return answer.trim();
    }

    private String limitForQuestion(String value) {
        if (value == null) return "";
        String trimmed = value.trim();
        return trimmed.length() <= 500 ? trimmed : trimmed.substring(0, 500).trim();
    }

    private String similarWarningNote(ExtractionSave saved) {
        if (saved.similarWarningCount() <= 0) return "";
        return " Flagged " + saved.similarWarningCount() + " draft"
                + (saved.similarWarningCount() == 1 ? "" : "s")
                + " as potentially similar to existing questions; review before publishing.";
    }

    public IngestResult retryJob(Long adminId, Long jobId) {
        enforceRateLimit(adminId);
        ResourceIngestionJob job = requireJob(jobId);
        if (job.getResourceId() != null) {
            LearningResource resource = resourceRepository.findById(job.getResourceId()).orElse(null);
            if (resource != null) {
                if ("PUBLISHED".equals(job.getStatus())) {
                    String message = "This import is already published. Its extracted questions are live in the matching learning section; edit them from the Review Queue if needed.";
                    return new IngestResult(job.getId(), job.getStatus(), false, toView(resource), message,
                            job.getGenerationStatus(), job.getGenerationMessage(), job.getQuestionCount(),
                            subjectSlug(resource.getSubjectId()), resource.getTopicLabel());
                }
                List<Question> drafts = questionRepository.findByIngestionJobId(jobId).stream()
                        .filter(q -> !q.isArchived() && "DRAFT".equals(q.getPublicationStatus())).toList();
                if ("EXTRACTED".equals(job.getGenerationStatus()) && !drafts.isEmpty()) {
                    String message = "Questions were already extracted for this import (" + drafts.size()
                            + " draft" + (drafts.size() == 1 ? "" : "s") + "). Open them in the Review Queue to edit and publish.";
                    return new IngestResult(job.getId(), job.getStatus(), false, toView(resource), message,
                            job.getGenerationStatus(), job.getGenerationMessage(), drafts.size(),
                            subjectSlug(resource.getSubjectId()), resource.getTopicLabel());
                }
                if (!drafts.isEmpty()) {
                    questionRepository.deleteAll(drafts);
                }
                String savedContent = resource.getExtractedContent() == null ? "" : resource.getExtractedContent();
                URI baseUri = URI.create(resource.getUrl());
                List<InterviewQaExtractor.ExtractedQa> qaPairs = savedContent.isBlank()
                        ? List.of() : qaExtractor.extract(savedContent, "text/plain", baseUri);
                if (qaPairs.isEmpty()) {
                    String message = "No existing question-and-answer pairs could be re-extracted from the saved page text. "
                            + "Delete this import and ingest the URL again, or add questions manually.";
                    job.setGenerationStatus("FAILED");
                    job.setGenerationMessage(message);
                    job.setQuestionCount(0);
                    job.setStatus("FAILED");
                    job.setErrorMessage(message);
                    job.setCompletedAt(Instant.now());
                    job = jobRepository.save(job);
                    throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "QA_EXTRACTION_FAILED", message);
                }
                IngestionClassifier.Classification classification = classifier.classify(
                        resource.getTitle(), savedContent, resource.getUrl(),
                        resource.getSubjectId(), resource.getTopicLabel());
                ExtractionSave saved = saveExtractedQuestions(job, resource, classification, qaPairs);
                String status = saved.savedCount() > 0 ? "EXTRACTED" : "DUPLICATES";
                String message;
                if (saved.savedCount() > 0) {
                    message = "Extracted " + saved.savedCount() + " existing question-and-answer pair"
                            + (saved.savedCount() == 1 ? "" : "s") + " from the saved page text and saved "
                            + (saved.savedCount() == 1 ? "it" : "them") + " as draft question"
                            + (saved.savedCount() == 1 ? "" : "s") + "."
                            + (saved.duplicateCount() > 0
                            ? " Skipped " + saved.duplicateCount() + " duplicate question"
                            + (saved.duplicateCount() == 1 ? "" : "s") + " already in the bank." : "")
                            + similarWarningNote(saved)
                            + " Review, edit and publish them to the matching subject/topic.";
                } else {
                    message = "Extracted " + saved.duplicateCount() + " question-and-answer pair"
                            + (saved.duplicateCount() == 1 ? "" : "s")
                            + ", but " + (saved.duplicateCount() == 1 ? "it already exists" : "they all already exist")
                            + " in the question bank. No duplicate questions were saved.";
                }
                job.setGenerationStatus(status);
                job.setGenerationMessage(message);
                job.setQuestionCount(saved.savedCount());
                if (!"PUBLISHED".equals(job.getStatus())) {
                    job.setStatus("REVIEW");
                }
                job.setErrorMessage(null);
                job.setCompletedAt(Instant.now());
                job = jobRepository.save(job);
                auditService.record(adminId, "INGESTION_RETRIED", "RESOURCE", resource.getId(),
                        "extraction=" + status + " questions=" + saved.savedCount()
                                + " duplicates=" + saved.duplicateCount()
                                + " similarWarnings=" + saved.similarWarningCount());
                return new IngestResult(job.getId(), job.getStatus(), false, toView(resource), message,
                        status, message, saved.savedCount(),
                        classification.subjectSlug(), classification.topicLabel());
            }
        }

        // No saved resource: retry the fetch/extraction using the same job record.
        try {
            URI initial = safetyValidator.validate(job.getUrl());
            String normalized = normalizeUrl(initial);
            job.setStatus("RUNNING");
            job.setErrorMessage(null);
            job.setGenerationStatus("NOT_STARTED");
            job.setGenerationMessage(null);
            job.setQuestionCount(0);
            job.setHttpStatus(null);
            job.setContentType(null);
            job.setTitle(null);
            job.setSummary(null);
            job.setResourceId(null);
            job.setStartedAt(Instant.now());
            job.setCompletedAt(null);
            job = jobRepository.save(job);
            return processExistingJob(job, initial, normalized, job.getSubjectId(), job.getTopicLabel(),
                    "INGESTED", null);
        } catch (ApiException ex) {
            failJob(job, ex.getMessage());
            throw ex;
        }
    }

    public PublishResult publishJob(Long adminId, Long jobId) {
        ResourceIngestionJob job = requireJob(jobId);
        if (job.getResourceId() == null) {
            throw ApiException.badRequest("NO_RESOURCE", "This job has no saved resource to publish");
        }
        LearningResource resource = requireResource(job.getResourceId());
        return publishInternal(adminId, job, resource);
    }

    public PublishResult publishResource(Long adminId, Long resourceId) {
        LearningResource resource = requireResource(resourceId);
        List<ResourceIngestionJob> jobs = jobRepository.findByResourceIdOrderByCreatedAtDesc(resourceId);
        ResourceIngestionJob primary = jobs.stream()
                .filter(j -> !"DUPLICATE".equals(j.getStatus()))
                .findFirst()
                .orElse(jobs.isEmpty() ? null : jobs.get(0));
        return publishInternal(adminId, primary, resource);
    }

    private PublishResult publishInternal(Long adminId, ResourceIngestionJob primaryJob, LearningResource resource) {
        resource.setPublicationStatus("PUBLISHED");
        resource = resourceRepository.save(resource);

        Map<Long, Question> candidates = new LinkedHashMap<>();
        for (Question q : questionRepository.findBySourceResourceId(resource.getId())) candidates.put(q.getId(), q);
        if (resource.getIngestionJobId() != null) {
            for (Question q : questionRepository.findByIngestionJobId(resource.getIngestionJobId())) candidates.put(q.getId(), q);
        }
        if (primaryJob != null) {
            for (Question q : questionRepository.findByIngestionJobId(primaryJob.getId())) candidates.put(q.getId(), q);
        }
        int published = 0;
        Instant now = Instant.now();
        for (Question q : candidates.values()) {
            if (q.isArchived()) continue;
            if (!"PUBLISHED".equals(q.getPublicationStatus())) {
                q.setPublicationStatus("PUBLISHED");
                q.setUpdatedAt(now);
                questionRepository.save(q);
                published++;
            }
        }
        List<ResourceIngestionJob> linkedJobs = new ArrayList<>(jobRepository.findByResourceIdOrderByCreatedAtDesc(resource.getId()));
        if (primaryJob != null && linkedJobs.stream().noneMatch(j -> j.getId().equals(primaryJob.getId()))) {
            linkedJobs.add(primaryJob);
        }
        ResourceIngestionJob refreshedPrimary = primaryJob;
        for (ResourceIngestionJob j : linkedJobs) {
            if ("DUPLICATE".equals(j.getStatus())) continue;
            j.setStatus("PUBLISHED");
            j.setApprovedAt(now);
            j.setErrorMessage(null);
            j.setCompletedAt(j.getCompletedAt() == null ? now : j.getCompletedAt());
            j = jobRepository.save(j);
            if (primaryJob != null && j.getId().equals(primaryJob.getId())) refreshedPrimary = j;
        }
        auditService.record(adminId, "INGESTION_PUBLISHED", "RESOURCE", resource.getId(),
                "publishedQuestions=" + published);
        String message = "Published the resource to the learning library"
                + (published > 0 ? " and published " + published + " draft question" + (published == 1 ? "" : "s")
                + " to the matching subject/topic." : " (no draft questions were waiting for publication).");
        return new PublishResult(message, refreshedPrimary == null ? null : toJobView(refreshedPrimary),
                toAdminResourceView(resource), published);
    }

    @Transactional
    public AdminResourceView updateResource(Long adminId, Long resourceId, UpdateResourceRequest request) {
        LearningResource resource = requireResource(resourceId);
        if (request.title() != null) {
            String title = request.title().trim();
            if (title.isEmpty() || title.length() > 300) {
                throw ApiException.badRequest("INVALID_TITLE", "Title is required and must be at most 300 characters");
            }
            resource.setTitle(title);
        }
        if (request.summary() != null) {
            String summary = request.summary().trim();
            if (summary.isEmpty()) {
                throw ApiException.badRequest("INVALID_SUMMARY", "Summary cannot be blank");
            }
            resource.setSummary(trimToLength(summary, Math.max(properties.getIngestion().getMaxSummaryChars(), 200) * 2));
        }
        if (request.publisher() != null) resource.setPublisher(trimToLength(request.publisher(), 160));
        if (request.author() != null) resource.setAuthor(trimToLength(request.author(), 160));
        if (request.publicationDate() != null) resource.setPublicationDate(trimToLength(request.publicationDate(), 60));
        if (request.attribution() != null) resource.setAttribution(trimToLength(request.attribution(), 1000));
        if (request.subjectId() != null) {
            if (!subjectRepository.existsById(request.subjectId())) {
                throw ApiException.badRequest("INVALID_SUBJECT", "Subject does not exist");
            }
            resource.setSubjectId(request.subjectId());
        }
        if (request.topicLabel() != null) resource.setTopicLabel(trimToLength(request.topicLabel(), 140));
        if (request.extractedContent() != null) {
            int maxContent = Math.max(2000, properties.getIngestion().getMaxContentChars());
            String content = request.extractedContent().trim();
            resource.setExtractedContent(content.isEmpty() ? null : limitText(content, maxContent));
        }
        if (request.sourceType() != null) resource.setSourceType(parseSourceType(request.sourceType()));
        resource = resourceRepository.save(resource);

        Long jobId = resource.getIngestionJobId();
        List<ResourceIngestionJob> jobs = new ArrayList<>(jobRepository.findByResourceIdOrderByCreatedAtDesc(resource.getId()));
        if (jobId != null) {
            jobRepository.findById(jobId).ifPresent(j -> {
                if (jobs.stream().noneMatch(x -> x.getId().equals(j.getId()))) jobs.add(j);
            });
        }
        for (ResourceIngestionJob j : jobs) {
            j.setTitle(resource.getTitle());
            j.setSummary(resource.getSummary());
            j.setSubjectId(resource.getSubjectId());
            j.setTopicLabel(resource.getTopicLabel());
            jobRepository.save(j);
        }
        auditService.record(adminId, "RESOURCE_UPDATED", "RESOURCE", resource.getId(), resource.getUrl());
        return toAdminResourceView(resource);
    }

    @Transactional
    public void deleteJob(Long adminId, Long jobId) {
        ResourceIngestionJob job = requireJob(jobId);
        Long resourceId = job.getResourceId();
        deleteQuestionsForImport(jobId, resourceId);
        jobRepository.delete(job);
        if (resourceId != null) {
            LearningResource resource = resourceRepository.findById(resourceId).orElse(null);
            if (resource != null) {
                List<ResourceIngestionJob> others = jobRepository.findByResourceIdOrderByCreatedAtDesc(resourceId);
                for (ResourceIngestionJob other : others) {
                    deleteQuestionsForImport(other.getId(), resourceId);
                    jobRepository.delete(other);
                }
                resourceRepository.delete(resource);
            }
        }
        auditService.record(adminId, "INGESTION_DELETED", "RESOURCE", resourceId, "jobId=" + jobId);
    }

    @Transactional
    public void deleteResource(Long adminId, Long resourceId) {
        LearningResource resource = requireResource(resourceId);
        deleteQuestionsForImport(null, resourceId);
        List<ResourceIngestionJob> jobs = new ArrayList<>(jobRepository.findByResourceIdOrderByCreatedAtDesc(resourceId));
        if (resource.getIngestionJobId() != null) {
            jobRepository.findById(resource.getIngestionJobId()).ifPresent(j -> {
                if (jobs.stream().noneMatch(x -> x.getId().equals(j.getId()))) jobs.add(j);
            });
        }
        for (ResourceIngestionJob job : jobs) {
            deleteQuestionsForImport(job.getId(), resourceId);
            jobRepository.delete(job);
        }
        resourceRepository.delete(resource);
        auditService.record(adminId, "RESOURCE_DELETED", "RESOURCE", resourceId, resource.getUrl());
    }

    private void deleteQuestionsForImport(Long jobId, Long resourceId) {
        Map<Long, Question> questions = new LinkedHashMap<>();
        if (jobId != null) {
            for (Question q : questionRepository.findByIngestionJobId(jobId)) {
                if (!q.isArchived()) questions.put(q.getId(), q);
            }
        }
        if (resourceId != null) {
            for (Question q : questionRepository.findBySourceResourceId(resourceId)) {
                if (!q.isArchived()) questions.put(q.getId(), q);
            }
        }
        if (!questions.isEmpty()) questionRepository.deleteAll(questions.values());
    }

    @Transactional(readOnly = true)
    public List<JobView> recentJobs() {
        List<ResourceIngestionJob> jobs = jobRepository.findTop50ByOrderByCreatedAtDesc();
        Map<Long, Subject> subjects = new HashMap<>();
        subjectRepository.findAll().forEach(s -> subjects.put(s.getId(), s));
        Set<Long> resourceIds = new HashSet<>();
        for (ResourceIngestionJob job : jobs) if (job.getResourceId() != null) resourceIds.add(job.getResourceId());
        Map<Long, LearningResource> resources = new HashMap<>();
        if (!resourceIds.isEmpty()) {
            resourceRepository.findAllById(resourceIds).forEach(r -> resources.put(r.getId(), r));
        }
        return jobs.stream().map(j -> toJobView(j, subjects, resources)).toList();
    }

    @Transactional(readOnly = true)
    public JobDetail jobDetail(Long jobId) {
        ResourceIngestionJob job = requireJob(jobId);
        LearningResource resource = job.getResourceId() == null ? null
                : resourceRepository.findById(job.getResourceId()).orElse(null);
        List<AdminQuestionSummary> questions = adminQuestionService.list(null, null, jobId, null);
        return new JobDetail(toJobView(job), resource == null ? null : toAdminResourceView(resource), questions);
    }

    private void failJob(ResourceIngestionJob job, String message) {
        try {
            job.setStatus("FAILED");
            job.setErrorMessage(trimToLength(message, 800));
            job.setCompletedAt(Instant.now());
            jobRepository.save(job);
        } catch (Exception ex) {
            log.warn("Could not persist failed ingestion job {}: {}", job.getId(), ex.toString());
        }
    }

    // ------------------------------------------------------------------
    // Fetch / extract / robots
    // ------------------------------------------------------------------

    private record FetchResult(URI finalUri, int status, String contentType, byte[] body, Charset charset,
                               String via) {
        FetchResult(URI finalUri, int status, String contentType, byte[] body, Charset charset) {
            this(finalUri, status, contentType, body, charset, "DIRECT");
        }
    }

    private record FetchAttempt(FetchResult page, boolean fallbackAttempted, String fallbackFailure) {
    }

    private FetchAttempt fetchForIngestion(URI initial) {
        FetchResult direct = null;
        ApiException directError = null;
        try {
            direct = fetchWithRedirects(initial, false);
            if (isSuccessful(direct) && !looksLikeBotChallenge(direct)
                    && (direct.contentType().isEmpty() || isAllowedContentType(direct.contentType()))) {
                return new FetchAttempt(direct, false, null);
            }
        } catch (ApiException ex) {
            if (!isFallbackEligible(ex)) throw ex;
            directError = ex;
        }
        URI fallbackTarget = direct != null && direct.finalUri() != null ? direct.finalUri() : initial;
        FetchResult fallback = fetchViaReaderFallback(fallbackTarget);
        if (fallback != null) {
            return new FetchAttempt(fallback, true, null);
        }
        if (directError != null) {
            throw new ApiException(directError.getStatus(), directError.getCode(),
                    directError.getMessage() + " An alternate reader fallback was also unavailable.");
        }
        if (direct != null && isSuccessful(direct) && looksLikeBotChallenge(direct)) {
            throw new ApiException(HttpStatus.BAD_GATEWAY, "FETCH_FAILED",
                    "The page returned a bot-protection challenge and could not be retrieved through the alternate reader fallback either; nothing was ingested");
        }
        return new FetchAttempt(direct, true, "alternate reader fallback unavailable");
    }

    private FetchResult fetchViaReaderFallback(URI target) {
        URI proxy = buildReaderProxyUri(target);
        if (proxy == null) return null;
        try {
            FetchResult candidate = fetchWithRedirects(proxy, false);
            if (!isSuccessful(candidate) || looksLikeBotChallenge(candidate)) return null;
            if (!candidate.contentType().isEmpty() && !isAllowedContentType(candidate.contentType())) return null;
            return new FetchResult(target, candidate.status(), candidate.contentType(), candidate.body(),
                    candidate.charset(), "READER_FALLBACK");
        } catch (ApiException ex) {
            log.debug("Reader fallback failed for {}: {}", target, ex.getMessage());
            return null;
        }
    }

    URI buildReaderProxyUri(URI target) {
        if (target == null) return null;
        String scheme = target.getScheme();
        if (scheme == null || !(scheme.equalsIgnoreCase("http") || scheme.equalsIgnoreCase("https"))) return null;
        if (target.getRawUserInfo() != null) return null;
        int port = target.getPort();
        if (port != -1 && port != 80 && port != 443) return null;
        String host = target.getHost();
        if (host == null || host.isBlank()) return null;
        host = host.toLowerCase(Locale.ROOT);
        if (host.startsWith("[") || host.endsWith("]")) return null;
        if (host.matches("^\\d{1,3}(\\.\\d{1,3}){3}$")) return null;
        if (host.endsWith(READER_PROXY_SUFFIX) || host.endsWith(".translate.goog")) return null;
        if (!host.matches("[a-z0-9.-]+") || !host.contains(".") || host.startsWith(".")
                || host.endsWith(".") || host.contains("..")) return null;
        String proxyHost = host.replace('.', '-') + READER_PROXY_SUFFIX;
        String rawPath = target.getRawPath();
        if (rawPath == null || rawPath.isEmpty()) rawPath = "/";
        else if (!rawPath.startsWith("/")) rawPath = "/" + rawPath;
        String rawQuery = target.getRawQuery();
        StringBuilder query = new StringBuilder();
        if (rawQuery != null && !rawQuery.isBlank()) query.append(rawQuery).append('&');
        query.append("_x_tr_sl=auto&_x_tr_tl=en&_x_tr_hl=en");
        try {
            return new URI("https://" + proxyHost + rawPath + "?" + query);
        } catch (Exception ex) {
            return null;
        }
    }

    private boolean looksLikeBotChallenge(FetchResult page) {
        if (page == null) return false;
        if (page.status() == 403 || page.status() == 429 || page.status() == 503) return true;
        if (!page.contentType().toLowerCase(Locale.ROOT).contains("html")) return false;
        int length = Math.min(page.body().length, 20_000);
        if (length <= 0) return false;
        Charset charset = page.charset() == null ? StandardCharsets.UTF_8 : page.charset();
        String preview = new String(page.body(), 0, length, charset).toLowerCase(Locale.ROOT);
        return preview.contains("just a moment...") || preview.contains("cf-chl") || preview.contains("__cf_chl")
                || preview.contains("attention required! | cloudflare")
                || preview.contains("enable javascript and cookies to continue")
                || preview.contains("checking your browser before accessing")
                || preview.contains("captcha-delivery.com") || preview.contains("px-captcha");
    }

    private boolean isSuccessful(FetchResult page) {
        return page != null && page.status() >= 200 && page.status() < 300;
    }

    private boolean isFallbackEligible(ApiException ex) {
        return "FETCH_FAILED".equals(ex.getCode());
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

    // ------------------------------------------------------------------
    // Readable content extraction
    // ------------------------------------------------------------------

    record ExtractedPage(String title, String description, String text, String siteName,
                         String author, String publishedTime) {
    }

    ExtractedPage extractPage(String body, String contentType, URI uri) {
        String baseType = contentType == null ? "" : contentType.split(";")[0].trim().toLowerCase(Locale.ROOT);
        String host = uri == null || uri.getHost() == null ? "" : uri.getHost();
        if (baseType.equals("text/plain")) {
            String text = normalizePlainText(body);
            String title = null;
            if (!text.isBlank()) {
                String firstLine = text.split("\r?\n", 2)[0].trim();
                if (!firstLine.isEmpty() && firstLine.length() <= 200) title = firstLine;
            }
            if (title == null) title = uri == null ? "Text resource" : fallbackTitle(uri);
            return new ExtractedPage(title, null, text, host, null, null);
        }

        String html = body == null ? "" : body;
        Document doc = Jsoup.parse(html, uri == null ? "" : uri.toString());
        String title = firstNonBlank(
                metaContent(doc, "meta[property=og:title]"),
                metaContent(doc, "meta[name=twitter:title]"));
        if (title == null) {
            title = doc.select("title").stream()
                    .map(el -> normalizeSpace(el.text()))
                    .filter(text -> !text.isEmpty())
                    .max(Comparator.comparingInt(String::length))
                    .orElse(null);
        }
        if (title == null) {
            title = doc.select("h1").stream()
                    .map(el -> normalizeSpace(el.text()))
                    .filter(text -> !text.isEmpty())
                    .findFirst().orElse(null);
        }
        String metaDescription = metaContent(doc, "meta[name=description]");
        String ogDescription = metaContent(doc, "meta[property=og:description]");
        String twitterDescription = metaContent(doc, "meta[name=twitter:description]");
        String siteName = firstNonBlank(
                metaContent(doc, "meta[property=og:site_name]"),
                metaContent(doc, "meta[name=application-name]"),
                host);
        String author = firstNonBlank(
                metaContent(doc, "meta[name=author]"),
                metaContent(doc, "meta[property=article:author]"),
                metaContent(doc, "meta[name=twitter:creator]"));
        if (author != null && (author.startsWith("http://") || author.startsWith("https://"))) {
            author = doc.select("a[rel=author], [itemprop=author] [itemprop=name]").stream()
                    .map(el -> normalizeSpace(el.text()))
                    .filter(text -> !text.isEmpty())
                    .findFirst().orElse(null);
        }
        String published = firstNonBlank(
                metaContent(doc, "meta[property=article:published_time]"),
                metaContent(doc, "meta[name=date]"),
                metaContent(doc, "meta[itemprop=datePublished]"),
                doc.select("time[datetime]").stream().map(el -> el.attr("datetime"))
                        .filter(value -> !value.isBlank()).findFirst().orElse(null));

        Element root = HtmlTextExtractor.prepareContentRoot(doc);
        String text = HtmlTextExtractor.toText(root);
        String description = firstNonBlank(metaDescription, ogDescription, twitterDescription);
        if (description == null && text != null && !text.isBlank()) description = text.replaceAll("\s+", " ").trim();

        return new ExtractedPage(cleanText(title, 280), cleanText(description, 2000), text,
                cleanText(siteName, 140), cleanText(author, 140), cleanText(published, 50));
    }

    private String metaContent(Document doc, String selector) {
        for (Element meta : doc.select(selector)) {
            String content = normalizeSpace(meta.attr("content"));
            if (!content.isEmpty()) return content;
        }
        return null;
    }

    private String normalizeSpace(String value) {
        return value == null ? "" : value.replace('\u00a0', ' ').replaceAll("\s+", " ").trim();
    }

    private String firstNonBlank(String... values) {
        for (String value : values) {
            if (value != null && !value.isBlank()) return value.trim();
        }
        return null;
    }

    private String normalizePlainText(String body) {
        if (body == null) return "";
        String normalized = body.replace("\r\n", "\n").replace('\r', '\n').replace('\u00a0', ' ');
        String[] lines = normalized.split("\n");
        List<String> out = new ArrayList<>();
        for (String line : lines) {
            String trimmed = line.replaceAll("[ \\t\\x0B\\f]+", " ").trim();
            if (!trimmed.isEmpty()) out.add(trimmed);
        }
        return String.join("\n", out).trim();
    }

    private String buildSummary(String description, String text, int maxSummary) {
        if (description != null && !description.isBlank()) {
            return trimToLength(description.replaceAll("\\s+", " ").trim(), maxSummary);
        }
        if (text != null && !text.isBlank()) {
            String flat = text.replaceAll("\\s+", " ").trim();
            return trimToLength(flat, maxSummary);
        }
        return "No readable text could be extracted from the page metadata. Review the source directly before publishing.";
    }

    private String limitText(String value, int max) {
        if (value == null) return null;
        String trimmed = value.trim();
        if (trimmed.length() <= max) return trimmed;
        int cut = trimmed.lastIndexOf('\n', max);
        if (cut < max / 2) cut = trimmed.lastIndexOf(' ', max);
        if (cut < max / 2) cut = max;
        return trimmed.substring(0, cut).trim() + "…";
    }

    private String fallbackTitle(URI uri) {
        String path = uri.getPath() == null || uri.getPath().isBlank() || uri.getPath().equals("/")
                ? "" : uri.getPath();
        return uri.getHost() + path + " resource";
    }

    private String cleanText(String value, int max) {
        if (value == null) return null;
        String cleaned = value.replaceAll("\\s+", " ").trim();
        if (cleaned.isEmpty()) return null;
        return cleaned.length() <= max ? cleaned : cleaned.substring(0, max);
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

    // ------------------------------------------------------------------
    // Helpers / views
    // ------------------------------------------------------------------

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

    private com.academy.common.enums.ResourceSourceType parseSourceType(String value) {
        if (value == null || value.isBlank()) return com.academy.common.enums.ResourceSourceType.EDUCATIONAL;
        try {
            return com.academy.common.enums.ResourceSourceType.valueOf(value.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw ApiException.badRequest("INVALID_SOURCE_TYPE",
                    "sourceType must be one of OFFICIAL, EDUCATIONAL, COMMUNITY, INGESTED");
        }
    }

    private LearningResource requireResource(Long id) {
        return resourceRepository.findById(id).orElseThrow(() -> ApiException.notFound("Resource"));
    }

    private ResourceIngestionJob requireJob(Long id) {
        return jobRepository.findById(id).orElseThrow(() -> ApiException.notFound("Ingestion job"));
    }

    private ResourceView toView(LearningResource r) {
        return new ResourceView(r.getId(), r.getUrl(), r.getTitle(), r.getPublisher(), r.getAuthor(),
                r.getPublicationDate(), r.getRetrievedAt(), r.getSubjectId(), r.getTopicLabel(), r.getSummary(),
                r.getSourceType(), r.isVerified(), r.getAttribution(), r.getPublicationStatus());
    }

    private AdminResourceView toAdminResourceView(LearningResource r) {
        String subjectTitle = r.getSubjectId() == null ? null
                : subjectRepository.findById(r.getSubjectId()).map(Subject::getTitle).orElse(null);
        return new AdminResourceView(r.getId(), r.getUrl(), r.getTitle(), r.getPublisher(), r.getAuthor(),
                r.getPublicationDate(), r.getRetrievedAt(), r.getSubjectId(), subjectTitle, r.getTopicLabel(),
                r.getSummary(), r.getSourceType(), r.isVerified(), r.getAttribution(), r.getPublicationStatus(),
                r.getExtractedContent(), r.getIngestionJobId(), r.getCreatedBy(), r.getCreatedAt());
    }

    private JobView toJobView(ResourceIngestionJob j) {
        Map<Long, Subject> subjects = new HashMap<>();
        subjectRepository.findAll().forEach(s -> subjects.put(s.getId(), s));
        Map<Long, LearningResource> resources = new HashMap<>();
        if (j.getResourceId() != null) {
            resourceRepository.findById(j.getResourceId()).ifPresent(r -> resources.put(r.getId(), r));
        }
        return toJobView(j, subjects, resources);
    }

    private JobView toJobView(ResourceIngestionJob j, Map<Long, Subject> subjects,
                              Map<Long, LearningResource> resources) {
        LearningResource r = j.getResourceId() == null ? null : resources.get(j.getResourceId());
        Long subjectId = j.getSubjectId() != null ? j.getSubjectId() : (r == null ? null : r.getSubjectId());
        Subject subject = subjectId == null ? null : subjects.get(subjectId);
        String title = j.getTitle() != null ? j.getTitle() : (r == null ? null : r.getTitle());
        String summary = j.getSummary() != null ? j.getSummary() : (r == null ? null : r.getSummary());
        String topicLabel = j.getTopicLabel() != null ? j.getTopicLabel() : (r == null ? null : r.getTopicLabel());
        boolean hasContent = r != null && r.getExtractedContent() != null && !r.getExtractedContent().isBlank();
        return new JobView(j.getId(), j.getUrl(), j.getStatus(), j.getErrorMessage(), j.getHttpStatus(),
                j.getContentType(), title, summary, j.getResourceId(), j.getRequestedBy(), j.getCreatedAt(),
                j.getStartedAt(), j.getCompletedAt(), subjectId, subject == null ? null : subject.getSlug(),
                subject == null ? null : subject.getTitle(), topicLabel,
                j.getGenerationStatus(), j.getGenerationMessage(), j.getQuestionCount(),
                r == null ? null : r.getTitle(), r == null ? null : r.getUrl(),
                r == null ? null : r.getPublicationStatus(), hasContent, j.getUpdatedAt(), j.getApprovedAt());
    }

    private String subjectSlug(Long subjectId) {
        return subjectId == null ? null : subjectRepository.findById(subjectId).map(Subject::getSlug).orElse(null);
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
