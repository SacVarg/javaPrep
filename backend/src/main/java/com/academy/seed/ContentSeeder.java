package com.academy.seed;

import com.academy.coding.*;
import com.academy.common.JsonUtils;
import com.academy.common.enums.*;
import com.academy.configuration.AppProperties;
import com.academy.question.*;
import com.academy.playground.PlaygroundExercise;
import com.academy.playground.PlaygroundExerciseRepository;
import com.academy.playground.PlaygroundSample;
import com.academy.playground.PlaygroundSampleRepository;
import com.academy.resource.LearningResource;
import com.academy.resource.LearningResourceRepository;
import com.academy.scenario.ProductionScenario;
import com.academy.scenario.ProductionScenarioRepository;
import com.academy.systemdesign.SystemDesignProblem;
import com.academy.systemdesign.SystemDesignProblemRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.io.InputStream;
import java.time.Instant;
import java.util.*;

/**
 * Loads the curated curriculum from YAML files on the classpath. Upserts by
 * slug/url so edits to the seed files are applied on restart without creating
 * duplicates. Runs after Flyway and before optional bootstrap accounts are used.
 */
@Slf4j
@Component
@Order(10)
public class ContentSeeder implements ApplicationRunner {

    private final AppProperties properties;
    private final SubjectRepository subjectRepository;
    private final TopicRepository topicRepository;
    private final SubtopicRepository subtopicRepository;
    private final QuestionRepository questionRepository;
    private final QuestionAnswerRepository answerRepository;
    private final FollowUpQuestionRepository followUpRepository;
    private final QuestionRelationRepository relationRepository;
    private final CodingProblemRepository codingProblemRepository;
    private final CodingTestCaseRepository testCaseRepository;
    private final SqlExerciseRepository sqlExerciseRepository;
    private final SystemDesignProblemRepository designRepository;
    private final ProductionScenarioRepository scenarioRepository;
    private final LearningResourceRepository resourceRepository;
    private final PlaygroundExerciseRepository playgroundExerciseRepository;
    private final PlaygroundSampleRepository playgroundSampleRepository;
    private final JsonUtils json;

    private final ObjectMapper yaml = new ObjectMapper(new YAMLFactory());

    public ContentSeeder(AppProperties properties, SubjectRepository subjectRepository,
                         TopicRepository topicRepository, SubtopicRepository subtopicRepository,
                         QuestionRepository questionRepository, QuestionAnswerRepository answerRepository,
                         FollowUpQuestionRepository followUpRepository, QuestionRelationRepository relationRepository,
                         CodingProblemRepository codingProblemRepository, CodingTestCaseRepository testCaseRepository,
                         SqlExerciseRepository sqlExerciseRepository, SystemDesignProblemRepository designRepository,
                         ProductionScenarioRepository scenarioRepository, LearningResourceRepository resourceRepository,
                         PlaygroundExerciseRepository playgroundExerciseRepository,
                         PlaygroundSampleRepository playgroundSampleRepository, JsonUtils json) {
        this.properties = properties;
        this.subjectRepository = subjectRepository;
        this.topicRepository = topicRepository;
        this.subtopicRepository = subtopicRepository;
        this.questionRepository = questionRepository;
        this.answerRepository = answerRepository;
        this.followUpRepository = followUpRepository;
        this.relationRepository = relationRepository;
        this.codingProblemRepository = codingProblemRepository;
        this.testCaseRepository = testCaseRepository;
        this.sqlExerciseRepository = sqlExerciseRepository;
        this.designRepository = designRepository;
        this.scenarioRepository = scenarioRepository;
        this.resourceRepository = resourceRepository;
        this.playgroundExerciseRepository = playgroundExerciseRepository;
        this.playgroundSampleRepository = playgroundSampleRepository;
        this.json = json;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) throws Exception {
        if (!properties.getSeed().isEnabled()) {
            log.info("Content seeding disabled via app.seed.enabled=false");
            return;
        }
        long start = System.currentTimeMillis();
        seedSubjects();
        int questions = seedQuestions();
        int coding = seedCodingProblems();
        int sql = seedSqlExercises();
        int design = seedSystemDesign();
        int scenarios = seedScenarios();
        int resources = seedResources();
        int playground = seedPlaygroundExercises();
        int relations = seedRelationships();
        log.info("Content seed complete in {} ms: {} questions, {} coding problems, {} SQL exercises, "
                        + "{} system design problems, {} scenarios, {} resources, {} playground exercises, {} cross-links",
                System.currentTimeMillis() - start, questions, coding, sql, design, scenarios, resources,
                playground, relations);
    }

