package com.academy.learning;

import com.academy.coding.CodingProblem;
import com.academy.coding.CodingProblemRepository;
import com.academy.common.ApiException;
import com.academy.common.enums.*;
import com.academy.learning.RoadmapDtos.*;
import com.academy.question.*;
import com.academy.scenario.ProductionScenario;
import com.academy.scenario.ProductionScenarioRepository;
import com.academy.systemdesign.SystemDesignProblem;
import com.academy.systemdesign.SystemDesignProblemRepository;
import com.academy.user.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class RoadmapService {

    private record TopicRef(Subject subject, Topic topic) {
    }

    private final LearningPathRepository pathRepository;
    private final LearningTaskRepository taskRepository;
    private final SubjectRepository subjectRepository;
    private final TopicRepository topicRepository;
    private final QuestionRepository questionRepository;
    private final CodingProblemRepository codingRepository;
    private final SystemDesignProblemRepository designRepository;
    private final ProductionScenarioRepository scenarioRepository;
    private final UserProgressRepository progressRepository;
    private final UserRepository userRepository;

    public RoadmapService(LearningPathRepository pathRepository, LearningTaskRepository taskRepository,
                          SubjectRepository subjectRepository, TopicRepository topicRepository,
                          QuestionRepository questionRepository, CodingProblemRepository codingRepository,
                          SystemDesignProblemRepository designRepository, ProductionScenarioRepository scenarioRepository,
                          UserProgressRepository progressRepository, UserRepository userRepository) {
        this.pathRepository = pathRepository;
        this.taskRepository = taskRepository;
        this.subjectRepository = subjectRepository;
        this.topicRepository = topicRepository;
        this.questionRepository = questionRepository;
        this.codingRepository = codingRepository;
        this.designRepository = designRepository;
        this.scenarioRepository = scenarioRepository;
        this.progressRepository = progressRepository;
        this.userRepository = userRepository;
    }

    @Transactional
    public RoadmapDetail generate(Long userId, GenerateRoadmapRequest request) {
        userRepository.findById(userId).orElseThrow(() -> ApiException.notFound("User"));
        LocalDate start = request.startDate() == null ? LocalDate.now() : request.startDate();
        int dailyMinutes = request.dailyMinutes() == null ? 45 : request.dailyMinutes();
        int duration;
        LocalDate target;
        if (request.pathType() == PathType.CUSTOM) {
            if (request.targetDate() == null) {
                throw ApiException.badRequest("TARGET_DATE_REQUIRED", "A target date is required for a custom plan");
            }
            target = request.targetDate();
            long days = ChronoUnit.DAYS.between(start, target) + 1;
            if (days < 7 || days > 180) {
                throw ApiException.badRequest("INVALID_DURATION", "Custom plans must be between 7 and 180 days");
            }
            duration = (int) days;
        } else {
            duration = switch (request.pathType()) {
                case THIRTY_DAY -> 30;
                case FORTY_FIVE_DAY -> 45;
                case SIXTY_DAY -> 60;
                case NINETY_DAY -> 90;
                default -> 30;
            };
            target = start.plusDays(duration - 1L);
        }

        for (LearningPath existing : pathRepository.findByUserIdOrderByCreatedAtDesc(userId)) {
            if ("ACTIVE".equals(existing.getStatus())) {
                existing.setStatus("ARCHIVED");
                pathRepository.save(existing);
            }
        }

        LearningPath path = new LearningPath();
        path.setUserId(userId);
        path.setGoalType(request.goalType());
        path.setDurationDays(duration);
        path.setStartDate(start);
        path.setTargetDate(target);
        path.setDailyMinutes(dailyMinutes);
        path.setStatus("ACTIVE");
        path.setName(request.name() == null || request.name().isBlank()
                ? defaultName(request.goalType(), duration)
                : request.name().trim());
        path = pathRepository.save(path);

        List<LearningTask> tasks = buildTasks(path, start, target, userId);
        taskRepository.saveAll(tasks);
        return detail(userId, path.getId());
    }

    @Transactional(readOnly = true)
    public List<RoadmapSummary> list(Long userId) {
        return pathRepository.findByUserIdOrderByCreatedAtDesc(userId).stream().map(this::toSummary).toList();
    }

    @Transactional(readOnly = true)
    public RoadmapDetail detail(Long userId, Long pathId) {
        LearningPath path = ownedPath(userId, pathId);
        List<LearningTask> tasks = taskRepository.findByPathIdOrderByScheduledDateAscSortOrderAsc(pathId);
        return new RoadmapDetail(toSummary(path), tasks.stream().map(this::toTaskDto).toList());
    }

    @Transactional
    public TaskDto updateTask(Long userId, Long taskId, TaskUpdateRequest request) {
        LearningTask task = taskRepository.findById(taskId).orElseThrow(() -> ApiException.notFound("Task"));
        LearningPath path = ownedPath(userId, task.getPathId());
        if (request.status() != null) {
            task.setStatus(request.status());
        }
        if (request.scheduledDate() != null) {
            LocalDate date = request.scheduledDate();
            if (date.isBefore(path.getStartDate()) || date.isAfter(path.getTargetDate().plusDays(30))) {
                throw ApiException.badRequest("INVALID_TASK_DATE", "Task date must be within the roadmap window");
            }
            task.setScheduledDate(date);
            task.setDayNumber((int) Math.max(1, ChronoUnit.DAYS.between(path.getStartDate(), date) + 1));
        }
        task = taskRepository.save(task);

        long total = taskRepository.countByPathId(path.getId());
        long completed = taskRepository.countByPathIdAndStatus(path.getId(), TaskStatus.COMPLETED);
        if (total > 0 && completed == total) {
            path.setStatus("COMPLETED");
        } else if ("COMPLETED".equals(path.getStatus())) {
            path.setStatus("ACTIVE");
        }
        pathRepository.save(path);
        return toTaskDto(task);
    }

    @Transactional
    public RoadmapDetail adapt(Long userId, Long pathId) {
        LearningPath path = ownedPath(userId, pathId);
        LocalDate today = LocalDate.now();
        if (today.isAfter(path.getTargetDate())) {
            throw ApiException.badRequest("ROADMAP_EXPIRED", "The target date has passed. Generate a new roadmap instead.");
        }
        LocalDate from = today.isBefore(path.getStartDate()) ? path.getStartDate() : today;
        taskRepository.deleteByPathIdAndStatusAndScheduledDateGreaterThanEqual(pathId, TaskStatus.PENDING, from);
        List<LearningTask> tasks = buildTasks(path, from, path.getTargetDate(), userId);
        taskRepository.saveAll(tasks);
        if ("COMPLETED".equals(path.getStatus())) {
            path.setStatus("ACTIVE");
            pathRepository.save(path);
        }
        return detail(userId, pathId);
    }

    private List<LearningTask> buildTasks(LearningPath path, LocalDate from, LocalDate to, Long userId) {
        PlanPools pools = buildPools(path.getGoalType(), userId);
        List<LearningTask> tasks = new ArrayList<>();
        long totalDays = ChronoUnit.DAYS.between(path.getStartDate(), to) + 1;
        int offset = (int) Math.max(0, ChronoUnit.DAYS.between(path.getStartDate(), from));
        int dayCounter = 0;
        for (LocalDate date = from; !date.isAfter(to); date = date.plusDays(1)) {
            int dayNumber = offset + dayCounter + 1;
            int absoluteDay = dayNumber;
            boolean senior = path.getGoalType() == GoalType.FULL_INTERVIEW || path.getGoalType() == GoalType.SENIOR_BACKEND;
            int daily = path.getDailyMinutes();

            List<Slot> slots = new ArrayList<>();
            slots.add(new Slot(SlotKind.TOPIC, 0.27));
            slots.add(new Slot(SlotKind.QUESTIONS, 0.23));
            slots.add(new Slot(SlotKind.REVISION, 0.12));
            boolean codingDay = daily >= 75 || absoluteDay % 2 == 0;
            if (codingDay && !pools.coding.isEmpty()) {
                slots.add(new Slot(SlotKind.CODING, 0.28));
            }
            boolean extraDay = (senior && (daily >= 80 || absoluteDay % 3 == 0))
                    || (daily >= 100 && absoluteDay % 2 == 0);
            if (extraDay) {
                slots.add(new Slot(SlotKind.EXTRA, 0.24));
            }
            double totalWeight = slots.stream().mapToDouble(Slot::weight).sum();
            int order = 0;
            for (Slot slot : slots) {
                int minutes = Math.max(10, (int) Math.round(daily * slot.weight() / totalWeight / 5.0) * 5);
                LearningTask task = switch (slot.kind()) {
                    case TOPIC -> topicTask(pools, path, date, dayNumber, order, minutes);
                    case QUESTIONS -> questionTask(pools, path, date, dayNumber, order, minutes);
                    case CODING -> codingTask(pools, path, date, dayNumber, order, minutes);
                    case REVISION -> revisionTask(path, date, dayNumber, order, minutes);
                    case EXTRA -> extraTask(pools, path, date, dayNumber, order, minutes, dayCounter);
                };
                if (task != null) {
                    tasks.add(task);
                    order++;
                }
            }
            dayCounter++;
        }
        return tasks;
    }

    private enum SlotKind {
        TOPIC, QUESTIONS, CODING, REVISION, EXTRA
    }

    private record Slot(SlotKind kind, double weight) {
    }

    private static final class PlanPools {
        List<Subject> subjects = new ArrayList<>();
        List<TopicRef> topics = new ArrayList<>();
        List<Question> questions = new ArrayList<>();
        List<CodingProblem> coding = new ArrayList<>();
        List<SystemDesignProblem> designs = new ArrayList<>();
        List<ProductionScenario> scenarios = new ArrayList<>();
        final Map<Long, Integer> subjectRank = new HashMap<>();
        int topicIndex;
        int questionIndex;
        int codingIndex;
        int designIndex;
        int scenarioIndex;
        int extraIndex;
        int mockIndex;
    }

    private PlanPools buildPools(GoalType goal, Long userId) {
        PlanPools pools = new PlanPools();
        List<String> subjectSlugs = subjectSlugsFor(goal);
        List<Subject> allSubjects = subjectRepository.findAllByOrderBySortOrderAsc();
        Map<String, Subject> bySlug = allSubjects.stream().collect(Collectors.toMap(Subject::getSlug, Function.identity()));
        if (subjectSlugs.isEmpty()) {
            pools.subjects.addAll(allSubjects);
        } else {
            for (String slug : subjectSlugs) {
                Subject s = bySlug.get(slug);
                if (s != null) pools.subjects.add(s);
            }
        }

        // Weakness weighting: more needs-revision / learning questions => earlier in the plan.
        Map<Long, UserProgress> progressByQuestion = progressRepository.findByUserIdAndEntityType(userId, EntityType.QUESTION)
                .stream().collect(Collectors.toMap(UserProgress::getEntityId, Function.identity(), (a, b) -> a));
        Map<Long, Question> questionById = questionRepository.findByPublicationStatus(QuestionService.PUBLISHED).stream()
                .collect(Collectors.toMap(Question::getId, Function.identity()));
        Map<Long, Integer> subjectWeakness = new HashMap<>();
        for (UserProgress p : progressByQuestion.values()) {
            Question q = questionById.get(p.getEntityId());
            if (q == null || p.getStatus() == ProgressStatus.NOT_STARTED) continue;
            int weight = switch (p.getStatus()) {
                case NEEDS_REVISION -> 3;
                case LEARNING -> 2;
                case MASTERED -> -1;
                default -> 0;
            };
            subjectWeakness.merge(q.getSubjectId(), weight, Integer::sum);
        }
        for (int i = 0; i < pools.subjects.size(); i++) {
            pools.subjectRank.put(pools.subjects.get(i).getId(), i);
        }
        pools.subjects.sort(Comparator
                .comparingInt((Subject s) -> -subjectWeakness.getOrDefault(s.getId(), 0))
                .thenComparingInt(Subject::getSortOrder));

        Map<Long, List<Topic>> topicsBySubject = topicRepository.findAllByOrderBySubjectIdAscSortOrderAsc().stream()
                .collect(Collectors.groupingBy(Topic::getSubjectId));
        Map<Long, List<Question>> questionsBySubject = questionRepository.findByPublicationStatus(QuestionService.PUBLISHED).stream()
                .collect(Collectors.groupingBy(Question::getSubjectId));
        for (Subject s : pools.subjects) {
            for (Topic t : topicsBySubject.getOrDefault(s.getId(), List.of())) {
                pools.topics.add(new TopicRef(s, t));
            }
            List<Question> questions = new ArrayList<>(questionsBySubject.getOrDefault(s.getId(), List.of()));
            questions.sort(Comparator.comparingInt(Question::getSortOrder).thenComparing(Question::getId));
            pools.questions.addAll(questions);
        }
        pools.coding.addAll(codingRepository.findAllByOrderBySortOrderAsc());
        if (goal == GoalType.SENIOR_BACKEND || goal == GoalType.FULL_INTERVIEW) {
            pools.designs.addAll(designRepository.findAllByOrderBySortOrderAsc());
            pools.scenarios.addAll(scenarioRepository.findAllByOrderBySortOrderAsc());
        } else {
            pools.designs.addAll(designRepository.findAllByOrderBySortOrderAsc().stream()
                    .filter(d -> "LLD".equals(d.getCategory())).toList());
        }
        return pools;
    }

    private List<String> subjectSlugsFor(GoalType goal) {
        return switch (goal) {
            case JAVA -> List.of("core-java", "advanced-java", "jvm-performance", "multithreading-concurrency", "design-patterns");
            case SPRING_BOOT -> List.of("spring-framework", "spring-boot", "spring-security", "hibernate-jpa", "database-sql");
            case SENIOR_BACKEND -> List.of("microservices", "kafka-messaging", "redis-caching", "database-sql",
                    "jvm-performance", "multithreading-concurrency", "spring-boot", "aws-cloud", "docker-kubernetes",
                    "cicd-devops", "design-patterns", "core-java");
            case FULL_INTERVIEW -> List.of();
        };
    }

    private LearningTask baseTask(LearningPath path, LocalDate date, int dayNumber, int order, TaskType type, int minutes) {
        LearningTask task = new LearningTask();
        task.setPathId(path.getId());
        task.setDayNumber(dayNumber);
        task.setScheduledDate(date);
        task.setTaskType(type);
        task.setEstimatedMinutes(minutes);
        task.setSortOrder(order);
        task.setStatus(TaskStatus.PENDING);
        return task;
    }

    private LearningTask topicTask(PlanPools pools, LearningPath path, LocalDate date, int dayNumber, int order, int minutes) {
        if (pools.topics.isEmpty()) return null;
        TopicRef ref = pools.topics.get(pools.topicIndex++ % pools.topics.size());
        LearningTask task = baseTask(path, date, dayNumber, order, TaskType.TOPIC, minutes);
        task.setTitle(truncate("Study: " + ref.topic().getTitle(), 250));
        task.setDescription("Work through " + ref.topic().getTitle() + " in " + ref.subject().getTitle()
                + ". Explain the core ideas aloud without notes, then list two production implications.");
        task.setSubjectId(ref.subject().getId());
        task.setTopicId(ref.topic().getId());
        return task;
    }

    private LearningTask questionTask(PlanPools pools, LearningPath path, LocalDate date, int dayNumber, int order, int minutes) {
        if (pools.questions.isEmpty()) return null;
        Question q = pools.questions.get(pools.questionIndex++ % pools.questions.size());
        LearningTask task = baseTask(path, date, dayNumber, order, TaskType.QUESTIONS, minutes);
        task.setTitle(truncate("Interview question: " + q.getTitle(), 250));
        task.setDescription("Answer aloud in 60 seconds, then compare with the Quick, Detailed and Real-world answers. "
                + "Self-rate your answer so the revision engine can schedule it.");
        task.setSubjectId(q.getSubjectId());
        task.setTopicId(q.getTopicId());
        task.setQuestionId(q.getId());
        return task;
    }

    private LearningTask codingTask(PlanPools pools, LearningPath path, LocalDate date, int dayNumber, int order, int minutes) {
        if (pools.coding.isEmpty()) return null;
        CodingProblem p = pools.coding.get(pools.codingIndex++ % pools.coding.size());
        LearningTask task = baseTask(path, date, dayNumber, order, TaskType.CODING, minutes);
        task.setTitle(truncate("Solve: " + p.getTitle(), 250));
        task.setDescription("Write the Java solution in the Monaco practice editor, reason about edge cases and complexity, "
                + "then reveal the reference solution and record your attempt.");
        task.setCodingProblemId(p.getId());
        return task;
    }

    private LearningTask revisionTask(LearningPath path, LocalDate date, int dayNumber, int order, int minutes) {
        LearningTask task = baseTask(path, date, dayNumber, order, TaskType.REVISION, minutes);
        task.setTitle("Revision: clear today's spaced-repetition queue");
        task.setDescription("Open the Revision Center and review every due question. Give a spoken answer before checking "
                + "the model answer; weak answers return sooner.");
        return task;
    }

    private LearningTask extraTask(PlanPools pools, LearningPath path, LocalDate date, int dayNumber, int order,
                                   int minutes, int dayCounter) {
        int selector = pools.extraIndex++;
        if (selector % 3 == 0 && !pools.designs.isEmpty()) {
            SystemDesignProblem p = pools.designs.get(pools.designIndex++ % pools.designs.size());
            LearningTask task = baseTask(path, date, dayNumber, order, TaskType.SYSTEM_DESIGN, minutes);
            task.setTitle(truncate("System design: " + p.getTitle(), 250));
            task.setDescription("Spend 5 minutes clarifying requirements, estimate capacity, sketch the architecture, "
                    + "then compare your trade-offs with the full design walkthrough.");
            task.setSystemDesignId(p.getId());
            return task;
        }
        if (selector % 3 == 1 && !pools.scenarios.isEmpty()) {
            ProductionScenario s = pools.scenarios.get(pools.scenarioIndex++ % pools.scenarios.size());
            LearningTask task = baseTask(path, date, dayNumber, order, TaskType.SCENARIO, minutes);
            task.setTitle(truncate("Troubleshoot: " + s.getTitle(), 250));
            task.setDescription("Walk through symptoms, hypotheses, investigation tools and root causes before reading "
                    + "the resolution. Practise delivering the interview-ready answer.");
            task.setScenarioId(s.getId());
            return task;
        }
        MockMode[] modes = path.getGoalType() == GoalType.JAVA
                ? new MockMode[]{MockMode.CORE_JAVA, MockMode.ADVANCED_JAVA, MockMode.CODING}
                : path.getGoalType() == GoalType.SPRING_BOOT
                ? new MockMode[]{MockMode.SPRING_BOOT, MockMode.SPRING_SECURITY, MockMode.SPRING_BOOT}
                : new MockMode[]{MockMode.SENIOR_BACKEND, MockMode.SYSTEM_DESIGN, MockMode.FULL_TECHNICAL};
        MockMode mode = modes[pools.mockIndex++ % modes.length];
        LearningTask task = baseTask(path, date, dayNumber, order, TaskType.MOCK, minutes);
        task.setTitle("Mock interview: " + mode.name().replace('_', ' ') + " round");
        task.setDescription("Run a timed mock interview, answer each question aloud before reading feedback, and note "
                + "the missing concepts to review next.");
        return task;
    }

    private LearningTask taskByPlaceholder() {
        return null;
    }

    private RoadmapSummary toSummary(LearningPath path) {
        List<LearningTask> tasks = taskRepository.findByPathIdOrderByScheduledDateAscSortOrderAsc(path.getId());
        long completed = tasks.stream().filter(t -> t.getStatus() == TaskStatus.COMPLETED).count();
        int percent = tasks.isEmpty() ? 0 : (int) Math.round(completed * 100.0 / tasks.size());
        long day = ChronoUnit.DAYS.between(path.getStartDate(), LocalDate.now()) + 1;
        int currentDay = (int) Math.max(1, Math.min(path.getDurationDays(), day));
        return new RoadmapSummary(path.getId(), path.getName(), path.getGoalType(), path.getDurationDays(),
                path.getStartDate(), path.getTargetDate(), path.getDailyMinutes(), path.getStatus(),
                tasks.size(), completed, percent, currentDay, path.getCreatedAt());
    }

    private TaskDto toTaskDto(LearningTask t) {
        Subject subject = t.getSubjectId() == null ? null : subjectRepository.findById(t.getSubjectId()).orElse(null);
        Topic topic = t.getTopicId() == null ? null : topicRepository.findById(t.getTopicId()).orElse(null);
        Question question = t.getQuestionId() == null ? null : questionRepository.findById(t.getQuestionId()).orElse(null);
        CodingProblem coding = t.getCodingProblemId() == null ? null : codingRepository.findById(t.getCodingProblemId()).orElse(null);
        SystemDesignProblem design = t.getSystemDesignId() == null ? null : designRepository.findById(t.getSystemDesignId()).orElse(null);
        ProductionScenario scenario = t.getScenarioId() == null ? null : scenarioRepository.findById(t.getScenarioId()).orElse(null);
        return new TaskDto(t.getId(), t.getDayNumber(), t.getScheduledDate(), t.getTitle(), t.getDescription(), t.getTaskType(),
                t.getSubjectId(), subject == null ? null : subject.getTitle(),
                t.getTopicId(), topic == null ? null : topic.getTitle(),
                t.getQuestionId(), question == null ? null : question.getTitle(), question == null ? null : question.getSlug(),
                t.getCodingProblemId(), coding == null ? null : coding.getTitle(), coding == null ? null : coding.getSlug(),
                t.getSystemDesignId(), design == null ? null : design.getTitle(), design == null ? null : design.getSlug(),
                t.getScenarioId(), scenario == null ? null : scenario.getTitle(), scenario == null ? null : scenario.getSlug(),
                t.getEstimatedMinutes(), t.getStatus(), t.getSortOrder());
    }

    private LearningPath ownedPath(Long userId, Long pathId) {
        return pathRepository.findByIdAndUserId(pathId, userId).orElseThrow(() -> ApiException.notFound("Roadmap"));
    }

    private String defaultName(GoalType goal, int duration) {
        String label = switch (goal) {
            case JAVA -> "Java Interview";
            case SPRING_BOOT -> "Spring Boot Interview";
            case SENIOR_BACKEND -> "Senior Backend Interview";
            case FULL_INTERVIEW -> "Full Technical Interview";
        };
        return label + " · " + duration + "-day plan";
    }

    private String truncate(String value, int max) {
        return value.length() <= max ? value : value.substring(0, max - 1) + "…";
    }
}
