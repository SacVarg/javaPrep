package com.academy.user;

import com.academy.coding.CodingProblem;
import com.academy.coding.CodingProblemRepository;
import com.academy.coding.SqlExercise;
import com.academy.coding.SqlExerciseRepository;
import com.academy.common.ApiException;
import com.academy.common.enums.EntityType;
import com.academy.question.Question;
import com.academy.question.QuestionRepository;
import com.academy.question.Subject;
import com.academy.question.SubjectRepository;
import com.academy.question.Topic;
import com.academy.question.TopicRepository;
import com.academy.resource.LearningResource;
import com.academy.resource.LearningResourceRepository;
import com.academy.scenario.ProductionScenario;
import com.academy.scenario.ProductionScenarioRepository;
import com.academy.systemdesign.SystemDesignProblem;
import com.academy.systemdesign.SystemDesignProblemRepository;
import org.springframework.stereotype.Component;

@Component
public class EntityTitleResolver {

    public record ResolvedEntity(String title, String subtitle, String slug, String difficulty, String externalUrl) {
        public String key() {
            return (title == null ? "" : title) + " " + (subtitle == null ? "" : subtitle);
        }
    }

    private final QuestionRepository questionRepository;
    private final SubjectRepository subjectRepository;
    private final TopicRepository topicRepository;
    private final CodingProblemRepository codingProblemRepository;
    private final SystemDesignProblemRepository systemDesignRepository;
    private final ProductionScenarioRepository scenarioRepository;
    private final SqlExerciseRepository sqlExerciseRepository;
    private final LearningResourceRepository resourceRepository;

    public EntityTitleResolver(QuestionRepository questionRepository, SubjectRepository subjectRepository,
                               TopicRepository topicRepository, CodingProblemRepository codingProblemRepository,
                               SystemDesignProblemRepository systemDesignRepository,
                               ProductionScenarioRepository scenarioRepository, SqlExerciseRepository sqlExerciseRepository,
                               LearningResourceRepository resourceRepository) {
        this.questionRepository = questionRepository;
        this.subjectRepository = subjectRepository;
        this.topicRepository = topicRepository;
        this.codingProblemRepository = codingProblemRepository;
        this.systemDesignRepository = systemDesignRepository;
        this.scenarioRepository = scenarioRepository;
        this.sqlExerciseRepository = sqlExerciseRepository;
        this.resourceRepository = resourceRepository;
    }

    public ResolvedEntity resolve(EntityType type, Long entityId) {
        return switch (type) {
            case QUESTION -> {
                Question q = questionRepository.findById(entityId).orElseThrow(() -> ApiException.notFound("Question"));
                String subjectTitle = subjectRepository.findById(q.getSubjectId()).map(Subject::getTitle).orElse("");
                String topicTitle = topicRepository.findById(q.getTopicId()).map(Topic::getTitle).orElse("");
                yield new ResolvedEntity(q.getTitle(), subjectTitle + " · " + topicTitle, q.getSlug(),
                        q.getDifficulty().name(), null);
            }
            case CODING_PROBLEM -> {
                CodingProblem p = codingProblemRepository.findById(entityId).orElseThrow(() -> ApiException.notFound("Coding problem"));
                yield new ResolvedEntity(p.getTitle(), "Coding practice · " + p.getTopic(), p.getSlug(),
                        p.getDifficulty().name(), null);
            }
            case SYSTEM_DESIGN -> {
                SystemDesignProblem p = systemDesignRepository.findById(entityId).orElseThrow(() -> ApiException.notFound("System design problem"));
                yield new ResolvedEntity(p.getTitle(), p.getCategory() + " System Design", p.getSlug(),
                        p.getDifficulty().name(), null);
            }
            case SCENARIO -> {
                ProductionScenario s = scenarioRepository.findById(entityId).orElseThrow(() -> ApiException.notFound("Scenario"));
                yield new ResolvedEntity(s.getTitle(), "Production scenario · " + s.getCategory(), s.getSlug(),
                        s.getDifficulty().name(), null);
            }
            case SQL_EXERCISE -> {
                SqlExercise e = sqlExerciseRepository.findById(entityId).orElseThrow(() -> ApiException.notFound("SQL exercise"));
                yield new ResolvedEntity(e.getTitle(), "SQL exercise · " + e.getTopic(), e.getSlug(),
                        e.getDifficulty().name(), null);
            }
            case RESOURCE -> {
                LearningResource r = resourceRepository.findById(entityId).orElseThrow(() -> ApiException.notFound("Resource"));
                yield new ResolvedEntity(r.getTitle(), r.getPublisher(), null, null, r.getUrl());
            }
        };
    }
}