    private void seedSubjects() throws Exception {
        JsonNode root = load("classpath:seed/subjects.yml");
        if (root == null || !root.isArray()) return;
        int subjectOrder = 1;
        for (JsonNode s : root) {
            String slug = required(s, "slug");
            Subject subject = subjectRepository.findBySlug(slug).orElseGet(Subject::new);
            boolean isNew = subject.getId() == null;
            subject.setSlug(slug);
            subject.setTitle(required(s, "title"));
            subject.setDescription(text(s, "description"));
            subject.setCategory(required(s, "category"));
            subject.setIcon(text(s, "icon"));
            subject.setColor(text(s, "color"));
            subject.setSortOrder(subjectOrder++);
            if (isNew) {
                subject.setCreatedAt(Instant.now());
            }
            subject = subjectRepository.save(subject);
            int topicOrder = 1;
            JsonNode topics = s.path("topics");
            if (topics.isArray()) {
                for (JsonNode t : topics) {
                    String topicSlug = required(t, "slug");
                    Topic topic = topicRepository.findBySubjectIdAndSlug(subject.getId(), topicSlug).orElseGet(Topic::new);
                    topic.setSubjectId(subject.getId());
                    topic.setSlug(topicSlug);
                    topic.setTitle(required(t, "title"));
                    topic.setDescription(text(t, "description"));
                    topic.setLevel(textOr(t, "level", "INTERMEDIATE"));
                    topic.setSortOrder(topicOrder++);
                    topic = topicRepository.save(topic);
                    int subOrder = 1;
                    JsonNode subtopics = t.path("subtopics");
                    if (subtopics.isArray()) {
                        for (JsonNode sub : subtopics) {
                            String subSlug = required(sub, "slug");
                            Subtopic subtopic = subtopicRepository.findByTopicIdAndSlug(topic.getId(), subSlug)
                                    .orElseGet(Subtopic::new);
                            subtopic.setTopicId(topic.getId());
                            subtopic.setSlug(subSlug);
                            subtopic.setTitle(required(sub, "title"));
                            subtopic.setDescription(text(sub, "description"));
                            subtopic.setSortOrder(subOrder++);
                            subtopicRepository.save(subtopic);
                        }
                    }
                }
            }
        }
    }

