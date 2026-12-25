package com.academy.resource;

import com.academy.common.JsonUtils;
import com.academy.common.enums.AnswerFormat;
import com.academy.common.enums.Difficulty;
import com.academy.common.enums.ExperienceLevel;
import com.academy.common.enums.QuestionType;
import com.academy.question.*;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.*;

@Component
public class GeneratedQuestionWriter {

    private final QuestionRepository questionRepository;
    private final QuestionAnswerRepository answerRepository;
    private final FollowUpQuestionRepository followUpRepository;
    private final QuestionSimilarityAnalyzer similarityAnalyzer;
    private final JsonUtils json;

    public GeneratedQuestionWriter(QuestionRepository questionRepository, QuestionAnswerRepository answerRepository,
                                   FollowUpQuestionRepository followUpRepository,
                                   QuestionSimilarityAnalyzer similarityAnalyzer, JsonUtils json) {
        this.questionRepository = questionRepository;
        this.answerRepository = answerRepository;
        this.followUpRepository = followUpRepository;
        this.similarityAnalyzer = similarityAnalyzer;
        this.json = json;
    }

    @Transactional
    public List<Long> saveDrafts(Long adminId, ResourceIngestionJob job, LearningResource resource,
                                 IngestionClassifier.Classification classification,
                                 List<GeneratedQuestion> questions) {
        List<QuestionSimilarityAnalyzer.QuestionText> corpus = existingCorpus();
        List<Long> savedIds = new ArrayList<>();
        int offset = 0;
        int baseOrder = job.getId() == null ? 5000 : 5000 + (int) Math.min(400_000L, job.getId() * 10L);
        for (GeneratedQuestion g : questions) {
            offset++;
            String baseSlug = "ingested-r" + resource.getId() + "-" + offset + "-"
                    + IngestionClassifier.slugify(g.title());
            if (baseSlug.length() > 170) baseSlug = baseSlug.substring(0, 170).replaceAll("-+$", "");
            String slug = baseSlug;
            int suffix = 2;
            while (questionRepository.existsBySlug(slug)) {
                String extra = "-" + suffix++;
                slug = (baseSlug.length() + extra.length() > 175
                        ? baseSlug.substring(0, 175 - extra.length()) : baseSlug) + extra;
            }
            String title = limit(g.title(), 500);
            String quick = trim(g.quick());
            String detailed = trim(g.detailed());
            String realWorld = trim(g.realWorld());
            List<String> tags = g.tags() == null ? List.of() : g.tags().stream()
                    .filter(Objects::nonNull).map(String::trim).filter(s -> !s.isEmpty()).limit(15).toList();
            QuestionSimilarityAnalyzer.QuestionText candidate = new QuestionSimilarityAnalyzer.QuestionText(
                    null, title, quick, detailed, realWorld, trim(g.practicalExample()), trim(g.codeExample()), tags);
            String warning = similarityWarning(candidate, corpus);

            Question q = new Question();
            q.setSubjectId(classification.subjectId());
            q.setTopicId(classification.topicId());
            q.setSubtopicId(null);
            q.setSlug(slug);
            q.setTitle(title);
            q.setDifficulty(parse(Difficulty.class, g.difficulty(), Difficulty.MEDIUM));
            q.setExperienceLevel(parse(ExperienceLevel.class, g.experienceLevel(), ExperienceLevel.MID));
            q.setQuestionType(parse(QuestionType.class, g.questionType(), QuestionType.CONCEPTUAL));
            q.setJavaVersion(limit(g.javaVersion(), 80));
            q.setSpringVersion(limit(g.springVersion(), 80));
            q.setTags(tags.isEmpty() ? null : limit(String.join(",", tags), 1000));
            q.setPracticalExample(trim(g.practicalExample()));
            q.setCodeExample(trim(g.codeExample()));
            q.setCommonMistakes(trim(g.commonMistakes()));
            q.setInterviewerExpectations(trim(g.interviewerExpectations()));
            q.setSimilarityWarning(warning);
            List<QuestionDtos.ReferenceDto> references = new ArrayList<>();
            if (g.references() != null) {
                for (QuestionDtos.ReferenceDto ref : g.references()) {
                    if (ref != null && ref.title() != null && ref.url() != null
                            && (ref.url().startsWith("https://") || ref.url().startsWith("http://"))
                            && references.size() < 5) {
                        references.add(new QuestionDtos.ReferenceDto(limit(ref.title(), 200), limit(ref.url(), 600)));
                    }
                }
            }
            if (references.stream().noneMatch(r -> r.url().equals(resource.getUrl()))) {
                references.add(new QuestionDtos.ReferenceDto(limit(resource.getTitle(), 200), resource.getUrl()));
            }
            q.setReferencesJson(json.write(references));
            q.setPublicationStatus("DRAFT");
            q.setFrequentlyAsked(g.frequentlyAsked());
            q.setSourceResourceId(resource.getId());
            q.setIngestionJobId(job.getId());
            q.setSortOrder(baseOrder + offset);
            Instant now = Instant.now();
            q.setCreatedAt(now);
            q.setUpdatedAt(now);
            q = questionRepository.save(q);

            saveAnswer(q.getId(), AnswerFormat.QUICK, g.quick());
            saveAnswer(q.getId(), AnswerFormat.DETAILED, g.detailed());
            saveAnswer(q.getId(), AnswerFormat.REAL_WORLD, g.realWorld());

            int order = 1;
            if (g.followUps() != null) {
                for (QuestionDtos.FollowUpDto f : g.followUps()) {
                    if (f == null || f.prompt() == null || f.answer() == null) continue;
                    FollowUpQuestion fu = new FollowUpQuestion();
                    fu.setQuestionId(q.getId());
                    fu.setPrompt(trim(f.prompt()));
                    fu.setAnswer(trim(f.answer()));
                    fu.setSortOrder(order++);
                    followUpRepository.save(fu);
                }
            }
            savedIds.add(q.getId());
            corpus.add(new QuestionSimilarityAnalyzer.QuestionText(q.getId(), title, quick, detailed, realWorld,
                    trim(g.practicalExample()), trim(g.codeExample()), tags));
        }
        return savedIds;
    }

