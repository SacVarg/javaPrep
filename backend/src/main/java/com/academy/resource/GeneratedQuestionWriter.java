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
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

@Component
public class GeneratedQuestionWriter {

    private final QuestionRepository questionRepository;
    private final QuestionAnswerRepository answerRepository;
    private final FollowUpQuestionRepository followUpRepository;
    private final JsonUtils json;

    public GeneratedQuestionWriter(QuestionRepository questionRepository, QuestionAnswerRepository answerRepository,
                                   FollowUpQuestionRepository followUpRepository, JsonUtils json) {
        this.questionRepository = questionRepository;
        this.answerRepository = answerRepository;
        this.followUpRepository = followUpRepository;
        this.json = json;
    }

    @Transactional
    public List<Long> saveDrafts(Long adminId, ResourceIngestionJob job, LearningResource resource,
                                 IngestionClassifier.Classification classification,
                                 List<GeneratedQuestion> questions) {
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
            Question q = new Question();
            q.setSubjectId(classification.subjectId());
            q.setTopicId(classification.topicId());
            q.setSubtopicId(null);
            q.setSlug(slug);
            q.setTitle(limit(g.title(), 500));
            q.setDifficulty(parse(Difficulty.class, g.difficulty(), Difficulty.MEDIUM));
            q.setExperienceLevel(parse(ExperienceLevel.class, g.experienceLevel(), ExperienceLevel.MID));
            q.setQuestionType(parse(QuestionType.class, g.questionType(), QuestionType.CONCEPTUAL));
            q.setJavaVersion(limit(g.javaVersion(), 80));
            q.setSpringVersion(limit(g.springVersion(), 80));
            q.setTags(g.tags() == null || g.tags().isEmpty() ? null : limit(String.join(",", g.tags()), 1000));
            q.setPracticalExample(trim(g.practicalExample()));
            q.setCodeExample(trim(g.codeExample()));
            q.setCommonMistakes(trim(g.commonMistakes()));
            q.setInterviewerExpectations(trim(g.interviewerExpectations()));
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
        }
        return savedIds;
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