    private int seedQuestions() throws Exception {
        if (!subjectRepository.existsBySlug("core-java")) return 0;
        Resource[] files = new PathMatchingResourcePatternResolver().getResources("classpath*:seed/questions/*.yml");
        Arrays.sort(files, Comparator.comparing(Resource::getFilename, Comparator.nullsLast(String::compareTo)));
        int count = 0;
        for (Resource file : files) {
            JsonNode root;
            try (InputStream in = file.getInputStream()) {
                root = yaml.readTree(in);
            }
            if (root == null || root.isNull()) continue;
            String subjectSlug = root.path("subject").asText(null);
            Subject subject = subjectSlug == null ? null : subjectRepository.findBySlug(subjectSlug).orElse(null);
            if (subject == null) {
                log.warn("Skipping {}: unknown subject '{}'", file.getFilename(), subjectSlug);
                continue;
            }
            JsonNode items = root.path("questions");
            if (!items.isArray()) continue;
            Map<String, Topic> topics = new HashMap<>();
            for (Topic t : topicRepository.findBySubjectIdOrderBySortOrderAsc(subject.getId())) {
                topics.put(t.getSlug(), t);
            }
            int order = 1;
            for (JsonNode qn : items) {
                String topicSlug = required(qn, "topic");
                Topic topic = topics.get(topicSlug);
                if (topic == null) {
                    log.warn("Skipping question '{}': unknown topic '{}' in subject '{}'",
                            text(qn, "slug"), topicSlug, subjectSlug);
                    continue;
                }
                Subtopic subtopic = null;
                String subSlug = text(qn, "subtopic");
                if (subSlug != null && !subSlug.isBlank()) {
                    subtopic = subtopicRepository.findByTopicIdAndSlug(topic.getId(), subSlug).orElse(null);
                }
                String slug = required(qn, "slug");
                Question q = questionRepository.findBySlug(slug).orElseGet(Question::new);
                boolean isNew = q.getId() == null;
                // Preserve admin category corrections (from Cleanup or Review) on existing
                // questions across restarts; only new questions take the seeded category.
                if (isNew || q.getSubjectId() == null || q.getTopicId() == null) {
                    q.setSubjectId(subject.getId());
                    q.setTopicId(topic.getId());
                    q.setSubtopicId(subtopic == null ? null : subtopic.getId());
                }
                q.setSlug(slug);
                q.setTitle(required(qn, "title"));
                q.setDifficulty(enumValue(Difficulty.class, qn, "difficulty", Difficulty.MEDIUM));
                q.setExperienceLevel(enumValue(ExperienceLevel.class, qn, "experienceLevel", ExperienceLevel.MID));
                q.setQuestionType(enumValue(QuestionType.class, qn, "questionType", QuestionType.CONCEPTUAL));
                q.setJavaVersion(text(qn, "javaVersion"));
                q.setSpringVersion(text(qn, "springVersion"));
                List<String> tags = listOrEmpty(qn, "tags");
                if (tags.isEmpty()) {
                    throw new IllegalStateException("Missing required seed field 'tags' in question " + slug);
                }
                q.setTags(String.join(",", tags));
                q.setPracticalExample(required(qn, "practicalExample"));
                q.setCodeExample(text(qn, "codeExample"));
                q.setCommonMistakes(required(qn, "commonMistakes"));
                q.setInterviewerExpectations(required(qn, "interviewerExpectations"));
                q.setFrequentlyAsked(qn.path("frequentlyAsked").asBoolean(false));
                q.setReferencesJson(qn.path("references").isArray() && !qn.path("references").isEmpty()
                        ? json.write(references(qn.path("references"))) : "[]");
                if (isNew) {
                    q.setPublicationStatus("PUBLISHED");
                    q.setCreatedAt(Instant.now());
                } else if (q.getPublicationStatus() == null) {
                    q.setPublicationStatus("PUBLISHED");
                }
                q.setSortOrder(order++);
                q.setUpdatedAt(Instant.now());
                q = questionRepository.save(q);

                // Admin-applied answer consolidation (with preserved originals and rollback)
                // must survive application restarts. Once rolled back, the marker is cleared
                // and the next seed refresh may safely restore the original sections.
                if (q.getAnswersConsolidatedAt() == null) {
                    upsertAnswer(q.getId(), AnswerFormat.QUICK, required(qn, "quick"));
                    upsertAnswer(q.getId(), AnswerFormat.DETAILED, required(qn, "detailed"));
                    upsertAnswer(q.getId(), AnswerFormat.REAL_WORLD, required(qn, "realWorld"));
                }

                followUpRepository.deleteByQuestionId(q.getId());
                JsonNode followUps = qn.path("followUps");
                if (followUps.isArray()) {
                    int fuOrder = 1;
                    for (JsonNode f : followUps) {
                        FollowUpQuestion fu = new FollowUpQuestion();
                        fu.setQuestionId(q.getId());
                        fu.setPrompt(required(f, "prompt"));
                        fu.setAnswer(required(f, "answer"));
                        fu.setSortOrder(fuOrder++);
                        followUpRepository.save(fu);
                    }
                }
                count++;
            }
        }
        return count;
    }

    private void upsertAnswer(Long questionId, AnswerFormat format, String content) {
        QuestionAnswer answer = answerRepository.findByQuestionIdAndAnswerFormat(questionId, format)
                .orElseGet(QuestionAnswer::new);
        answer.setQuestionId(questionId);
        answer.setAnswerFormat(format);
        answer.setContent(content.trim());
        answerRepository.save(answer);
    }

    private List<QuestionDtos.ReferenceDto> references(JsonNode node) {
        List<QuestionDtos.ReferenceDto> refs = new ArrayList<>();
        for (JsonNode r : node) {
            if (r.isTextual()) continue;
            String title = text(r, "title");
            String url = text(r, "url");
            if (title != null && url != null) refs.add(new QuestionDtos.ReferenceDto(title, url));
        }
        return refs;
    }

