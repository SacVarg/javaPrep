package com.academy.question;

import com.academy.common.ApiException;
import com.academy.common.AuditService;
import com.academy.common.JsonUtils;
import com.academy.common.enums.AnswerFormat;
import com.academy.common.enums.Difficulty;
import com.academy.common.enums.ExperienceLevel;
import com.academy.common.enums.QuestionType;
import com.academy.question.AdminQuestionDtos.*;
import com.academy.question.QuestionDtos.AnswerDto;
import com.academy.question.QuestionDtos.FollowUpDto;
import com.academy.question.QuestionDtos.ReferenceDto;
import com.fasterxml.jackson.core.type.TypeReference;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;

@Service
public class AdminQuestionService {

    private final QuestionRepository questionRepository;
    private final SubjectRepository subjectRepository;
    private final TopicRepository topicRepository;
    private final SubtopicRepository subtopicRepository;
    private final QuestionAnswerRepository answerRepository;
    private final FollowUpQuestionRepository followUpRepository;
    private final QuestionPreflightService preflightService;
    private final JsonUtils json;
    private final AuditService auditService;

    public AdminQuestionService(QuestionRepository questionRepository, SubjectRepository subjectRepository,
                                TopicRepository topicRepository, SubtopicRepository subtopicRepository,
                                QuestionAnswerRepository answerRepository, FollowUpQuestionRepository followUpRepository,
                                QuestionPreflightService preflightService, JsonUtils json, AuditService auditService) {
        this.questionRepository = questionRepository;
        this.subjectRepository = subjectRepository;
        this.topicRepository = topicRepository;
        this.subtopicRepository = subtopicRepository;
        this.answerRepository = answerRepository;
        this.followUpRepository = followUpRepository;
        this.preflightService = preflightService;
        this.json = json;
        this.auditService = auditService;
    }

    @Transactional(readOnly = true)
    public List<AdminQuestionSummary> list(String status, Long resourceId, Long jobId, String search) {
        String needle = search == null ? "" : search.trim().toLowerCase(Locale.ROOT);
        Map<Long, Subject> subjects = subjectRepository.findAll().stream()
                .collect(Collectors.toMap(Subject::getId, s -> s));
        Map<Long, Topic> topics = topicRepository.findAll().stream()
                .collect(Collectors.toMap(Topic::getId, t -> t));
        Map<Long, Subtopic> subtopics = subtopicRepository.findAll().stream()
                .collect(Collectors.toMap(Subtopic::getId, s -> s));
        return questionRepository.findAll().stream()
                .filter(q -> !q.isArchived())
                .filter(q -> status == null || status.isBlank() || q.getPublicationStatus().equalsIgnoreCase(status.trim()))
                .filter(q -> resourceId == null || resourceId.equals(q.getSourceResourceId()))
                .filter(q -> jobId == null || jobId.equals(q.getIngestionJobId()))
                .filter(q -> needle.isEmpty() || q.getTitle().toLowerCase(Locale.ROOT).contains(needle)
                        || (q.getTags() != null && q.getTags().toLowerCase(Locale.ROOT).contains(needle))
                        || q.getSlug().toLowerCase(Locale.ROOT).contains(needle))
                .sorted(Comparator.comparing(Question::getUpdatedAt, Comparator.nullsLast(Comparator.reverseOrder()))
                        .thenComparing(Question::getId, Comparator.reverseOrder()))
                .map(q -> {
                    Subject s = subjects.get(q.getSubjectId());
                    Topic t = topics.get(q.getTopicId());
                    Subtopic sub = q.getSubtopicId() == null ? null : subtopics.get(q.getSubtopicId());
                    return new AdminQuestionSummary(q.getId(), q.getSlug(), q.getTitle(), q.getSubjectId(),
                            s == null ? null : s.getTitle(), q.getTopicId(), t == null ? null : t.getTitle(),
                            q.getSubtopicId(), sub == null ? null : sub.getTitle(), q.getDifficulty().name(),
                            q.getExperienceLevel().name(), q.getQuestionType().name(), json.stringList(q.getTags()),
                            q.getPublicationStatus(), q.isFrequentlyAsked(), q.getSourceResourceId(),
                            q.getIngestionJobId(), q.getCreatedAt(), q.getUpdatedAt(), q.getSimilarityWarning(),
                            q.getArchivedAt(), q.getArchivedByRunId(), q.getArchiveReason());
                })
                .toList();
    }

