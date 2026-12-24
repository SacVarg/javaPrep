package com.academy.search;

import com.academy.coding.CodingProblem;
import com.academy.coding.CodingProblemRepository;
import com.academy.common.JsonUtils;
import com.academy.common.PageResponse;
import com.academy.common.enums.EntityType;
import com.academy.common.enums.AnswerFormat;
import com.academy.question.*;
import com.academy.resource.LearningResource;
import com.academy.resource.LearningResourceRepository;
import com.academy.scenario.ProductionScenario;
import com.academy.scenario.ProductionScenarioRepository;
import com.academy.systemdesign.SystemDesignProblem;
import com.academy.systemdesign.SystemDesignProblemRepository;
import com.academy.user.BookmarkService;
import com.academy.user.BookmarkService.BookmarkItem;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.stream.Collectors;

@Service
public class SearchService {

    public record SearchResult(String type, Long id, String slug, String title, String snippet, String subject,
                               String difficulty, String route) {
    }

    private static final Set<String> VALID_TYPES = Set.of("ALL", "QUESTION", "CODING", "SYSTEM_DESIGN", "SCENARIO",
            "RESOURCE", "BOOKMARK", "TOPIC");

    private final QuestionRepository questionRepository;
    private final QuestionAnswerRepository answerRepository;
    private final SubjectRepository subjectRepository;
    private final TopicRepository topicRepository;
    private final CodingProblemRepository codingRepository;
    private final SystemDesignProblemRepository designRepository;
    private final ProductionScenarioRepository scenarioRepository;
    private final LearningResourceRepository resourceRepository;
    private final BookmarkService bookmarkService;
    private final JsonUtils json;

    public SearchService(QuestionRepository questionRepository, QuestionAnswerRepository answerRepository,
                         SubjectRepository subjectRepository, TopicRepository topicRepository,
                         CodingProblemRepository codingRepository, SystemDesignProblemRepository designRepository,
                         ProductionScenarioRepository scenarioRepository, LearningResourceRepository resourceRepository,
                         BookmarkService bookmarkService, JsonUtils json) {
        this.questionRepository = questionRepository;
        this.answerRepository = answerRepository;
        this.subjectRepository = subjectRepository;
        this.topicRepository = topicRepository;
        this.codingRepository = codingRepository;
        this.designRepository = designRepository;
        this.scenarioRepository = scenarioRepository;
        this.resourceRepository = resourceRepository;
        this.bookmarkService = bookmarkService;
        this.json = json;
    }

    @Transactional(readOnly = true)
    public PageResponse<SearchResult> search(Long userId, String query, String type, int page, int size) {
        String q = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        if (q.length() < 2) {
            return PageResponse.slice(List.of(), page, size);
        }
        String filter = type == null || type.isBlank() ? "ALL" : type.trim().toUpperCase(Locale.ROOT);
        if (!VALID_TYPES.contains(filter)) {
            filter = "ALL";
        }
        List<SearchResult> results = new ArrayList<>();
        if (filter.equals("ALL") || filter.equals("QUESTION")) results.addAll(searchQuestions(q));
        if (filter.equals("ALL") || filter.equals("CODING")) results.addAll(searchCoding(q));
        if (filter.equals("ALL") || filter.equals("SYSTEM_DESIGN")) results.addAll(searchDesign(q));
        if (filter.equals("ALL") || filter.equals("SCENARIO")) results.addAll(searchScenarios(q));
        if (filter.equals("ALL") || filter.equals("RESOURCE")) results.addAll(searchResources(q));
        if (filter.equals("ALL") || filter.equals("BOOKMARK")) results.addAll(searchBookmarks(userId, q));
        if (filter.equals("ALL") || filter.equals("TOPIC")) results.addAll(searchTopics(q));
        return PageResponse.slice(results, page, size);
    }

    private List<SearchResult> searchQuestions(String q) {
        Map<Long, String> subjectTitles = subjectRepository.findAll().stream()
                .collect(Collectors.toMap(Subject::getId, Subject::getTitle));
        List<Question> matches = questionRepository.findByPublicationStatus(QuestionService.PUBLISHED).stream()
                .filter(x -> contains(x.getTitle(), q) || contains(x.getTags(), q) || contains(x.getCodeExample(), q))
                .limit(20).toList();
        Map<Long, String> quickAnswers = answerRepository.findByQuestionIdIn(matches.stream().map(Question::getId).toList())
                .stream().filter(a -> a.getAnswerFormat() == AnswerFormat.QUICK)
                .collect(Collectors.toMap(QuestionAnswer::getQuestionId, QuestionAnswer::getContent, (a, b) -> a));
        return matches.stream().map(x -> new SearchResult("QUESTION", x.getId(), x.getSlug(), x.getTitle(),
                snippet(quickAnswers.get(x.getId()), 170), subjectTitles.get(x.getSubjectId()), x.getDifficulty().name(),
                "/questions/" + x.getSlug())).toList();
    }