    private int seedRelationships() throws Exception {
        Resource[] files = new PathMatchingResourcePatternResolver().getResources("classpath*:seed/questions/*.yml");
        int created = 0;
        for (Resource file : files) {
            JsonNode root;
            try (InputStream in = file.getInputStream()) {
                root = yaml.readTree(in);
            }
            if (root == null || !root.path("questions").isArray()) continue;
            Map<String, Question> bySlug = new HashMap<>();
            for (Question q : questionRepository.findBySlugIn(slugsOf(root.path("questions")))) {
                bySlug.put(q.getSlug(), q);
            }
            for (JsonNode qn : root.path("questions")) {
                String slug = text(qn, "slug");
                Question source = slug == null ? null : bySlug.get(slug);
                if (source == null) continue;
                JsonNode related = qn.path("related");
                if (!related.isArray()) continue;
                for (String relatedSlug : stringList(related)) {
                    if (relatedSlug.equals(slug)) continue;
                    Question target = questionRepository.findBySlug(relatedSlug).orElse(null);
                    if (target == null) continue;
                    if (!relationRepository.findAllTouching(source.getId()).stream()
                            .anyMatch(r -> (r.getQuestionId().equals(source.getId())
                                    && r.getRelatedQuestionId().equals(target.getId())))) {
                        QuestionRelation relation = new QuestionRelation();
                        relation.setQuestionId(source.getId());
                        relation.setRelatedQuestionId(target.getId());
                        relationRepository.save(relation);
                        created++;
                    }
                }
            }
        }
        return created;
    }

    private List<String> slugsOf(JsonNode questions) {
        List<String> slugs = new ArrayList<>();
        for (JsonNode q : questions) {
            String slug = text(q, "slug");
            if (slug != null) slugs.add(slug);
        }
        return slugs;
    }

    private int seedCodingProblems() throws Exception {
        JsonNode root = load("classpath:seed/coding-problems.yml");
        if (root == null || !root.isArray()) return 0;
        int order = 1;
        int count = 0;
        for (JsonNode n : root) {
            String slug = required(n, "slug");
            CodingProblem p = codingProblemRepository.findBySlug(slug).orElseGet(CodingProblem::new);
            boolean isNew = p.getId() == null;
            p.setSlug(slug);
            p.setTitle(required(n, "title"));
            p.setTopic(required(n, "topic"));
            p.setDifficulty(enumValue(Difficulty.class, n, "difficulty", Difficulty.MEDIUM));
            p.setDescription(required(n, "description"));
            p.setConstraints(text(n, "constraints"));
            p.setInputFormat(text(n, "inputFormat"));
            p.setOutputFormat(text(n, "outputFormat"));
            p.setExampleInput(text(n, "exampleInput"));
            p.setExampleOutput(text(n, "exampleOutput"));
            p.setStarterCode(text(n, "starterCode"));
            p.setHintsJson(json.write(listOrEmpty(n, "hints")));
            p.setExpectedApproach(text(n, "expectedApproach"));
            p.setJavaSolution(required(n, "javaSolution"));
            p.setOptimizedSolution(text(n, "optimizedSolution"));
            p.setTimeComplexity(text(n, "timeComplexity"));
            p.setSpaceComplexity(text(n, "spaceComplexity"));
            p.setEdgeCasesJson(json.write(listOrEmpty(n, "edgeCases")));
            p.setExplanation(text(n, "explanation"));
            p.setTags(String.join(",", listOrEmpty(n, "tags")));
            p.setSortOrder(order++);
            p.setUpdatedAt(Instant.now());
            if (isNew) p.setCreatedAt(Instant.now());
            p = codingProblemRepository.save(p);

            testCaseRepository.deleteByProblemId(p.getId());
            JsonNode cases = n.path("testCases");
            if (cases.isArray()) {
                int cOrder = 1;
                for (JsonNode c : cases) {
                    CodingTestCase tc = new CodingTestCase();
                    tc.setProblemId(p.getId());
                    tc.setInput(required(c, "input"));
                    tc.setExpectedOutput(required(c, "expectedOutput"));
                    tc.setExplanation(text(c, "explanation"));
                    tc.setSortOrder(cOrder++);
                    testCaseRepository.save(tc);
                }
            }
            count++;
        }
        return count;
    }

    private int seedSqlExercises() throws Exception {
        JsonNode root = load("classpath:seed/sql-exercises.yml");
        if (root == null || !root.isArray()) return 0;
        int order = 1;
        int count = 0;
        for (JsonNode n : root) {
            String slug = required(n, "slug");
            SqlExercise e = sqlExerciseRepository.findBySlug(slug).orElseGet(SqlExercise::new);
            e.setSlug(slug);
            e.setTitle(required(n, "title"));
            e.setDifficulty(enumValue(Difficulty.class, n, "difficulty", Difficulty.MEDIUM));
            e.setTopic(required(n, "topic"));
            e.setDescription(required(n, "description"));
            e.setSchemaSql(text(n, "schemaSql"));
            e.setSampleDataSql(text(n, "sampleDataSql"));
            e.setExpectedResult(text(n, "expectedResult"));
            e.setHint(text(n, "hint"));
            e.setSolutionSql(required(n, "solutionSql"));
            e.setExplanation(text(n, "explanation"));
            e.setSortOrder(order++);
            sqlExerciseRepository.save(e);
            count++;
        }
        return count;
    }