    @Transactional(readOnly = true)
    public AdminQuestionDetail get(Long id) {
        return toDetail(require(id));
    }

    @Transactional(readOnly = true)
    public QuestionSimilarityCheck checkSimilarity(Long excludeQuestionId, QuestionUpdateRequest request) {
        List<String> tags = request == null || request.tags() == null ? List.of() : request.tags().stream()
                .map(AdminQuestionService::trimToNull).filter(Objects::nonNull).distinct().limit(15).toList();
        return preflightService.check(excludeQuestionId,
                request == null ? null : request.title(),
                request == null ? null : request.quick(),
                request == null ? null : request.detailed(),
                request == null ? null : request.realWorld(),
                request == null ? null : request.practicalExample(),
                request == null ? null : request.codeExample(),
                tags);
    }

    @Transactional
    public AdminQuestionDetail create(Long adminId, QuestionUpdateRequest request) {
        if (request == null) {
            throw ApiException.badRequest("INVALID_REQUEST", "Question payload is required");
        }
        PreparedQuestion prepared = prepare(request, null);
        QuestionSimilarityCheck check = preflightService.check(null, prepared.title(), prepared.quick(),
                prepared.detailed(), prepared.realWorld(), prepared.practicalExample(), prepared.codeExample(),
                prepared.tags());
        preflightService.requireAcknowledged(check, request.acknowledgeSimilar());

        String baseSlug = slugify(prepared.title());
        String slug = baseSlug;
        int suffix = 2;
        while (questionRepository.existsBySlug(slug)) {
            String extra = "-" + suffix++;
            slug = (baseSlug.length() + extra.length() > 175
                    ? baseSlug.substring(0, 175 - extra.length()) : baseSlug) + extra;
        }
        Question q = new Question();
        q.setSlug(slug);
        q.setSortOrder(questionRepository.findAll().stream().mapToInt(Question::getSortOrder).max().orElse(0) + 1);
        Instant now = Instant.now();
        q.setCreatedAt(now);
        applyPrepared(q, prepared, request, now, "DRAFT".equals(prepared.status()) ? "DRAFT" : prepared.status());
        if (check.hasWarnings()) {
            String warning = check.message();
            q.setSimilarityWarning(warning != null && warning.length() > 1500
                    ? warning.substring(0, 1500) : warning);
        }
        q.setUpdatedAt(now);
        q = questionRepository.save(q);
        upsertAnswer(q.getId(), AnswerFormat.QUICK, prepared.quick());
        upsertAnswer(q.getId(), AnswerFormat.DETAILED, prepared.detailed());
        upsertAnswer(q.getId(), AnswerFormat.REAL_WORLD, prepared.realWorld());
        saveFollowUps(q.getId(), request.followUps());
        auditService.record(adminId, "QUESTION_CREATED", "QUESTION", q.getId(),
                "status=" + q.getPublicationStatus()
                        + (check.hasWarnings() ? ", similarityAcknowledged=true, matches=" + check.matches().size() : ""));
        return toDetail(q);
    }

