package com.academy.resource;

import com.academy.common.ApiException;
import com.academy.question.Subject;
import com.academy.question.SubjectRepository;
import com.academy.question.Topic;
import com.academy.question.TopicRepository;
import org.springframework.stereotype.Component;

import java.util.*;

/**
 * Heuristic subject/topic identification for admin-ingested content. Works without AI:
 * scores explicit keyword hits in the page title, URL and extracted text against the
 * curriculum subjects and topics. Administrators can always override the assignment
 * while reviewing the imported resource or its extracted draft questions.
 */
@Component
public class IngestionClassifier {

    public record Classification(
            Long subjectId, String subjectSlug, String subjectTitle,
            Long topicId, String topicSlug, String topicTitle, String topicLabel,
            boolean subjectDetected, boolean topicCreated
    ) {
    }

    private static final Map<String, List<String>> SUBJECT_KEYWORDS = new LinkedHashMap<>();

    static {
        SUBJECT_KEYWORDS.put("core-java", List.of("core java", "java 8", "java 17", "java 21", "equals(", "hashcode", "hashmap", "arraylist", "collections framework", "generics", "stream api", "lambda expression", "optional", "sealed class", "pattern matching", "immutability", "interface", "polymorphism", "exception handling"));
        SUBJECT_KEYWORDS.put("advanced-java", List.of("reflection", "dynamic proxy", "cglib", "annotation processing", "custom annotation", "java nio", "bytebuffer", "selector", "serialization", "deserialization", "methodhandle", "varhandle", "invocationhandler", "serializable"));
        SUBJECT_KEYWORDS.put("jvm-performance", List.of("jvm", "garbage collection", "garbage collector", "g1", "zgc", "shenandoah", "heap dump", "thread dump", "java flight recorder", "jfr", "class loading", "classloader", "metaspace", "outofmemoryerror", "jit", "jvm tuning", "memory leak", "gc pause", "stop-the-world"));
        SUBJECT_KEYWORDS.put("multithreading-concurrency", List.of("multithreading", "concurrency", "synchronized", "volatile", "reentrantlock", "stampedlock", "executor", "thread pool", "completablefuture", "atomicinteger", "concurrenthashmap", "race condition", "deadlock", "virtual thread", "threadlocal", "blockingqueue", "java memory model", "happens-before", "future", "parallel stream"));
        SUBJECT_KEYWORDS.put("design-patterns", List.of("design pattern", "factory pattern", "builder pattern", "singleton", "adapter pattern", "decorator", "proxy pattern", "strategy pattern", "observer pattern", "template method", "chain of responsibility", "hexagonal architecture", "clean architecture", "solid principles", "dependency injection", "facade", "domain-driven", "ddd", "repository pattern", "creational", "behavioral pattern", "structural pattern"));
        SUBJECT_KEYWORDS.put("spring-framework", List.of("spring framework", "ioc container", "applicationcontext", "beanfactory", "spring bean", "bean lifecycle", "aop", "aspectj", "pointcut", "@transactional", "transaction propagation", "dispatcherservlet", "spring mvc", "@restcontroller", "@component", "@autowired", "circular dependency", "spring proxy", "self-invocation", "spring core"));
        SUBJECT_KEYWORDS.put("spring-boot", List.of("spring boot", "auto-configuration", "autoconfiguration", "@springbootapplication", "spring boot starter", "starter dependency", "actuator", "configurationproperties", "application.yml", "spring profile", "spring boot test", "mockmvc", "testcontainers", "embedded tomcat", "spring boot 3", "graceful shutdown", "health endpoint", "banner"));
        SUBJECT_KEYWORDS.put("spring-security", List.of("spring security", "jwt", "json web token", "oauth2", "openid connect", "oidc", "authentication", "authorization", "security filter chain", "csrf", "cors", "bcrypt", "securitycontext", "granted authority", "method security", "preauthorize", "access token", "refresh token", "resource server", "password encoder"));
        SUBJECT_KEYWORDS.put("hibernate-jpa", List.of("hibernate", "jpa", "jakarta persistence", "@entity", "entitymanager", "persistence context", "lazy loading", "eager fetching", "n+1", "first-level cache", "second-level cache", "optimistic locking", "@version", "cascade type", "fetch type", "jpql", "spring data jpa", "ddl-auto", "orphanremoval", "flush"));
        SUBJECT_KEYWORDS.put("database-sql", List.of("sql", "postgresql", "postgres", "database index", "b-tree", "explain analyze", "query plan", "window function", "transaction isolation", "mvcc", "vacuum", "deadlock", "connection pool", "hikari", "query tuning", "composite index", "covering index", "acid", "normalization", "pg_stat", "seq scan", "index scan", "partitioning", "join"));
        SUBJECT_KEYWORDS.put("microservices", List.of("microservice", "service mesh", "api gateway", "circuit breaker", "bulkhead", "rate limiting", "service discovery", "eureka", "consul", "client-side load balancing", "saga pattern", "transactional outbox", "eventual consistency", "distributed transaction", "idempotency", "idempotent consumer", "grpc", "bff", "bounded context", "distributed tracing", "resilience"));
        SUBJECT_KEYWORDS.put("kafka-messaging", List.of("kafka", "apache kafka", "consumer group", "consumer lag", "partition", "replication factor", "offset commit", "at-least-once", "exactly-once", "rebalance", "dead letter topic", "schema registry", "log compaction", "event streaming", "producer", "broker", "kafka streams", "rabbitmq", "message queue", "pub/sub"));
        SUBJECT_KEYWORDS.put("redis-caching", List.of("redis", "caching", "cache-aside", "cache stampede", "thundering herd", "time to live", "ttl", "eviction policy", "lru", "lfu", "rdb", "aof", "redis sentinel", "redis cluster", "distributed lock", "redlock", "sorted set", "redis pub", "lua script", "rate limiter", "hot key"));
        SUBJECT_KEYWORDS.put("aws-cloud", List.of("aws", "amazon web services", "ec2", "s3 bucket", "lambda", "ecs", "fargate", "eks", "rds", "aurora", "dynamodb", "elasticache", "sqs", "sns", "eventbridge", "cloudwatch", "iam role", "iam policy", "vpc", "route 53", "cloudfront", "kms", "secrets manager", "step functions", "serverless", "spot instance", "auto scaling"));
        SUBJECT_KEYWORDS.put("docker-kubernetes", List.of("docker", "dockerfile", "docker compose", "container image", "image layer", "multi-stage build", "kubernetes", "k8s", "kubectl", "pod", "deployment", "statefulset", "daemonset", "configmap", "readiness probe", "liveness probe", "startup probe", "ingress", "namespace", "horizontal pod autoscaler", "persistent volume", "helm", "kubelet", "rolling update"));
        SUBJECT_KEYWORDS.put("cicd-devops", List.of("ci/cd", "continuous integration", "continuous delivery", "continuous deployment", "pipeline", "github actions", "jenkins", "gitlab ci", "build artifact", "terraform", "infrastructure as code", "blue-green", "blue/green", "canary deployment", "feature flag", "rollback", "slo", "sli", "sla", "prometheus", "grafana", "alerting", "incident", "postmortem", "runbook", "opentelemetry", "devops", "deployment strategy"));
        SUBJECT_KEYWORDS.put("ai-engineering", List.of("llm", "large language model", "generative ai", "prompt engineering", "rag", "retrieval-augmented generation", "retrieval augmented generation", "embedding", "vector database", "vector search", "context window", "hallucination", "openai", "spring ai", "langchain", "function calling", "reranking", "chunking", "fine-tuning", "prompt injection", "guardrail", "semantic search", "token limit", "temperature"));
        SUBJECT_KEYWORDS.put("coding-agents", List.of("coding agent", "agentic", "ai agent", "model context protocol", "mcp server", "mcp client", "tool calling", "tool use", "agent loop", "planning loop", "context engineering", "agent sandbox", "code generation agent", "copilot", "claude code", "cursor", "multi-agent", "verification loop", "code review agent", "agent memory", "human-in-the-loop"));
        SUBJECT_KEYWORDS.put("system-design", List.of("system design", "high-level design", "high level design", "hld", "low-level design", "low level design", "lld", "scalability", "sharding", "replication", "cap theorem", "load balancer", "cdn", "rate limiter design", "url shortener", "news feed", "chat system", "distributed cache", "capacity estimation", "availability", "consistency", "fault tolerance", "throughput", "latency budget"));
        SUBJECT_KEYWORDS.put("production-troubleshooting", List.of("production outage", "production incident", "troubleshooting", "root cause", "latency spike", "cpu spike", "memory leak", "outofmemory", "5xx", "503", "504", "error rate", "hotfix", "rollback", "postmortem", "on-call", "crashloopbackoff", "slow query", "connection leak", "disk full", "degraded", "health check", "circuit open", "gc overhead", "incident response"));
    }