    private int seedSystemDesign() throws Exception {
        JsonNode root = load("classpath:seed/system-design.yml");
        if (root == null || !root.isArray()) return 0;
        int order = 1;
        int count = 0;
        for (JsonNode n : root) {
            String slug = required(n, "slug");
            SystemDesignProblem p = designRepository.findBySlug(slug).orElseGet(SystemDesignProblem::new);
            boolean isNew = p.getId() == null;
            p.setSlug(slug);
            p.setTitle(required(n, "title"));
            p.setCategory(required(n, "category"));
            p.setDifficulty(enumValue(Difficulty.class, n, "difficulty", Difficulty.MEDIUM));
            p.setSummary(text(n, "summary"));
            p.setRequirementsJson(json.write(listOrEmpty(n, "requirements")));
            p.setNonFunctionalRequirementsJson(json.write(listOrEmpty(n, "nonFunctionalRequirements")));
            p.setCapacityEstimation(text(n, "capacityEstimation"));
            p.setArchitectureDiagram(text(n, "architectureDiagram"));
            p.setApiDesign(text(n, "apiDesign"));
            p.setDatabaseDesign(text(n, "databaseDesign"));
            p.setComponents(text(n, "components"));
            p.setDataFlow(text(n, "dataFlow"));
            p.setScalingStrategy(text(n, "scalingStrategy"));
            p.setFailureHandling(text(n, "failureHandling"));
            p.setSecurity(text(n, "security"));
            p.setBottlenecks(text(n, "bottlenecks"));
            p.setTradeOffs(text(n, "tradeOffs"));
            p.setPatternsJson(json.write(listOrEmpty(n, "patterns")));
            p.setJavaImplementation(text(n, "javaImplementation"));
            p.setSortOrder(order++);
            p.setUpdatedAt(Instant.now());
            if (isNew) p.setCreatedAt(Instant.now());
            designRepository.save(p);
            count++;
        }
        return count;
    }

    private int seedScenarios() throws Exception {
        JsonNode root = load("classpath:seed/scenarios.yml");
        if (root == null || !root.isArray()) return 0;
        int order = 1;
        int count = 0;
        for (JsonNode n : root) {
            String slug = required(n, "slug");
            ProductionScenario s = scenarioRepository.findBySlug(slug).orElseGet(ProductionScenario::new);
            boolean isNew = s.getId() == null;
            s.setSlug(slug);
            s.setTitle(required(n, "title"));
            s.setCategory(required(n, "category"));
            s.setDifficulty(enumValue(Difficulty.class, n, "difficulty", Difficulty.HARD));
            s.setSummary(text(n, "summary"));
            s.setProblemDescription(required(n, "problemDescription"));
            s.setSymptomsJson(json.write(listOrEmpty(n, "symptoms")));
            s.setQuestionsToAskJson(json.write(listOrEmpty(n, "questionsToAsk")));
            s.setInvestigationApproach(text(n, "investigationApproach"));
            s.setToolsJson(json.write(listOrEmpty(n, "tools")));
            s.setRootCausesJson(json.write(listOrEmpty(n, "rootCauses")));
            s.setTroubleshootingStepsJson(json.write(listOrEmpty(n, "troubleshootingSteps")));
            s.setResolution(text(n, "resolution"));
            s.setPrevention(text(n, "prevention"));
            s.setInterviewAnswer(text(n, "interviewAnswer"));
            s.setTags(String.join(",", listOrEmpty(n, "tags")));
            s.setSortOrder(order++);
            if (isNew) s.setCreatedAt(Instant.now());
            scenarioRepository.save(s);
            count++;
        }
        return count;
    }

