package com.academy.interview;

import com.academy.ai.AiService;
import com.academy.common.ApiException;
import com.academy.common.AuditService;
import com.academy.common.enums.*;
import com.academy.interview.MockInterviewDtos.*;
import com.academy.learning.ProgressService;
import com.academy.question.*;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class MockInterviewService {

    private static final String AI_SYSTEM_PROMPT = """
            You are a demanding but fair senior Java backend interviewer. Evaluate the candidate's answer to the
            interview question. Judge technical accuracy, depth of internals, practical production experience,
            problem-solving and communication. Do not invent strengths; be specific about gaps.
            Return ONLY a JSON object with this exact shape:
            {"technicalAccuracy": number 0-100, "depth": number 0-100, "practicalExperience": number 0-100,
             "problemSolving": number 0-100, "communication": number 0-100, "overallScore": number 0-100,
             "feedback": "concise actionable feedback, max 120 words",
             "missingConcepts": ["short concept", "..."],
             "modelAnswer": "natural senior-level model answer, max 240 words"}
            No markdown fences, no extra keys, no commentary outside the JSON.
            """;

    private final MockInterviewRepository interviewRepository;
    private final MockInterviewQuestionRepository mockQuestionRepository;
    private final MockInterviewAnswerRepository answerRepository;
    private final QuestionRepository questionRepository;
    private final QuestionAnswerRepository questionAnswerRepository;
    private final SubjectRepository subjectRepository;
    private final TopicRepository topicRepository;
    private final RuleBasedEvaluator ruleBasedEvaluator;
    private final AiService aiService;
    private final ProgressService progressService;
    private final ObjectMapper objectMapper;
    private final AuditService auditService;

    public MockInterviewService(MockInterviewRepository interviewRepository,
                                MockInterviewQuestionRepository mockQuestionRepository,
                                MockInterviewAnswerRepository answerRepository, QuestionRepository questionRepository,
                                QuestionAnswerRepository questionAnswerRepository, SubjectRepository subjectRepository,
                                TopicRepository topicRepository, RuleBasedEvaluator ruleBasedEvaluator, AiService aiService,
                                ProgressService progressService, ObjectMapper objectMapper, AuditService auditService) {
        this.interviewRepository = interviewRepository;
        this.mockQuestionRepository = mockQuestionRepository;
        this.answerRepository = answerRepository;
        this.questionRepository = questionRepository;
        this.questionAnswerRepository = questionAnswerRepository;
        this.subjectRepository = subjectRepository;
        this.topicRepository = topicRepository;
        this.ruleBasedEvaluator = ruleBasedEvaluator;
        this.aiService = aiService;
        this.progressService = progressService;
        this.objectMapper = objectMapper;
        this.auditService = auditService;
    }

    @Transactional
    public MockInterviewDetail start(Long userId, StartRequest request) {
        EvaluatorType evaluator = request.evaluator() == null ? EvaluatorType.RULE_BASED : request.evaluator();
        int requested = request.questionCount() == null ? 6 : Math.max(3, Math.min(10, request.questionCount()));
        if (evaluator == EvaluatorType.AI) {
            AiService.AiStatus status = aiService.status(userId);
            if (!status.available()) {
                boolean limit = status.remainingToday() == 0 && status.keyConfigured() && status.enabled();
                throw new ApiException(limit ? HttpStatus.TOO_MANY_REQUESTS : HttpStatus.CONFLICT,
                        limit ? "AI_LIMIT_REACHED" : "AI_NOT_CONFIGURED", status.message());
            }
        }
        List<Question> selected = selectQuestions(request.mode(), requested);
        if (selected.isEmpty()) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "NO_QUESTIONS",
                    "No questions are available for this interview mode yet.");
        }

        MockInterview interview = new MockInterview();
        interview.setUserId(userId);
        interview.setMode(request.mode());
        interview.setEvaluator(evaluator);
        interview.setTitle(prettyMode(request.mode()) + " Mock Interview");
        interview.setStatus(MockInterviewStatus.IN_PROGRESS);
        interview.setQuestionCount(selected.size());
        interview.setCurrentIndex(0);
        interview = interviewRepository.save(interview);

        List<MockInterviewQuestion> mockQuestions = new ArrayList<>();
        for (int i = 0; i < selected.size(); i++) {
            MockInterviewQuestion mq = new MockInterviewQuestion();
            mq.setInterviewId(interview.getId());
            mq.setQuestionId(selected.get(i).getId());
            mq.setSequence(i + 1);
            if (i == 0) mq.setAskedAt(Instant.now());
            mockQuestions.add(mq);
        }
        mockQuestionRepository.saveAll(mockQuestions);
        auditService.record(userId, "MOCK_INTERVIEW_STARTED", "MOCK_INTERVIEW", interview.getId(),
                request.mode().name() + " / " + evaluator.name());
        return buildDetail(interview);
    }

    @Transactional(readOnly = true)
    public List<MockInterviewSummary> list(Long userId) {
        List<MockInterview> interviews = interviewRepository.findByUserIdOrderByCreatedAtDesc(userId);
        if (interviews.isEmpty()) return List.of();
        List<Long> ids = interviews.stream().map(MockInterview::getId).toList();
        Map<Long, List<MockInterviewQuestion>> questionsByInterview = mockQuestionRepository.findByInterviewIdIn(ids).stream()
                .collect(Collectors.groupingBy(MockInterviewQuestion::getInterviewId));
        List<Long> mqIds = questionsByInterview.values().stream().flatMap(List::stream).map(MockInterviewQuestion::getId).toList();
        Set<Long> answered = mqIds.isEmpty() ? Set.of() : answerRepository.findByMockQuestionIdIn(mqIds).stream()
                .map(MockInterviewAnswer::getMockQuestionId).collect(Collectors.toSet());
        return interviews.stream().map(i -> {
            int count = (int) questionsByInterview.getOrDefault(i.getId(), List.of()).stream()
                    .filter(q -> answered.contains(q.getId())).count();
            return toSummary(i, count);
        }).toList();
    }

    @Transactional(readOnly = true)
    public MockInterviewDetail detail(Long userId, Long id) {
        return buildDetail(owned(userId, id));
    }

    @Transactional
    public SubmitAnswerResponse submitAnswer(Long userId, Long interviewId, Long mockQuestionId, SubmitAnswerRequest request) {
        MockInterview interview = owned(userId, interviewId);
        if (interview.getStatus() != MockInterviewStatus.IN_PROGRESS) {
            throw ApiException.conflict("INTERVIEW_COMPLETED", "This mock interview is already completed");
        }
        MockInterviewQuestion mq = mockQuestionRepository.findByIdAndInterviewId(mockQuestionId, interviewId)
                .orElseThrow(() -> ApiException.notFound("Interview question"));
        if (mq.getSequence() != interview.getCurrentIndex() + 1) {
            throw ApiException.conflict("OUT_OF_ORDER", "Answer the current question before moving on");
        }
        if (answerRepository.findByMockQuestionId(mq.getId()).isPresent()) {
            throw ApiException.conflict("ALREADY_ANSWERED", "This question has already been answered");
        }
        Question question = questionRepository.findById(mq.getQuestionId()).orElseThrow(() -> ApiException.notFound("Question"));
        String answerText = request.answerText().trim();
        if (answerText.isEmpty()) {
            throw ApiException.badRequest("EMPTY_ANSWER", "Write or dictate an answer before submitting");
        }
        String quick = questionAnswerRepository.findByQuestionIdAndAnswerFormat(question.getId(), AnswerFormat.QUICK)
                .map(QuestionAnswer::getContent).orElse("");
        String detailed = questionAnswerRepository.findByQuestionIdAndAnswerFormat(question.getId(), AnswerFormat.DETAILED)
                .map(QuestionAnswer::getContent).orElse("");
        String referenceModelAnswer = "Quick answer:\n" + quick + "\n\nDetailed explanation:\n" + detailed;

        RuleBasedEvaluator.Evaluation evaluation = interview.getEvaluator() == EvaluatorType.AI
                ? evaluateWithAi(userId, question, quick, detailed, referenceModelAnswer, answerText)
                : ruleBasedEvaluator.evaluate(question, quick, detailed, answerText);

        Instant now = Instant.now();
        MockInterviewAnswer answer = new MockInterviewAnswer();
        answer.setMockQuestionId(mq.getId());
        answer.setAnswerText(answerText);
        answer.setTechnicalAccuracy(evaluation.technicalAccuracy());
        answer.setDepth(evaluation.depth());
        answer.setPracticalExperience(evaluation.practicalExperience());
        answer.setProblemSolving(evaluation.problemSolving());
        answer.setCommunication(evaluation.communication());
        answer.setOverallScore(evaluation.overallScore());
        answer.setFeedback(evaluation.feedback());
        answer.setMissingConceptsJson(writeJson(evaluation.missingConcepts()));
        answer.setModelAnswer(evaluation.modelAnswer());
        answer.setEvaluator(interview.getEvaluator());
        answer.setCreatedAt(now);
        answer = answerRepository.save(answer);
        mq.setAnsweredAt(now);
        mockQuestionRepository.save(mq);

        List<MockInterviewQuestion> allQuestions = mockQuestionRepository.findByInterviewIdOrderBySequenceAsc(interviewId);
        interview.setCurrentIndex(mq.getSequence());
        boolean completed = interview.getCurrentIndex() >= interview.getQuestionCount();
        Map<Long, MockInterviewAnswer> answersByMq = new HashMap<>();
        for (MockInterviewAnswer a : answerRepository.findByMockQuestionIdIn(allQuestions.stream().map(MockInterviewQuestion::getId).toList())) {
            answersByMq.put(a.getMockQuestionId(), a);
        }
        answersByMq.put(mq.getId(), answer);
        if (completed) {
            double avg = answersByMq.values().stream().mapToDouble(MockInterviewAnswer::getOverallScore).average().orElse(0);
            interview.setTotalScore(round1(avg));
            interview.setStatus(MockInterviewStatus.COMPLETED);
            interview.setCompletedAt(now);
        }
        interviewRepository.save(interview);

        // Feed the result into the revision engine. The score maps to a 1-5 self-rating proxy.
        progressService.recordQuestionAttempt(userId, question.getId(), new ProgressService.AttemptCommand(
                ratingFromScore(evaluation.overallScore()), null, answerText, null, "MOCK_INTERVIEW"));
        if (completed) {
            auditService.record(userId, "MOCK_INTERVIEW_COMPLETED", "MOCK_INTERVIEW", interview.getId(),
                    "score=" + interview.getTotalScore() + ", evaluator=" + interview.getEvaluator());
        }

        MockQuestionView nextQuestion = null;
        if (!completed) {
            MockInterviewQuestion next = allQuestions.get(interview.getCurrentIndex());
            if (next.getAskedAt() == null) {
                next.setAskedAt(now);
                mockQuestionRepository.save(next);
            }
            nextQuestion = toQuestionView(next, questionRepository.findById(next.getQuestionId()).orElseThrow());
        }
        MockAnswerView answerView = toAnswerView(mq, question, answer);
        int answeredCount = answersByMq.size();
        return new SubmitAnswerResponse(answerView, nextQuestion, completed, interview.getTotalScore(),
                toSummary(interview, answeredCount));
    }

    @Transactional
    public MockInterviewDetail finish(Long userId, Long interviewId) {
        MockInterview interview = owned(userId, interviewId);
        if (interview.getStatus() == MockInterviewStatus.COMPLETED) {
            return buildDetail(interview);
        }
        List<MockInterviewQuestion> allQuestions = mockQuestionRepository.findByInterviewIdOrderBySequenceAsc(interviewId);
        List<Long> mqIds = allQuestions.stream().map(MockInterviewQuestion::getId).toList();
        List<MockInterviewAnswer> answers = mqIds.isEmpty() ? List.of() : answerRepository.findByMockQuestionIdIn(mqIds);
        if (!answers.isEmpty()) {
            double avg = answers.stream().mapToDouble(MockInterviewAnswer::getOverallScore).average().orElse(0);
            interview.setTotalScore(round1(avg));
        }
        interview.setStatus(MockInterviewStatus.COMPLETED);
        interview.setCompletedAt(Instant.now());
        interviewRepository.save(interview);
        auditService.record(userId, "MOCK_INTERVIEW_FINISHED", "MOCK_INTERVIEW", interview.getId(),
                "answered=" + answers.size() + "/" + interview.getQuestionCount());
        return buildDetail(interview);
    }

    private RuleBasedEvaluator.Evaluation evaluateWithAi(Long userId, Question question, String quick, String detailed,
                                                         String referenceModelAnswer, String answerText) {
        Subject subject = subjectRepository.findById(question.getSubjectId()).orElse(null);
        Topic topic = topicRepository.findById(question.getTopicId()).orElse(null);
        String userPrompt = "Question: " + question.getTitle()
                + "\nSubject: " + (subject == null ? "" : subject.getTitle())
                + "\nTopic: " + (topic == null ? "" : topic.getTitle())
                + "\nDifficulty: " + question.getDifficulty() + " | Experience level: " + question.getExperienceLevel()
                + "\nReference quick answer: " + quick
                + "\nReference detailed explanation: " + detailed
                + "\n\nCandidate answer:\n" + answerText;
        String raw = aiService.chat(userId, "mock.evaluate", AI_SYSTEM_PROMPT, userPrompt);
        try {
            String json = extractJsonObject(raw);
            JsonNode node = objectMapper.readTree(json);
            if (!node.isObject()) throw new IllegalArgumentException("not an object");
            double technical = requiredScore(node, "technicalAccuracy");
            double depth = requiredScore(node, "depth");
            double practical = requiredScore(node, "practicalExperience");
            double problemSolving = requiredScore(node, "problemSolving");
            double communication = requiredScore(node, "communication");
            double overall = node.has("overallScore") && node.get("overallScore").isNumber()
                    ? clampScore(node.get("overallScore").asDouble())
                    : round1(0.35 * technical + 0.20 * depth + 0.15 * practical + 0.15 * problemSolving + 0.15 * communication);
            String feedback = node.path("feedback").asText("").trim();
            if (feedback.isEmpty()) throw new IllegalArgumentException("missing feedback");
            List<String> missing = new ArrayList<>();
            if (node.path("missingConcepts").isArray()) {
                for (JsonNode n : node.path("missingConcepts")) {
                    if (n.isTextual() && !n.asText().isBlank() && missing.size() < 8) {
                        String value = n.asText().trim();
                        missing.add(value.length() > 100 ? value.substring(0, 100) : value);
                    }
                }
            }
            String modelAnswer = node.path("modelAnswer").asText("").trim();
            if (modelAnswer.isEmpty()) modelAnswer = referenceModelAnswer;
            return new RuleBasedEvaluator.Evaluation(round1(technical), round1(depth), round1(practical),
                    round1(problemSolving), round1(communication), round1(overall), feedback, missing, modelAnswer);
        } catch (ApiException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new ApiException(HttpStatus.BAD_GATEWAY, "AI_INVALID_RESPONSE",
                    "The AI provider returned an evaluation in an unexpected format. No score was saved; please retry.");
        }
    }

    private double requiredScore(JsonNode node, String field) {
        JsonNode value = node.get(field);
        if (value == null || !value.isNumber()) throw new IllegalArgumentException("missing score " + field);
        return clampScore(value.asDouble());
    }

    private double clampScore(double value) {
        return Math.max(0, Math.min(100, value));
    }

    private String extractJsonObject(String raw) {
        if (raw == null) throw new IllegalArgumentException("empty AI response");
        int start = raw.indexOf('{');
        int end = raw.lastIndexOf('}');
        if (start < 0 || end <= start) throw new IllegalArgumentException("no JSON object found");
        return raw.substring(start, end + 1);
    }

    private List<Question> selectQuestions(MockMode mode, int count) {
        List<String> slugs = new ArrayList<>();
        List<String> types = new ArrayList<>();
        switch (mode) {
            case CORE_JAVA -> slugs.addAll(List.of("core-java"));
            case ADVANCED_JAVA -> slugs.addAll(List.of("advanced-java", "jvm-performance", "multithreading-concurrency"));
            case SPRING_BOOT -> slugs.addAll(List.of("spring-framework", "spring-boot"));
            case SPRING_SECURITY -> slugs.addAll(List.of("spring-security"));
            case MICROSERVICES -> slugs.addAll(List.of("microservices"));
            case DATABASE_SQL -> slugs.addAll(List.of("database-sql", "hibernate-jpa"));
            case KAFKA -> slugs.addAll(List.of("kafka-messaging"));
            case CODING -> {
                slugs.addAll(List.of("advanced-java", "multithreading-concurrency", "core-java", "design-patterns"));
                types.add("CODING");
            }
            case SYSTEM_DESIGN -> {
                slugs.addAll(List.of("microservices", "kafka-messaging", "redis-caching", "database-sql", "design-patterns"));
                types.addAll(List.of("ARCHITECTURE", "SCENARIO"));
            }
            case AWS_DEVOPS -> slugs.addAll(List.of("aws-cloud", "docker-kubernetes", "cicd-devops"));
            case AI_ENGINEERING -> slugs.addAll(List.of("ai-engineering", "coding-agents"));
            case SENIOR_BACKEND -> slugs.addAll(List.of("microservices", "kafka-messaging", "database-sql", "redis-caching",
                    "multithreading-concurrency", "jvm-performance", "spring-boot"));
            case FULL_TECHNICAL -> {
                // all subjects
            }
        }
        List<Long> subjectIds;
        if (slugs.isEmpty()) {
            subjectIds = subjectRepository.findAllByOrderBySortOrderAsc().stream().map(Subject::getId).toList();
        } else {
            Map<String, Long> bySlug = subjectRepository.findAllByOrderBySortOrderAsc().stream()
                    .collect(Collectors.toMap(Subject::getSlug, Subject::getId));
            subjectIds = slugs.stream().map(bySlug::get).filter(Objects::nonNull).toList();
        }
        if (subjectIds.isEmpty()) return List.of();

        List<Question> selected = new ArrayList<>();
        if (!types.isEmpty()) {
            selected.addAll(questionRepository.findRandomBySubjectIdsAndTypes(subjectIds, types, count));
        }
        if (selected.size() < count) {
            Set<Long> existing = selected.stream().map(Question::getId).collect(Collectors.toSet());
            List<Question> fallback = questionRepository.findRandomBySubjectIds(subjectIds, count + existing.size() + 5);
            for (Question q : fallback) {
                if (selected.size() >= count) break;
                if (!existing.contains(q.getId())) {
                    selected.add(q);
                    existing.add(q.getId());
                }
            }
        }
        return selected;
    }

    private MockInterview owned(Long userId, Long id) {
        return interviewRepository.findByIdAndUserId(id, userId).orElseThrow(() -> ApiException.notFound("Mock interview"));
    }

    private MockInterviewDetail buildDetail(MockInterview interview) {
        List<MockInterviewQuestion> mqs = mockQuestionRepository.findByInterviewIdOrderBySequenceAsc(interview.getId());
        List<Long> questionIds = mqs.stream().map(MockInterviewQuestion::getQuestionId).distinct().toList();
        Map<Long, Question> questions = questionIds.isEmpty() ? Map.of() : questionRepository.findByIdIn(questionIds).stream()
                .collect(Collectors.toMap(Question::getId, Function.identity()));
        Map<Long, MockInterviewAnswer> answersByMq = mqs.isEmpty() ? Map.of() : answerRepository
                .findByMockQuestionIdIn(mqs.stream().map(MockInterviewQuestion::getId).toList()).stream()
                .collect(Collectors.toMap(MockInterviewAnswer::getMockQuestionId, Function.identity(), (a, b) -> a));

        List<MockAnswerView> answers = new ArrayList<>();
        MockQuestionView current = null;
        for (MockInterviewQuestion mq : mqs) {
            Question q = questions.get(mq.getQuestionId());
            if (q == null) continue;
            MockInterviewAnswer answer = answersByMq.get(mq.getId());
            if (answer != null) {
                answers.add(toAnswerView(mq, q, answer));
            } else if (current == null && interview.getStatus() == MockInterviewStatus.IN_PROGRESS) {
                current = toQuestionView(mq, q);
            }
        }
        return new MockInterviewDetail(interview.getId(), interview.getMode(), interview.getEvaluator(), interview.getTitle(),
                interview.getStatus(), interview.getQuestionCount(), interview.getCurrentIndex(), answers.size(), current,
                answers, interview.getTotalScore(), interview.getCreatedAt(), interview.getCompletedAt());
    }

    private MockQuestionView toQuestionView(MockInterviewQuestion mq, Question q) {
        Subject subject = subjectRepository.findById(q.getSubjectId()).orElse(null);
        Topic topic = topicRepository.findById(q.getTopicId()).orElse(null);
        return new MockQuestionView(mq.getId(), mq.getSequence(), q.getId(), q.getTitle(),
                topic == null ? null : topic.getTitle(), subject == null ? null : subject.getTitle(), q.getDifficulty(),
                q.getExperienceLevel(), q.getQuestionType(), q.getJavaVersion(), q.getSpringVersion());
    }

    private MockAnswerView toAnswerView(MockInterviewQuestion mq, Question q, MockInterviewAnswer a) {
        List<String> missing = new ArrayList<>();
        if (a.getMissingConceptsJson() != null) {
            try {
                for (JsonNode n : objectMapper.readTree(a.getMissingConceptsJson())) {
                    if (n.isTextual()) missing.add(n.asText());
                }
            } catch (Exception ignored) {
                // keep empty list
            }
        }
        return new MockAnswerView(mq.getSequence(), mq.getId(), q.getId(), q.getTitle(), a.getAnswerText(),
                new ScoreDimensions(a.getTechnicalAccuracy(), a.getDepth(), a.getPracticalExperience(),
                        a.getProblemSolving(), a.getCommunication()), a.getOverallScore(), a.getFeedback(), missing,
                a.getModelAnswer(), a.getEvaluator().name(), a.getCreatedAt());
    }

    private MockInterviewSummary toSummary(MockInterview i, int answeredCount) {
        return new MockInterviewSummary(i.getId(), i.getMode(), i.getEvaluator(), i.getTitle(), i.getStatus(),
                i.getQuestionCount(), answeredCount, i.getTotalScore(), i.getCreatedAt(), i.getCompletedAt());
    }

    private int ratingFromScore(double score) {
        if (score >= 85) return 5;
        if (score >= 70) return 4;
        if (score >= 55) return 3;
        if (score >= 40) return 2;
        return 1;
    }

    private String prettyMode(MockMode mode) {
        String[] parts = mode.name().toLowerCase(Locale.ROOT).split("_");
        StringBuilder sb = new StringBuilder();
        for (String p : parts) {
            if (!sb.isEmpty()) sb.append(' ');
            sb.append(Character.toUpperCase(p.charAt(0))).append(p.substring(1));
        }
        return sb.toString();
    }

    private String writeJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception ex) {
            return "[]";
        }
    }

    private double round1(double value) {
        return Math.round(value * 10.0) / 10.0;
    }
}