    @Transactional
    public AdminQuestionDetail update(Long adminId, Long id, QuestionUpdateRequest request) {
        Question q = require(id);
        if (request == null) {
            throw ApiException.badRequest("INVALID_REQUEST", "Question payload is required");
        }
        PreparedQuestion prepared = prepare(request, q);
        QuestionSimilarityCheck check = preflightService.check(id, prepared.title(), prepared.quick(),
                prepared.detailed(), prepared.realWorld(), prepared.practicalExample(), prepared.codeExample(),
                prepared.tags());
        preflightService.requireAcknowledged(check, request.acknowledgeSimilar());

        Instant now = Instant.now();
        applyPrepared(q, prepared, request, now, prepared.status());
        q.setUpdatedAt(now);
        q.setSimilarityWarning(null);
        q = questionRepository.save(q);
        upsertAnswer(q.getId(), AnswerFormat.QUICK, prepared.quick());
        upsertAnswer(q.getId(), AnswerFormat.DETAILED, prepared.detailed());
        upsertAnswer(q.getId(), AnswerFormat.REAL_WORLD, prepared.realWorld());
        saveFollowUps(q.getId(), request.followUps());
        auditService.record(adminId, "QUESTION_UPDATED", "QUESTION", q.getId(),
                "status=" + q.getPublicationStatus() + ", frequentlyAsked=" + q.isFrequentlyAsked()
                        + (check.hasWarnings() ? ", similarityAcknowledged=true, matches=" + check.matches().size() : ""));
        return toDetail(q);
    }

    private record PreparedQuestion(
            String title, Long subjectId, Long topicId, Long subtopicId,
            Difficulty difficulty, ExperienceLevel experienceLevel, QuestionType questionType,
            String javaVersion, String springVersion, List<String> tags,
            String quick, String detailed, String realWorld,
            String practicalExample, String codeExample, String commonMistakes, String interviewerExpectations,
            boolean frequentlyAsked, String status, List<ReferenceDto> references
    ) {
    }

    private PreparedQuestion prepare(QuestionUpdateRequest request, Question existing) {
        Subject subject = subjectRepository.findById(request.subjectId() == null && existing != null
                        ? existing.getSubjectId() : request.subjectId())
                .orElseThrow(() -> ApiException.badRequest("INVALID_SUBJECT", "Subject does not exist"));
        Long topicId = request.topicId() != null ? request.topicId() : (existing == null ? null : existing.getTopicId());
        Topic topic = topicRepository.findById(topicId)
                .orElseThrow(() -> ApiException.badRequest("INVALID_TOPIC", "Topic does not exist"));
        if (!topic.getSubjectId().equals(subject.getId())) {
            throw ApiException.badRequest("TOPIC_SUBJECT_MISMATCH", "The selected topic does not belong to the selected subject");
        }
        Long subtopicId = request.subtopicId();
        if (subtopicId != null) {
            Subtopic subtopic = subtopicRepository.findById(subtopicId)
                    .orElseThrow(() -> ApiException.badRequest("INVALID_SUBTOPIC", "Subtopic does not exist"));
            if (!subtopic.getTopicId().equals(topic.getId())) {
                throw ApiException.badRequest("SUBTOPIC_TOPIC_MISMATCH", "The selected subtopic does not belong to the selected topic");
            }
        }
        String title = trimToNull(request.title());
        if (title == null || title.length() > 500) {
            throw ApiException.badRequest("INVALID_TITLE", "Title is required and must be at most 500 characters");
        }
        String quick = trimToNull(request.quick());
        String detailed = trimToNull(request.detailed());
        String realWorld = trimToNull(request.realWorld());
        boolean consolidated = existing != null && existing.getAnswersConsolidatedAt() != null;
        if (quick == null || (!consolidated && (detailed == null || realWorld == null))) {
            throw ApiException.badRequest("INCOMPLETE_ANSWERS",
                    consolidated
                            ? "The interview-ready answer is required"
                            : "Quick, detailed and real-world answers are all required");
        }
        Difficulty difficulty = parseEnum(Difficulty.class, request.difficulty(), Difficulty.MEDIUM, "difficulty");
        ExperienceLevel experience = parseEnum(ExperienceLevel.class, request.experienceLevel(), ExperienceLevel.MID, "experienceLevel");
        QuestionType type = parseEnum(QuestionType.class, request.questionType(), QuestionType.CONCEPTUAL, "questionType");
        String defaultStatus = existing == null ? "DRAFT" : existing.getPublicationStatus();
        String status = request.publicationStatus() == null || request.publicationStatus().isBlank()
                ? defaultStatus : request.publicationStatus().trim().toUpperCase(Locale.ROOT);
        if (!status.equals("DRAFT") && !status.equals("PUBLISHED")) {
            throw ApiException.badRequest("INVALID_PUBLICATION_STATUS", "publicationStatus must be DRAFT or PUBLISHED");
        }
        List<String> tags = request.tags() == null ? List.of() : request.tags().stream()
                .map(AdminQuestionService::trimToNull).filter(Objects::nonNull).distinct().limit(15).toList();
        List<ReferenceDto> references = new ArrayList<>();
        if (request.references() != null) {
            for (ReferenceDto ref : request.references()) {
                if (ref == null) continue;
                String rt = trimToNull(ref.title());
                String ru = trimToNull(ref.url());
                if (rt != null && ru != null && (ru.startsWith("https://") || ru.startsWith("http://"))) {
                    references.add(new ReferenceDto(rt, ru));
                }
            }
        }
        return new PreparedQuestion(title, subject.getId(), topic.getId(), subtopicId, difficulty, experience,
                type, trimToNull(request.javaVersion()), trimToNull(request.springVersion()), tags,
                quick, detailed, realWorld, trimToNull(request.practicalExample()),
                trimToNull(request.codeExample()), trimToNull(request.commonMistakes()),
                trimToNull(request.interviewerExpectations()), Boolean.TRUE.equals(request.frequentlyAsked()),
                status, references);
    }