    private List<SearchResult> searchCoding(String q) {
        return codingRepository.findAllByOrderBySortOrderAsc().stream()
                .filter(x -> contains(x.getTitle(), q) || contains(x.getTopic(), q) || contains(x.getTags(), q)
                        || contains(x.getDescription(), q))
                .limit(20)
                .map(x -> new SearchResult("CODING", x.getId(), x.getSlug(), x.getTitle(), snippet(x.getDescription(), 170),
                        "Coding · " + x.getTopic(), x.getDifficulty().name(), "/coding/" + x.getSlug()))
                .toList();
    }

    private List<SearchResult> searchDesign(String q) {
        return designRepository.findAllByOrderBySortOrderAsc().stream()
                .filter(x -> contains(x.getTitle(), q) || contains(x.getSummary(), q) || contains(x.getPatternsJson(), q))
                .limit(20)
                .map(x -> new SearchResult("SYSTEM_DESIGN", x.getId(), x.getSlug(), x.getTitle(), snippet(x.getSummary(), 170),
                        x.getCategory() + " System Design", x.getDifficulty().name(), "/system-design/" + x.getSlug()))
                .toList();
    }

    private List<SearchResult> searchScenarios(String q) {
        return scenarioRepository.findAll().stream()
                .filter(x -> contains(x.getTitle(), q) || contains(x.getSummary(), q) || contains(x.getTags(), q)
                        || contains(x.getCategory(), q))
                .limit(20)
                .map(x -> new SearchResult("SCENARIO", x.getId(), x.getSlug(), x.getTitle(), snippet(x.getSummary(), 170),
                        "Scenario · " + x.getCategory(), x.getDifficulty().name(), "/scenarios/" + x.getSlug()))
                .toList();
    }

    private List<SearchResult> searchResources(String q) {
        return resourceRepository.findAllByOrderByCreatedAtDesc().stream()
                .filter(x -> contains(x.getTitle(), q) || contains(x.getPublisher(), q) || contains(x.getSummary(), q)
                        || contains(x.getTopicLabel(), q))
                .limit(15)
                .map(x -> new SearchResult("RESOURCE", x.getId(), null, x.getTitle(), snippet(x.getSummary(), 170),
                        x.getPublisher(), x.getSourceType().name(), "/resources?resource=" + x.getId()))
                .toList();
    }

    private List<SearchResult> searchBookmarks(Long userId, String q) {
        return bookmarkService.listBookmarks(userId, null, q, 0, 15).content().stream()
                .map(b -> new SearchResult("BOOKMARK", b.entityId(), b.slug(), b.title(),
                        b.subtitle(), "Bookmark · " + friendly(b.entityType()), b.difficulty(), routeFor(b)))
                .toList();
    }

    private List<SearchResult> searchTopics(String q) {
        Map<Long, Subject> subjects = subjectRepository.findAll().stream().collect(Collectors.toMap(Subject::getId, s -> s));
        return topicRepository.findAll().stream()
                .filter(t -> contains(t.getTitle(), q) || contains(t.getDescription(), q))
                .limit(15)
                .map(t -> {
                    Subject s = subjects.get(t.getSubjectId());
                    String subjectSlug = s == null ? "" : s.getSlug();
                    return new SearchResult("TOPIC", t.getId(), t.getSlug(), t.getTitle(), snippet(t.getDescription(), 170),
                            s == null ? "Topic" : s.getTitle(), t.getLevel(), "/subjects/" + subjectSlug + "?topicId=" + t.getId());
                }).toList();
    }

    private String routeFor(BookmarkItem b) {
        String slug = b.slug();
        return switch (b.entityType()) {
            case QUESTION -> "/questions/" + slug;
            case CODING_PROBLEM -> "/coding/" + slug;
            case SYSTEM_DESIGN -> "/system-design/" + slug;
            case SCENARIO -> "/scenarios/" + slug;
            case SQL_EXERCISE -> "/subjects/database-sql?sql=" + slug;
            case RESOURCE -> "/resources?resource=" + b.entityId();
        };
    }

    private String friendly(EntityType type) {
        return type.name().toLowerCase(Locale.ROOT).replace('_', ' ');
    }

    private boolean contains(String text, String needle) {
        return text != null && text.toLowerCase(Locale.ROOT).contains(needle);
    }

    private String snippet(String text, int max) {
        if (text == null) return "";
        String clean = text.replaceAll("\\s+", " ").trim();
        return clean.length() <= max ? clean : clean.substring(0, max - 1) + "…";
    }
}