    private static final Set<String> STOP_WORDS = Set.of("the", "and", "for", "with", "from", "that", "this", "your", "into", "when", "what", "how", "why", "are", "was", "will", "can", "vs", "a", "an", "of", "to", "in", "on", "or", "is", "it");

    private final SubjectRepository subjectRepository;
    private final TopicRepository topicRepository;

    public IngestionClassifier(SubjectRepository subjectRepository, TopicRepository topicRepository) {
        this.subjectRepository = subjectRepository;
        this.topicRepository = topicRepository;
    }

    public Classification classify(String title, String content, String url,
                                   Long requestedSubjectId, String requestedTopicLabel) {
        List<Subject> subjects = subjectRepository.findAllByOrderBySortOrderAsc();
        if (subjects.isEmpty()) {
            throw new ApiException(org.springframework.http.HttpStatus.INTERNAL_SERVER_ERROR, "NO_SUBJECTS",
                    "Curriculum subjects are not seeded");
        }
        Subject subject = null;
        boolean detected = false;
        if (requestedSubjectId != null) {
            subject = subjectRepository.findById(requestedSubjectId)
                    .orElseThrow(() -> ApiException.badRequest("INVALID_SUBJECT", "Subject does not exist"));
        }
        if (subject == null) {
            subject = detectSubject(subjects, title, content, url);
            detected = true;
        }
        TopicResult topicResult;
        if (requestedTopicLabel != null && !requestedTopicLabel.isBlank()) {
            topicResult = findOrCreateTopic(subject, requestedTopicLabel.trim());
        } else {
            topicResult = detectOrCreateTopic(subject, title, content);
        }
        Topic topic = topicResult.topic();
        return new Classification(subject.getId(), subject.getSlug(), subject.getTitle(),
                topic.getId(), topic.getSlug(), topic.getTitle(),
                requestedTopicLabel == null || requestedTopicLabel.isBlank() ? topic.getTitle() : requestedTopicLabel.trim(),
                detected, topicResult.created());
    }

