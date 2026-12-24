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
    private final JsonUtils json;
    private final AuditService auditService;

    public AdminQuestionService(QuestionRepository questionRepository, SubjectRepository subjectRepository,
                                TopicRepository topicRepository, SubtopicRepository subtopicRepository,
                                QuestionAnswerRepository answerRepository, FollowUpQuestionRepository followUpRepository,
                                JsonUtils json, AuditService auditService) {
        this.questionRepository = questionRepository;
        this.subjectRepository = subjectRepository;
        this.topicRepository = topicRepository;
        this.subtopicRepository = subtopicRepository;
        this.answerRepository = answerRepository;
        this.followUpRepository = followUpRepository;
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
                            q.getIngestionJobId(), q.getCreatedAt(), q.getUpdatedAt());
                })
                .toList();
    }

    @Transactional(readOnly = true)
    public AdminQuestionDetail get(Long id) {
        return toDetail(require(id));
    }

    @Transactional
    public AdminQuestionDetail update(Long adminId, Long id, QuestionUpdateRequest request) {
        Question q = require(id);
        Subject subject = subjectRepository.findById(request.subjectId() == null ? q.getSubjectId() : request.subjectId())
                .orElseThrow(() -> ApiException.badRequest("INVALID_SUBJECT", "Subject does not exist"));
        Long topicId = request.topicId() != null ? request.topicId() : q.getTopicId();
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
        if (quick == null || detailed == null || realWorld == null) {
            throw ApiException.badRequest("INCOMPLETE_ANSWERS",
                    "Quick, detailed and real-world answers are all required");
        }
        Difficulty difficulty = parseEnum(Difficulty.class, request.difficulty(), Difficulty.MEDIUM, "difficulty");
        ExperienceLevel experience = parseEnum(ExperienceLevel.class, request.experienceLevel(), ExperienceLevel.MID, "experienceLevel");
        QuestionType type = parseEnum(QuestionType.class, request.questionType(), QuestionType.CONCEPTUAL, "questionType");
        String status = request.publicationStatus() == null || request.publicationStatus().isBlank()
                ? q.getPublicationStatus() : request.publicationStatus().trim().toUpperCase(Locale.ROOT);
        if (!status.equals("DRAFT") && !status.equals("PUBLISHED")) {
            throw ApiException.badRequest("INVALID_PUBLICATION_STATUS", "publicationStatus must be DRAFT or PUBLISHED");
        }

        q.setTitle(title);
        q.setSubjectId(subject.getId());
        q.setTopicId(topic.getId());
        q.setSubtopicId(subtopicId);
        q.setDifficulty(difficulty);
        q.setExperienceLevel(experience);
        q.setQuestionType(type);
        q.setJavaVersion(trimToNull(request.javaVersion()));
        q.setSpringVersion(trimToNull(request.springVersion()));
        List<String> tags = request.tags() == null ? List.of() : request.tags().stream()
                .map(AdminQuestionService::trimToNull).filter(Objects::nonNull).distinct().limit(15).toList();
        q.setTags(tags.isEmpty() ? null : String.join(",", tags));
        q.setPracticalExample(trimToNull(request.practicalExample()));
        q.setCodeExample(trimToNull(request.codeExample()));
        q.setCommonMistakes(trimToNull(request.commonMistakes()));
        q.setInterviewerExpectations(trimToNull(request.interviewerExpectations()));
        q.setFrequentlyAsked(Boolean.TRUE.equals(request.frequentlyAsked()));
        q.setPublicationStatus(status);
        q.setUpdatedAt(Instant.now());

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
        q.setReferencesJson(json.write(references));
        q = questionRepository.save(q);

        upsertAnswer(q.getId(), AnswerFormat.QUICK, quick);
        upsertAnswer(q.getId(), AnswerFormat.DETAILED, detailed);
        upsertAnswer(q.getId(), AnswerFormat.REAL_WORLD, realWorld);

        followUpRepository.deleteByQuestionId(q.getId());
        List<FollowUpInput> followUps = request.followUps() == null ? List.of() : request.followUps();
        int order = 1;
        for (FollowUpInput input : followUps) {
            if (input == null) continue;
            String prompt = trimToNull(input.prompt());
            String answer = trimToNull(input.answer());
            if (prompt == null || answer == null) continue;
            FollowUpQuestion fu = new FollowUpQuestion();
            fu.setQuestionId(q.getId());
            fu.setPrompt(prompt);
            fu.setAnswer(answer);
            fu.setSortOrder(order++);
            followUpRepository.save(fu);
        }
        auditService.record(adminId, "QUESTION_UPDATED", "QUESTION", q.getId(),
                "status=" + status + ", frequentlyAsked=" + q.isFrequentlyAsked());
        return toDetail(q);
    }

    @Transactional
    public AdminQuestionDetail setPublicationStatus(Long adminId, Long id, String publicationStatus) {
        Question q = require(id);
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
                q.isFrequentlyAsked(), q.getSourceResourceId(), q.getIngestionJobId(), q.getCreatedAt(), q.getUpdatedAt());
    }

    private void upsertAnswer(Long questionId, AnswerFormat format, String content) {
        QuestionAnswer answer = answerRepository.findByQuestionIdAndAnswerFormat(questionId, format)
                .orElseGet(QuestionAnswer::new);
        answer.setQuestionId(questionId);
        answer.setAnswerFormat(format);
        answer.setContent(content);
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

    private static String trimToNull(String value) {
        if (value == null) return null;
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
