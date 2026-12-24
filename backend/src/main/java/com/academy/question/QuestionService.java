package com.academy.question;

import com.academy.common.ApiException;
import com.academy.common.JsonUtils;
import com.academy.common.enums.AnswerFormat;
import com.academy.common.enums.Difficulty;
import com.academy.common.enums.EntityType;
import com.academy.common.enums.ExperienceLevel;
import com.academy.common.enums.ProgressStatus;
import com.academy.common.enums.QuestionType;
import com.academy.learning.ProgressDto;
import com.academy.learning.ProgressService;
import com.academy.learning.UserProgress;
import com.academy.learning.UserProgressRepository;
import com.academy.question.QuestionDtos.*;
import com.academy.user.BookmarkRepository;
import com.academy.user.PersonalNote;
import com.academy.user.PersonalNoteRepository;
import com.fasterxml.jackson.core.type.TypeReference;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class QuestionService {

    private final SubjectRepository subjectRepository;
    private final TopicRepository topicRepository;
    private final SubtopicRepository subtopicRepository;
    private final QuestionRepository questionRepository;
    private final QuestionAnswerRepository answerRepository;
    private final FollowUpQuestionRepository followUpRepository;
    private final QuestionRelationRepository relationRepository;
    private final UserProgressRepository progressRepository;
    private final BookmarkRepository bookmarkRepository;
    private final PersonalNoteRepository noteRepository;
    private final ProgressService progressService;
    private final JsonUtils json;

    public QuestionService(SubjectRepository subjectRepository, TopicRepository topicRepository,
                           SubtopicRepository subtopicRepository, QuestionRepository questionRepository,
                           QuestionAnswerRepository answerRepository, FollowUpQuestionRepository followUpRepository,
                           QuestionRelationRepository relationRepository, UserProgressRepository progressRepository,
                           BookmarkRepository bookmarkRepository, PersonalNoteRepository noteRepository,
                           ProgressService progressService, JsonUtils json) {
        this.subjectRepository = subjectRepository;
        this.topicRepository = topicRepository;
        this.subtopicRepository = subtopicRepository;
        this.questionRepository = questionRepository;
        this.answerRepository = answerRepository;
        this.followUpRepository = followUpRepository;
        this.relationRepository = relationRepository;
        this.progressRepository = progressRepository;
        this.bookmarkRepository = bookmarkRepository;
        this.noteRepository = noteRepository;
        this.progressService = progressService;
        this.json = json;
    }

    @Transactional(readOnly = true)
    public List<SubjectSummary> getSubjects(Long userId) {
        List<Subject> subjects = subjectRepository.findAllByOrderBySortOrderAsc();
        List<Topic> topics = topicRepository.findAllByOrderBySubjectIdAscSortOrderAsc();
        List<Question> questions = questionRepository.findAll();
        Map<Long, ProgressStatus> progress = progressStatusByEntity(userId);

        for (Question q : questions) {
            progress.computeIfAbsent(q.getId(), k -> ProgressStatus.NOT_STARTED);
        }
        Map<Long, List<Question>> questionsBySubject = questions.stream()
                .collect(Collectors.groupingBy(Question::getSubjectId));
        Map<Long, Long> topicCounts = topics.stream().collect(Collectors.groupingBy(Topic::getSubjectId, Collectors.counting()));

        List<SubjectSummary> result = new ArrayList<>();
        for (Subject s : subjects) {
            List<Question> subjectQuestions = questionsBySubject.getOrDefault(s.getId(), List.of());
            long attempted = subjectQuestions.stream().filter(q -> progress.get(q.getId()) != ProgressStatus.NOT_STARTED).count();
            long mastered = subjectQuestions.stream().filter(q -> progress.get(q.getId()) == ProgressStatus.MASTERED).count();
            result.add(new SubjectSummary(s.getId(), s.getSlug(), s.getTitle(), s.getDescription(), s.getCategory(),
                    s.getIcon(), s.getColor(), topicCounts.getOrDefault(s.getId(), 0L), subjectQuestions.size(), attempted, mastered));
        }
        return result;
    }

    @Transactional(readOnly = true)
    public SubjectDetail getSubject(Long userId, String slug) {
        Subject subject = subjectRepository.findBySlug(slug)
                .orElseThrow(() -> ApiException.notFound("Subject"));
        List<Topic> topics = topicRepository.findBySubjectIdOrderBySortOrderAsc(subject.getId());
        List<Long> topicIds = topics.stream().map(Topic::getId).toList();
        List<Subtopic> subtopics = topicIds.isEmpty() ? List.of() : subtopicRepository.findByTopicIdInOrderBySortOrderAsc(topicIds);
        Map<Long, List<Subtopic>> subtopicsByTopic = subtopics.stream().collect(Collectors.groupingBy(Subtopic::getTopicId));

        List<Question> questions = questionRepository.findBySubjectIdOrderBySortOrderAscIdAsc(subject.getId());
        Map<Long, ProgressStatus> progress = progressStatusByEntity(userId);
        Map<Long, List<Question>> questionsByTopic = questions.stream().collect(Collectors.groupingBy(Question::getTopicId));

        List<TopicDto> topicDtos = new ArrayList<>();
        long attemptedSubject = 0;
        long masteredSubject = 0;
        for (Topic t : topics) {
            List<Question> tq = questionsByTopic.getOrDefault(t.getId(), List.of());
            long attempted = tq.stream().filter(q -> progress.getOrDefault(q.getId(), ProgressStatus.NOT_STARTED) != ProgressStatus.NOT_STARTED).count();
            long mastered = tq.stream().filter(q -> progress.getOrDefault(q.getId(), ProgressStatus.NOT_STARTED) == ProgressStatus.MASTERED).count();
            attemptedSubject += attempted;
            masteredSubject += mastered;
            List<SubtopicDto> subs = subtopicsByTopic.getOrDefault(t.getId(), List.of()).stream()
                    .map(s -> new SubtopicDto(s.getId(), s.getSlug(), s.getTitle(), s.getDescription())).toList();
            topicDtos.add(new TopicDto(t.getId(), t.getSlug(), t.getTitle(), t.getDescription(), t.getLevel(),
                    tq.size(), attempted, mastered, subs));
        }
        SubjectSummary summary = new SubjectSummary(subject.getId(), subject.getSlug(), subject.getTitle(),
                subject.getDescription(), subject.getCategory(), subject.getIcon(), subject.getColor(),
                topics.size(), questions.size(), attemptedSubject, masteredSubject);
        return new SubjectDetail(summary, topicDtos);
    }

    @Transactional(readOnly = true)
    public com.academy.common.PageResponse<QuestionSummary> search(Long userId, String subjectSlug, Long topicId, Long subtopicId, Difficulty difficulty,
                                        ExperienceLevel experienceLevel, QuestionType type, String statusFilter,
                                        Boolean bookmarked, String search, int page, int size, String sort) {
        Long subjectId = null;
        Subject subject = null;
        if (subjectSlug != null && !subjectSlug.isBlank()) {
            subject = subjectRepository.findBySlug(subjectSlug).orElseThrow(() -> ApiException.notFound("Subject"));
            subjectId = subject.getId();
        }
        Map<Long, ProgressStatus> progress = progressStatusByEntity(userId);
        Set<Long> bookmarkedIds = bookmarkRepository.findByUserIdAndEntityTypeOrderByCreatedAtDesc(userId, EntityType.QUESTION)
                .stream().map(b -> b.getEntityId()).collect(Collectors.toSet());

        Long finalSubjectId = subjectId;
        Specification<Question> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (finalSubjectId != null) predicates.add(cb.equal(root.get("subjectId"), finalSubjectId));
            if (topicId != null) predicates.add(cb.equal(root.get("topicId"), topicId));
            if (subtopicId != null) predicates.add(cb.equal(root.get("subtopicId"), subtopicId));
            if (difficulty != null) predicates.add(cb.equal(root.get("difficulty"), difficulty));
            if (experienceLevel != null) predicates.add(cb.equal(root.get("experienceLevel"), experienceLevel));
            if (type != null) predicates.add(cb.equal(root.get("questionType"), type));
            if (search != null && !search.isBlank()) {
                String like = "%" + search.trim().toLowerCase(Locale.ROOT) + "%";
                predicates.add(cb.or(cb.like(cb.lower(root.get("title")), like),
                        cb.like(cb.lower(root.get("tags")), like)));
            }
            if (Boolean.TRUE.equals(bookmarked)) {
                if (bookmarkedIds.isEmpty()) predicates.add(cb.disjunction());
                else predicates.add(root.get("id").in(bookmarkedIds));
            }
            if (statusFilter != null && !statusFilter.isBlank()) {
                ProgressStatus desired;
                try {
                    desired = ProgressStatus.valueOf(statusFilter.trim().toUpperCase(Locale.ROOT));
                } catch (IllegalArgumentException ex) {
                    throw ApiException.badRequest("INVALID_STATUS", "Unknown progress status: " + statusFilter);
                }
                if (desired == ProgressStatus.NOT_STARTED) {
                    Set<Long> started = progress.entrySet().stream()
                            .filter(e -> e.getValue() != ProgressStatus.NOT_STARTED)
                            .map(Map.Entry::getKey).collect(Collectors.toSet());
                    if (!started.isEmpty()) predicates.add(cb.not(root.get("id").in(started)));
                } else {
                    Set<Long> matching = progress.entrySet().stream()
                            .filter(e -> e.getValue() == desired)
                            .map(Map.Entry::getKey).collect(Collectors.toSet());
                    if (matching.isEmpty()) predicates.add(cb.disjunction());
                    else predicates.add(root.get("id").in(matching));
                }
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };

        Sort sorting = switch (sort == null ? "order" : sort.toLowerCase(Locale.ROOT)) {
            case "newest" -> Sort.by(Sort.Direction.DESC, "createdAt").and(Sort.by(Sort.Direction.DESC, "id"));
            case "title" -> Sort.by(Sort.Direction.ASC, "title");
            default -> Sort.by(Sort.Direction.ASC, "sortOrder").and(Sort.by(Sort.Direction.ASC, "id"));
        };
        int safeSize = Math.min(Math.max(size, 1), 100);
        Pageable pageable = PageRequest.of(Math.max(page, 0), safeSize, sorting);
        Page<Question> result = questionRepository.findAll(spec, pageable);

        Map<Long, Subject> subjects = subjectRepository.findAll().stream().collect(Collectors.toMap(Subject::getId, Function.identity()));
        Map<Long, Topic> topics = topicRepository.findAll().stream().collect(Collectors.toMap(Topic::getId, Function.identity()));
        Map<Long, Subtopic> subtopics = subtopicRepository.findAll().stream().collect(Collectors.toMap(Subtopic::getId, Function.identity()));
        Set<Long> noteIds = noteRepository.findByUserIdOrderByUpdatedAtDesc(userId).stream()
                .filter(n -> n.getEntityType() == EntityType.QUESTION).map(PersonalNote::getEntityId).collect(Collectors.toSet());

        Page<QuestionSummary> mapped = result.map(q -> {
            Subject s = subjects.get(q.getSubjectId());
            Topic t = topics.get(q.getTopicId());
            Subtopic sub = q.getSubtopicId() == null ? null : subtopics.get(q.getSubtopicId());
            ProgressStatus ps = progress.getOrDefault(q.getId(), ProgressStatus.NOT_STARTED);
            return new QuestionSummary(q.getId(), q.getSlug(), q.getTitle(), s == null ? null : s.getSlug(),
                    s == null ? null : s.getTitle(), q.getTopicId(), t == null ? null : t.getTitle(),
                    sub == null ? null : sub.getTitle(), q.getDifficulty(), q.getExperienceLevel(), q.getQuestionType(),
                    json.stringList(q.getTags()), q.getJavaVersion(), q.getSpringVersion(), ps,
                    bookmarkedIds.contains(q.getId()), noteIds.contains(q.getId()));
        });
        return com.academy.common.PageResponse.from(mapped);
    }

    @Transactional(readOnly = true)
    public QuestionDetail getQuestion(Long userId, String idOrSlug) {
        Question q = resolveQuestion(idOrSlug);
        Subject subject = subjectRepository.findById(q.getSubjectId()).orElse(null);
        Topic topic = topicRepository.findById(q.getTopicId()).orElse(null);
        Subtopic subtopic = q.getSubtopicId() == null ? null : subtopicRepository.findById(q.getSubtopicId()).orElse(null);

        Map<AnswerFormat, String> answers = answerRepository.findByQuestionId(q.getId()).stream()
                .collect(Collectors.toMap(QuestionAnswer::getAnswerFormat, QuestionAnswer::getContent, (a, b) -> a));
        AnswerDto answerDto = new AnswerDto(answers.get(AnswerFormat.QUICK), answers.get(AnswerFormat.DETAILED),
                answers.get(AnswerFormat.REAL_WORLD));
        List<FollowUpDto> followUps = followUpRepository.findByQuestionIdOrderBySortOrderAsc(q.getId()).stream()
                .map(f -> new FollowUpDto(f.getPrompt(), f.getAnswer())).toList();
        List<RelatedQuestionDto> related = relatedQuestions(q.getId());
        List<ReferenceDto> references = json.read(q.getReferencesJson(), new TypeReference<List<ReferenceDto>>() {}, List.of());
        ProgressDto progress = progressService.getProgress(userId, EntityType.QUESTION, q.getId());
        boolean bookmarked = bookmarkRepository.existsByUserIdAndEntityTypeAndEntityId(userId, EntityType.QUESTION, q.getId());
        String note = noteRepository.findByUserIdAndEntityTypeAndEntityId(userId, EntityType.QUESTION, q.getId())
                .map(PersonalNote::getContent).orElse(null);

        return new QuestionDetail(q.getId(), q.getSlug(), q.getTitle(), q.getSubjectId(),
                subject == null ? null : subject.getSlug(), subject == null ? null : subject.getTitle(),
                q.getTopicId(), topic == null ? null : topic.getSlug(), topic == null ? null : topic.getTitle(),
                q.getSubtopicId(), subtopic == null ? null : subtopic.getTitle(),
                q.getDifficulty(), q.getExperienceLevel(), q.getQuestionType(), q.getJavaVersion(), q.getSpringVersion(),
                json.stringList(q.getTags()), answerDto, q.getPracticalExample(), q.getCodeExample(),
                q.getCommonMistakes(), q.getInterviewerExpectations(), followUps, related, references,
                progress, bookmarked, note);
    }

    @Transactional(readOnly = true)
    public AdjacentQuestions getAdjacent(String idOrSlug) {
        Question q = resolveQuestion(idOrSlug);
        Pageable one = PageRequest.of(0, 1);
        List<Question> next = questionRepository.findNextInSubject(q.getSubjectId(), q.getSortOrder(), q.getId(), one);
        List<Question> previous = questionRepository.findPreviousInSubject(q.getSubjectId(), q.getSortOrder(), q.getId(), one);
        Question n = next.isEmpty() ? null : next.get(0);
        Question p = previous.isEmpty() ? null : previous.get(0);
        return new AdjacentQuestions(p == null ? null : p.getId(), p == null ? null : p.getSlug(),
                n == null ? null : n.getId(), n == null ? null : n.getSlug());
    }

    @Transactional
    public ProgressDto recordAttempt(Long userId, String idOrSlug, AttemptRequest request) {
        Question q = resolveQuestion(idOrSlug);
        return progressService.recordQuestionAttempt(userId, q.getId(), new ProgressService.AttemptCommand(
                request.rating(), request.confidence(), request.answerText(), request.timeSpentSeconds(), "SELF_ASSESSMENT"));
    }

    @Transactional
    public ProgressDto updateProgress(Long userId, String idOrSlug, ProgressUpdateRequest request) {
        Question q = resolveQuestion(idOrSlug);
        return progressService.setStatus(userId, EntityType.QUESTION, q.getId(), request.status(), request.confidence());
    }

    public Question resolveQuestion(String idOrSlug) {
        try {
            Long id = Long.valueOf(idOrSlug);
            return questionRepository.findById(id).orElseThrow(() -> ApiException.notFound("Question"));
        } catch (NumberFormatException ex) {
            return questionRepository.findBySlug(idOrSlug).orElseThrow(() -> ApiException.notFound("Question"));
        }
    }

    private List<RelatedQuestionDto> relatedQuestions(Long questionId) {
        List<QuestionRelation> relations = relationRepository.findAllTouching(questionId);
        Set<Long> ids = new LinkedHashSet<>();
        for (QuestionRelation r : relations) {
            if (r.getQuestionId().equals(questionId)) ids.add(r.getRelatedQuestionId());
            else ids.add(r.getQuestionId());
        }
        if (ids.isEmpty()) return List.of();
        return questionRepository.findByIdIn(ids).stream()
                .sorted(Comparator.comparing(Question::getSortOrder).thenComparing(Question::getId))
                .map(q -> new RelatedQuestionDto(q.getId(), q.getSlug(), q.getTitle(), q.getDifficulty()))
                .toList();
    }

    private Map<Long, ProgressStatus> progressStatusByEntity(Long userId) {
        Map<Long, ProgressStatus> map = new HashMap<>();
        for (UserProgress p : progressRepository.findByUserIdAndEntityType(userId, EntityType.QUESTION)) {
            map.put(p.getEntityId(), p.getStatus());
        }
        return map;
    }
}