    private Subject detectSubject(List<Subject> subjects, String title, String content, String url) {
        String t = safe(title).toLowerCase(Locale.ROOT);
        String u = safe(url).toLowerCase(Locale.ROOT);
        String c = safe(content).toLowerCase(Locale.ROOT);
        Subject best = subjects.get(0);
        int bestScore = -1;
        for (Subject subject : subjects) {
            int score = 0;
            List<String> keywords = SUBJECT_KEYWORDS.getOrDefault(subject.getSlug(), List.of());
            for (String keyword : keywords) {
                int inTitle = occurrences(t, keyword);
                int inUrl = occurrences(u, keyword);
                int inContent = Math.min(6, occurrences(c, keyword));
                score += inTitle * 6 + inUrl * 2 + inContent;
            }
            for (String token : titleWords(subject.getTitle())) {
                score += occurrences(t, token) * 2;
            }
            if (score > bestScore) {
                bestScore = score;
                best = subject;
            }
        }
        return best;
    }

    private record TopicResult(Topic topic, boolean created) {
    }

    private TopicResult detectOrCreateTopic(Subject subject, String title, String content) {
        List<Topic> topics = topicRepository.findBySubjectIdOrderBySortOrderAsc(subject.getId());
        String text = (safe(title) + " " + safe(content)).toLowerCase(Locale.ROOT);
        Topic best = null;
        int bestScore = 1;
        for (Topic topic : topics) {
            if ("ingested-insights".equals(topic.getSlug())) continue;
            int score = 0;
            for (String token : titleWords(topic.getTitle())) {
                score += Math.min(4, occurrences(text, token));
            }
            score += occurrences(text, safe(topic.getSlug()).replace('-', ' ')) * 2;
            if (score > bestScore) {
                bestScore = score;
                best = topic;
            }
        }
        if (best != null) return new TopicResult(best, false);
        return findOrCreateTopic(subject, "Ingested Insights");
    }

    private TopicResult findOrCreateTopic(Subject subject, String label) {
        String normalized = label.trim();
        String slug = slugify(normalized);
        if (slug.isBlank()) slug = "ingested-insights";
        for (Topic existing : topicRepository.findBySubjectIdOrderBySortOrderAsc(subject.getId())) {
            if (existing.getSlug().equalsIgnoreCase(slug) || existing.getTitle().equalsIgnoreCase(normalized)) {
                return new TopicResult(existing, false);
            }
        }
        String candidateSlug = slug;
        int suffix = 2;
        while (topicRepository.findBySubjectIdAndSlug(subject.getId(), candidateSlug).isPresent()) {
            candidateSlug = slug + "-" + suffix++;
        }
        int maxOrder = topicRepository.findBySubjectIdOrderBySortOrderAsc(subject.getId()).stream()
                .mapToInt(Topic::getSortOrder).max().orElse(0);
        Topic topic = new Topic();
        topic.setSubjectId(subject.getId());
        topic.setSlug(candidateSlug);
        topic.setTitle(normalized.length() > 180 ? normalized.substring(0, 180) : normalized);
        topic.setDescription("Topic created from an admin-reviewed ingested resource.");
        topic.setLevel("INTERMEDIATE");
        topic.setSortOrder(maxOrder + 1);
        topic = topicRepository.save(topic);
        return new TopicResult(topic, true);
    }

    private List<String> titleWords(String value) {
        List<String> words = new ArrayList<>();
        if (value == null) return words;
        for (String raw : value.toLowerCase(Locale.ROOT).split("[^a-z0-9]+")) {
            if (raw.length() >= 4 && !STOP_WORDS.contains(raw) && !words.contains(raw)) words.add(raw);
        }
        return words;
    }

    private int occurrences(String haystack, String needle) {
        if (haystack == null || needle == null || needle.isBlank()) return 0;
        int count = 0;
        int from = 0;
        while (count < 20) {
            int idx = haystack.indexOf(needle, from);
            if (idx < 0) break;
            count++;
            from = idx + needle.length();
        }
        return count;
    }

    private String safe(String value) {
        return value == null ? "" : value;
    }

    public static String slugify(String value) {
        if (value == null) return "item";
        String slug = value.toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "-")
                .replaceAll("^-+|-+$", "");
        if (slug.isBlank()) slug = "item";
        return slug.length() > 120 ? slug.substring(0, 120).replaceAll("-+$", "") : slug;
    }
}