    private void applyPrepared(Question q, PreparedQuestion prepared, QuestionUpdateRequest request,
                               Instant now, String status) {
        q.setTitle(prepared.title());
        q.setSubjectId(prepared.subjectId());
        q.setTopicId(prepared.topicId());
        q.setSubtopicId(prepared.subtopicId());
        q.setDifficulty(prepared.difficulty());
        q.setExperienceLevel(prepared.experienceLevel());
        q.setQuestionType(prepared.questionType());
        q.setJavaVersion(prepared.javaVersion());
        q.setSpringVersion(prepared.springVersion());
        q.setTags(prepared.tags().isEmpty() ? null : String.join(",", prepared.tags()));
        q.setPracticalExample(prepared.practicalExample());
        q.setCodeExample(prepared.codeExample());
        q.setCommonMistakes(prepared.commonMistakes());
        q.setInterviewerExpectations(prepared.interviewerExpectations());
        q.setFrequentlyAsked(prepared.frequentlyAsked());
        q.setPublicationStatus(status);
        q.setReferencesJson(json.write(prepared.references()));
    }

    private void saveFollowUps(Long questionId, List<FollowUpInput> followUps) {
        followUpRepository.deleteByQuestionId(questionId);
        List<FollowUpInput> inputs = followUps == null ? List.of() : followUps;
        int order = 1;
        for (FollowUpInput input : inputs) {
            if (input == null) continue;
            String prompt = trimToNull(input.prompt());
            String answer = trimToNull(input.answer());
            if (prompt == null || answer == null) continue;
            FollowUpQuestion fu = new FollowUpQuestion();
            fu.setQuestionId(questionId);
            fu.setPrompt(prompt);
            fu.setAnswer(answer);
            fu.setSortOrder(order++);
            followUpRepository.save(fu);
        }
    }

    @Transactional
    public AdminQuestionDetail setPublicationStatus(Long adminId, Long id, String publicationStatus) {
        Question q = require(id);
        if (q.isArchived()) {
            throw ApiException.badRequest("QUESTION_ARCHIVED", "Restore this archived question before changing its publication status");
        }
        String status = publicationStatus == null ? "" : publicationStatus.trim().toUpperCase(Locale.ROOT);
        if (!status.equals("DRAFT") && !status.equals("PUBLISHED")) {
            throw ApiException.badRequest("INVALID_PUBLICATION_STATUS", "publicationStatus must be DRAFT or PUBLISHED");
        }
        q.setPublicationStatus(status);
        q.setUpdatedAt(Instant.now());
        q = questionRepository.save(q);
        auditService.record(adminId, "PUBLISHED".equals(status) ? "QUESTION_PUBLISHED" : "QUESTION_UNPUBLISHED",
                "QUESTION", q.getId(), q.getSlug());
        return toDetail(q);
    }