    private int seedResources() throws Exception {
        JsonNode root = load("classpath:seed/resources.yml");
        if (root == null || !root.isArray()) return 0;
        int count = 0;
        for (JsonNode n : root) {
            String url = required(n, "url");
            LearningResource r = resourceRepository.findByUrl(url).orElseGet(LearningResource::new);
            r.setUrl(url);
            r.setTitle(required(n, "title"));
            r.setPublisher(text(n, "publisher"));
            r.setAuthor(text(n, "author"));
            r.setPublicationDate(text(n, "publicationDate"));
            String subjectSlug = text(n, "subject");
            r.setSubjectId(subjectSlug == null ? null
                    : subjectRepository.findBySlug(subjectSlug).map(Subject::getId).orElse(null));
            r.setTopicLabel(text(n, "topicLabel"));
            r.setSummary(text(n, "summary"));
            r.setSourceType(enumValue(ResourceSourceType.class, n, "sourceType", ResourceSourceType.EDUCATIONAL));
            r.setVerified(true);
            r.setAttribution(textOr(n, "attribution", "Curated learning resource. Titles and summaries are original descriptions; follow the link for the source."));
            r.setRetrievedAt(Instant.now());
            resourceRepository.save(r);
            count++;
        }
        return count;
    }

    private int seedPlaygroundExercises() throws Exception {
        JsonNode root = load("classpath:seed/playground-exercises.yml");
        if (root == null || !root.isArray()) return 0;
        int order = 1;
        int count = 0;
        for (JsonNode n : root) {
            String slug = required(n, "slug");
            PlaygroundExercise e = playgroundExerciseRepository.findBySlug(slug).orElseGet(PlaygroundExercise::new);
            boolean isNew = e.getId() == null;
            e.setSlug(slug);
            e.setTitle(required(n, "title"));
            e.setLanguage(required(n, "language").toUpperCase(Locale.ROOT));
            e.setDifficulty(enumValue(Difficulty.class, n, "difficulty", Difficulty.EASY));
            e.setTopic(required(n, "topic"));
            e.setDescription(required(n, "description"));
            e.setStarterCode(required(n, "starterCode"));
            e.setSolutionCode(required(n, "solutionCode"));
            e.setHintsJson(json.write(listOrEmpty(n, "hints")));
            e.setSortOrder(order++);
            if (isNew) e.setCreatedAt(Instant.now());
            e.setUpdatedAt(Instant.now());
            e = playgroundExerciseRepository.save(e);
            playgroundSampleRepository.deleteByExerciseId(e.getId());
            JsonNode samples = n.path("samples");
            if (samples.isArray()) {
                int sOrder = 1;
                for (JsonNode s : samples) {
                    PlaygroundSample sample = new PlaygroundSample();
                    sample.setExerciseId(e.getId());
                    sample.setInput(s.path("input").asText(""));
                    sample.setExpectedOutput(required(s, "expectedOutput"));
                    sample.setExplanation(text(s, "explanation"));
                    sample.setSortOrder(sOrder++);
                    playgroundSampleRepository.save(sample);
                }
            }
            count++;
        }
        return count;
    }

    private JsonNode load(String path) throws Exception {
        Resource resource = new PathMatchingResourcePatternResolver().getResource(path);
        if (!resource.exists()) {
            log.warn("Seed file not found: {}", path);
            return null;
        }
        try (InputStream in = resource.getInputStream()) {
            return yaml.readTree(in);
        }
    }

    private String required(JsonNode node, String field) {
        String value = text(node, field);
        if (value == null || value.isBlank()) {
            throw new IllegalStateException("Missing required seed field '" + field + "' in " + node.path("slug").asText("?"));
        }
        return value.trim();
    }

    private String text(JsonNode node, String field) {
        JsonNode value = node.get(field);
        if (value == null || value.isNull()) return null;
        String text = value.asText();
        return text == null || text.isBlank() ? null : text.trim();
    }

    private String textOr(JsonNode node, String field, String fallback) {
        String value = text(node, field);
        return value == null ? fallback : value;
    }

    private List<String> listOrEmpty(JsonNode node, String field) {
        JsonNode value = node.path(field);
        if (!value.isArray()) return List.of();
        return stringList(value);
    }

    private List<String> stringList(JsonNode array) {
        List<String> values = new ArrayList<>();
        if (array == null || !array.isArray()) return values;
        for (JsonNode item : array) {
            if (item != null && !item.isNull()) {
                String text = item.asText().trim();
                if (!text.isEmpty()) values.add(text);
            }
        }
        return values;
    }

    private <E extends Enum<E>> E enumValue(Class<E> type, JsonNode node, String field, E fallback) {
        String value = text(node, field);
        if (value == null) return fallback;
        try {
            return Enum.valueOf(type, value.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw new IllegalStateException("Invalid " + field + " value '" + value + "' in " + node.path("slug").asText("?"));
        }
    }
}
