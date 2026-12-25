package com.academy.question;

import com.academy.common.ApiException;
import com.academy.common.JsonUtils;
import com.academy.common.enums.AnswerFormat;
import com.academy.question.AdminQuestionDtos.ClassificationSuggestion;
import com.academy.question.AdminQuestionDtos.QuestionSimilarityCheck;
import com.academy.question.AdminQuestionDtos.SimilarQuestionMatch;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Shared preflight checks for admin question creation/editing:
 * runs the same normalization, similarity and taxonomy rules as bank cleanup.
 * Callers show the matches and let the admin choose "distinct" (acknowledged)
 * or edit/delete the existing question; nothing is rejected solely for being similar.
 */
@Service
public class QuestionPreflightService {

    private final QuestionRepository questionRepository;
    private final QuestionAnswerRepository answerRepository;
    private final SubjectRepository subjectRepository;
    private final TopicRepository topicRepository;
    private final QuestionSimilarityAnalyzer similarityAnalyzer;
    private final QuestionTaxonomyClassifier taxonomyClassifier;
    private final JsonUtils json;

    public QuestionPreflightService(QuestionRepository questionRepository,
                                    QuestionAnswerRepository answerRepository,
                                    SubjectRepository subjectRepository,
                                    TopicRepository topicRepository,
                                    QuestionSimilarityAnalyzer similarityAnalyzer,
                                    QuestionTaxonomyClassifier taxonomyClassifier,
                                    JsonUtils json) {
        this.questionRepository = questionRepository;
        this.answerRepository = answerRepository;
        this.subjectRepository = subjectRepository;
        this.topicRepository = topicRepository;
        this.similarityAnalyzer = similarityAnalyzer;
        this.taxonomyClassifier = taxonomyClassifier;
        this.json = json;
    }

    @Transactional(readOnly = true)
    public QuestionSimilarityCheck check(Long excludeQuestionId, String title, String quick, String detailed,
                                         String realWorld, String practicalExample, String codeExample,
                                         List<String> tags) {
        List<Question> existing = questionRepository.findAll().stream()
                .filter(q -> !q.isArchived())
                .filter(q -> excludeQuestionId == null || !excludeQuestionId.equals(q.getId()))
                .sorted(Comparator.comparing(Question::getId))
                .toList();
        Map<Long, Question> questionById = existing.stream()
                .collect(Collectors.toMap(Question::getId, Function.identity()));
        Map<Long, Map<AnswerFormat, String>> answersByQuestion = new HashMap<>();
        if (!existing.isEmpty()) {
            List<Long> ids = existing.stream().map(Question::getId).toList();
            for (QuestionAnswer answer : answerRepository.findByQuestionIdIn(ids)) {
                answersByQuestion.computeIfAbsent(answer.getQuestionId(), k -> new EnumMap<>(AnswerFormat.class))
                        .put(answer.getAnswerFormat(), answer.getContent());
            }
        }
        List<QuestionSimilarityAnalyzer.QuestionText> texts = new ArrayList<>();
        for (Question q : existing) {
            Map<AnswerFormat, String> a = answersByQuestion.getOrDefault(q.getId(), Map.of());
            texts.add(new QuestionSimilarityAnalyzer.QuestionText(q.getId(), q.getTitle(),
                    a.get(AnswerFormat.QUICK), a.get(AnswerFormat.DETAILED), a.get(AnswerFormat.REAL_WORLD),
                    q.getPracticalExample(), q.getCodeExample(), json.stringList(q.getTags())));
        }
        QuestionSimilarityAnalyzer.QuestionText candidate = new QuestionSimilarityAnalyzer.QuestionText(
                null, title, quick, detailed, realWorld, practicalExample, codeExample,
                tags == null ? List.of() : tags);
        List<QuestionSimilarityAnalyzer.PairResult> compared = similarityAnalyzer.compareCandidate(candidate, texts);
        List<SimilarQuestionMatch> matches = compared.stream()
                .filter(pair -> pair.similar() || pair.exact())
                .sorted(Comparator.comparing(QuestionSimilarityAnalyzer.PairResult::exact).reversed()
                        .thenComparing(Comparator.comparingDouble(QuestionSimilarityAnalyzer.PairResult::score).reversed())
                        .thenComparing(QuestionSimilarityAnalyzer.PairResult::secondId))
                .limit(8)
                .map(pair -> {
                    Question q = questionById.get(pair.secondId());
                    if (q == null) return null;
                    Subject s = subjectRepository.findById(q.getSubjectId()).orElse(null);
                    Topic t = topicRepository.findById(q.getTopicId()).orElse(null);
                    return new SimilarQuestionMatch(q.getId(), q.getSlug(), q.getTitle(), q.getSubjectId(),
                            s == null ? null : s.getTitle(), q.getTopicId(), t == null ? null : t.getTitle(),
                            q.getPublicationStatus(), pair.exact(), pair.similar(), pair.score(),
                            pair.titleJaccard(), pair.contentJaccard(), pair.tfidfCosine(), pair.sharedTokens(),
                            pair.reasons());
                })
                .filter(Objects::nonNull)
                .toList();

        List<Subject> subjects = subjectRepository.findAll();
        List<Topic> topics = topicRepository.findAll();
        QuestionTaxonomyClassifier.Classification classification = taxonomyClassifier.classify(
                title, quick, detailed, realWorld, practicalExample, codeExample,
                tags == null ? List.of() : tags, subjects, topics);
        ClassificationSuggestion suggestion = new ClassificationSuggestion(
                classification.subjectId(), classification.subjectSlug(), classification.subjectTitle(),
                classification.topicId(), classification.topicSlug(), classification.topicTitle(),
                classification.status(), classification.confidence(), classification.topScore(),
                classification.reason(), classification.evidence());

        boolean exactMatch = matches.stream().anyMatch(SimilarQuestionMatch::exact);
        String message;
        if (matches.isEmpty()) {
            message = "No exact or similar questions found. The question can be saved.";
        } else {
            SimilarQuestionMatch top = matches.get(0);
            message = (exactMatch ? "Exact duplicate match" : "Similar question")
                    + " found: #" + top.id() + " \"" + top.title() + "\" (" + top.reasons().stream()
                    .limit(2).collect(Collectors.joining("; ")) + ")."
                    + (matches.size() > 1 ? " " + (matches.size() - 1) + " more match"
                    + (matches.size() == 2 ? " is" : "es are") + " listed." : "")
                    + " Review the matches and choose whether to save this as a distinct question or edit the existing one.";
        }
        return new QuestionSimilarityCheck(!matches.isEmpty(), exactMatch, message, matches, suggestion);
    }

    /** Enforces that an admin has seen and acknowledged similarity warnings before saving. */
    public void requireAcknowledged(QuestionSimilarityCheck check, Boolean acknowledgeSimilar) {
        if (check.hasWarnings() && !Boolean.TRUE.equals(acknowledgeSimilar)) {
            throw new ApiException(HttpStatus.CONFLICT, "SIMILAR_QUESTIONS_FOUND",
                    check.message() + " Resubmit with acknowledgeSimilar=true to save it as distinct.");
        }
    }
}