    @Transactional
    public void delete(Long adminId, Long id) {
        Question q = require(id);
        String slug = q.getSlug();
        questionRepository.delete(q);
        auditService.record(adminId, "QUESTION_DELETED", "QUESTION", id, slug);
    }

    private Question require(Long id) {
        return questionRepository.findById(id).orElseThrow(() -> ApiException.notFound("Question"));
    }

    private AdminQuestionDetail toDetail(Question q) {
        Subject subject = subjectRepository.findById(q.getSubjectId()).orElse(null);
        Topic topic = topicRepository.findById(q.getTopicId()).orElse(null);
        Subtopic subtopic = q.getSubtopicId() == null ? null : subtopicRepository.findById(q.getSubtopicId()).orElse(null);
        Map<AnswerFormat, String> answers = answerRepository.findByQuestionId(q.getId()).stream()
                .collect(Collectors.toMap(QuestionAnswer::getAnswerFormat, QuestionAnswer::getContent, (a, b) -> a));
        List<FollowUpDto> followUps = followUpRepository.findByQuestionIdOrderBySortOrderAsc(q.getId()).stream()
                .map(f -> new FollowUpDto(f.getPrompt(), f.getAnswer())).toList();
        List<ReferenceDto> references = json.read(q.getReferencesJson(),
                new TypeReference<List<ReferenceDto>>() {}, List.of());
        return new AdminQuestionDetail(q.getId(), q.getSlug(), q.getTitle(), q.getSubjectId(),
                subject == null ? null : subject.getSlug(), subject == null ? null : subject.getTitle(),
                q.getTopicId(), topic == null ? null : topic.getSlug(), topic == null ? null : topic.getTitle(),
                q.getSubtopicId(), subtopic == null ? null : subtopic.getTitle(),
                q.getDifficulty().name(), q.getExperienceLevel().name(), q.getQuestionType().name(),
                q.getJavaVersion(), q.getSpringVersion(), json.stringList(q.getTags()),
                new AnswerDto(answers.get(AnswerFormat.QUICK), answers.get(AnswerFormat.DETAILED),
                        answers.get(AnswerFormat.REAL_WORLD)),
                q.getPracticalExample(), q.getCodeExample(), q.getCommonMistakes(),
                q.getInterviewerExpectations(), followUps, references, q.getPublicationStatus(),
                q.isFrequentlyAsked(), q.getSourceResourceId(), q.getIngestionJobId(), q.getCreatedAt(), q.getUpdatedAt(),
                q.getSimilarityWarning(), q.getArchivedAt(), q.getArchivedByRunId(), q.getArchiveReason(),
                q.getAnswersConsolidatedAt());
    }

    private void upsertAnswer(Long questionId, AnswerFormat format, String content) {
        QuestionAnswer answer = answerRepository.findByQuestionIdAndAnswerFormat(questionId, format)
                .orElseGet(QuestionAnswer::new);
        answer.setQuestionId(questionId);
        answer.setAnswerFormat(format);
        answer.setContent(content == null ? "" : content);
        answerRepository.save(answer);
    }

    private <E extends Enum<E>> E parseEnum(Class<E> type, String value, E fallback, String field) {
        if (value == null || value.isBlank()) return fallback;
        try {
            return Enum.valueOf(type, value.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw ApiException.badRequest("INVALID_" + field.toUpperCase(Locale.ROOT),
                    "Unknown " + field + ": " + value);
        }
    }

    private static String slugify(String value) {
        if (value == null) return "question";
        String slug = value.toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "-")
                .replaceAll("^-+|-+$", "");
        if (slug.isBlank()) slug = "question";
        return slug.length() > 170 ? slug.substring(0, 170).replaceAll("-+$", "") : slug;
    }

    private static String trimToNull(String value) {
        if (value == null) return null;
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