    private List<QuestionSimilarityAnalyzer.QuestionText> existingCorpus() {
        List<Question> active = questionRepository.findAll().stream()
                .filter(q -> !q.isArchived())
                .sorted(Comparator.comparing(Question::getId))
                .toList();
        if (active.isEmpty()) return new ArrayList<>();
        Map<Long, Map<AnswerFormat, String>> answers = new HashMap<>();
        List<Long> ids = active.stream().map(Question::getId).toList();
        for (QuestionAnswer answer : answerRepository.findByQuestionIdIn(ids)) {
            answers.computeIfAbsent(answer.getQuestionId(), k -> new EnumMap<>(AnswerFormat.class))
                    .put(answer.getAnswerFormat(), answer.getContent());
        }
        List<QuestionSimilarityAnalyzer.QuestionText> corpus = new ArrayList<>();
        for (Question q : active) {
            Map<AnswerFormat, String> a = answers.getOrDefault(q.getId(), Map.of());
            corpus.add(new QuestionSimilarityAnalyzer.QuestionText(q.getId(), q.getTitle(),
                    a.get(AnswerFormat.QUICK), a.get(AnswerFormat.DETAILED), a.get(AnswerFormat.REAL_WORLD),
                    q.getPracticalExample(), q.getCodeExample(), json.stringList(q.getTags())));
        }
        return corpus;
    }

    private String similarityWarning(QuestionSimilarityAnalyzer.QuestionText candidate,
                                     List<QuestionSimilarityAnalyzer.QuestionText> corpus) {
        if (corpus.isEmpty()) return null;
        Map<Long, QuestionSimilarityAnalyzer.QuestionText> byId = new HashMap<>();
        for (QuestionSimilarityAnalyzer.QuestionText text : corpus) {
            if (text.id() != null) byId.put(text.id(), text);
        }
        List<QuestionSimilarityAnalyzer.PairResult> matches = similarityAnalyzer.compareCandidate(candidate, corpus)
                .stream()
                .filter(pair -> pair.similar() || pair.exact())
                .sorted(Comparator.comparing(QuestionSimilarityAnalyzer.PairResult::exact).reversed()
                        .thenComparing(Comparator.comparingDouble(QuestionSimilarityAnalyzer.PairResult::score).reversed())
                        .thenComparing(QuestionSimilarityAnalyzer.PairResult::secondId))
                .limit(3)
                .toList();
        if (matches.isEmpty()) return null;
        StringBuilder builder = new StringBuilder("Potential duplicate/similar existing question");
        if (matches.size() > 1) builder.append("s");
        builder.append(": ");
        for (int i = 0; i < matches.size(); i++) {
            QuestionSimilarityAnalyzer.PairResult match = matches.get(i);
            QuestionSimilarityAnalyzer.QuestionText existing = byId.get(match.secondId());
            if (i > 0) builder.append("; ");
            builder.append('#').append(match.secondId());
            if (existing != null) builder.append(" ").append(limit(existing.title(), 120));
            builder.append(" (").append(match.exact() ? "exact" : "similar")
                    .append(" match, score ").append(match.score()).append(")");
        }
        builder.append(". Review before publishing and keep as distinct or remove this draft.");
        return limit(builder.toString(), 1500);
    }

    private void saveAnswer(Long questionId, AnswerFormat format, String content) {
        QuestionAnswer answer = new QuestionAnswer();
        answer.setQuestionId(questionId);
        answer.setAnswerFormat(format);
        answer.setContent(trim(content));
        answerRepository.save(answer);
    }

    private <E extends Enum<E>> E parse(Class<E> type, String value, E fallback) {
        if (value == null || value.isBlank()) return fallback;
        try {
            return Enum.valueOf(type, value.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            return fallback;
        }
    }

    private String trim(String value) {
        return value == null ? null : value.trim();
    }

    private String limit(String value, int max) {
        if (value == null) return null;
        String trimmed = value.trim();
        return trimmed.length() <= max ? trimmed : trimmed.substring(0, max);
    }
}
