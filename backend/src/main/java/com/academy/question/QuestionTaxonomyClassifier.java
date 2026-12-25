package com.academy.question;

import org.springframework.stereotype.Component;

import java.util.*;

/**
 * Deterministic taxonomy classifier over the seeded subject/topic structure.
 * Scores explicit domain keywords in the title, tags and answer text and returns
 * NEEDS_REVIEW instead of guessing when evidence is weak or ambiguous.
 */
@Component
public class QuestionTaxonomyClassifier {

    public record Classification(
            Long subjectId,
            String subjectSlug,
            String subjectTitle,
            Long topicId,
            String topicSlug,
            String topicTitle,
            String status,
            double confidence,
            int topScore,
            int runnerUpScore,
            int margin,
            String reason,
            List<String> evidence,
            List<String> matchedSubjectKeywords,
            List<String> matchedTopicKeywords
    ) {
        public boolean confident() {
            return "CONFIDENT".equals(status);
        }
    }

    private static final int TITLE_WEIGHT = 6;
    private static final int TAGS_WEIGHT = 4;
    private static final int QUICK_WEIGHT = 2;
    private static final int DETAILED_WEIGHT = 2;
    private static final int REAL_WORLD_WEIGHT = 1;
    private static final int SUPPORT_WEIGHT = 1;
    private static final int MIN_CONFIDENT_SCORE = 7;
    private static final int STRONG_SCORE = 13;
    private static final int MIN_MARGIN = 2;

    private static final Map<String, List<String>> SUBJECT_RULES = new LinkedHashMap<>();
    private static final Map<String, List<String>> TOPIC_RULES = new LinkedHashMap<>();

    static {
        SUBJECT_RULES.put("core-java", List.of(
                "core java", "collections framework", "collection framework", "hashmap", "hashset",
                "arraylist", "linkedlist", "equals", "hashcode", "oop", "solid principles",
                "inheritance", "polymorphism", "encapsulation", "abstraction", "exception handling",
                "checked exception", "unchecked exception", "try-with-resources", "generics", "type erasure",
                "wildcard", "pecs", "stream api", "java stream", "lambda expression", "functional interface",
                "optional", "string pool", "immutability", "immutable class"));
        SUBJECT_RULES.put("advanced-java", List.of(
                "advanced java", "reflection", "annotation processing", "custom annotation", "retention policy",
                "dynamic proxy", "jdk proxy", "cglib", "invocationhandler", "java nio", "bytebuffer",
                "selector", "memory-mapped", "java serialization", "deserialization", "serializable",
                "serialversionuid", "sealed class", "pattern matching", "text block"));
        SUBJECT_RULES.put("jvm-performance", List.of(
                "jvm", "garbage collection", "garbage collector", "gc pause", "g1", "zgc", "shenandoah",
                "heap dump", "heap memory", "young generation", "old generation", "metaspace",
                "outofmemoryerror", "memory leak", "class loading", "classloader", "delegation model",
                "jit", "jvm tuning", "jvm flags", "java flight recorder", "jfr", "thread dump", "profiling",
                "stop-the-world"));
        SUBJECT_RULES.put("multithreading-concurrency", List.of(
                "multithreading", "concurrency", "synchronized", "volatile", "reentrantlock", "stampedlock",
                "deadlock", "race condition", "happens-before", "java memory model", "jmm", "threadlocal",
                "thread pool", "executor", "threadpoolexecutor", "completablefuture", "forkjoin",
                "virtual thread", "blockingqueue", "concurrenthashmap", "copyonwritearraylist",
                "atomicinteger", "wait notify", "condition variable", "thread lifecycle", "parallel stream"));
        SUBJECT_RULES.put("design-patterns", List.of(
                "design pattern", "factory pattern", "abstract factory", "builder pattern", "singleton",
                "prototype pattern", "adapter pattern", "decorator pattern", "proxy pattern", "facade",
                "composite pattern", "strategy pattern", "observer pattern", "template method",
                "chain of responsibility", "command pattern", "creational pattern", "structural pattern",
                "behavioral pattern", "clean architecture", "hexagonal architecture", "domain-driven design",
                "ddd", "repository pattern", "clean code"));
        SUBJECT_RULES.put("spring-framework", List.of(
                "spring framework", "spring core", "ioc container", "bean lifecycle", "spring bean",
                "beanfactory", "applicationcontext", "dependency injection", "circular dependency",
                "bean scope", "aop", "aspectj", "pointcut", "spring proxy", "self-invocation",
                "transaction propagation", "declarative transaction", "dispatcherservlet", "spring mvc"));
        SUBJECT_RULES.put("spring-boot", List.of(
                "spring boot", "auto-configuration", "autoconfiguration", "springbootapplication",
                "spring boot starter", "starter dependency", "conditional annotation", "configurationproperties",
                "application.yml", "application.properties", "spring profile", "actuator", "health endpoint",
                "micrometer", "graceful shutdown", "spring boot test", "mockmvc", "testcontainers",
                "embedded tomcat"));
        SUBJECT_RULES.put("spring-security", List.of(
                "spring security", "jwt", "json web token", "oauth2", "openid connect", "oidc",
                "authentication", "authorization", "security filter chain", "securitycontext", "bcrypt",
                "password encoder", "preauthorize", "method security", "granted authority", "csrf", "cors",
                "access token", "refresh token", "resource server", "authorization code"));
        SUBJECT_RULES.put("hibernate-jpa", List.of(
                "hibernate", "jpa", "jakarta persistence", "entity mapping", "persistence context",
                "lazy loading", "eager fetching", "fetch type", "n+1", "first-level cache", "second-level cache",
                "optimistic locking", "pessimistic lock", "cascade type", "orphanremoval", "jpql",
                "spring data jpa", "ddl-auto", "dirty checking", "join fetch"));
        SUBJECT_RULES.put("database-sql", List.of(
                "sql", "postgresql", "postgres", "database index", "indexing", "b-tree", "explain analyze",
                "query plan", "window function", "transaction isolation", "mvcc", "vacuum", "connection pool",
                "hikari", "query tuning", "composite index", "covering index", "acid", "normalization",
                "pg_stat", "seq scan", "index scan", "sql join", "inner join", "left join"));
        SUBJECT_RULES.put("microservices", List.of(
                "microservice", "distributed system", "microservices", "service mesh", "api gateway",
                "circuit breaker", "bulkhead", "service discovery", "eureka", "consul",
                "client-side load balancing", "saga pattern", "transactional outbox", "eventual consistency",
                "distributed transaction", "idempotent consumer", "bounded context", "grpc", "bff",
                "distributed tracing", "resilience"));
        SUBJECT_RULES.put("kafka-messaging", List.of(
                "kafka", "apache kafka", "consumer group", "consumer lag", "partition", "replication factor",
                "offset commit", "at-least-once", "exactly-once", "rebalance", "dead letter topic",
                "schema registry", "log compaction", "event streaming", "kafka producer", "kafka broker",
                "kafka streams", "message queue", "rabbitmq", "pub/sub"));
        SUBJECT_RULES.put("redis-caching", List.of(
                "redis", "cache-aside", "cache stampede", "thundering herd", "cache penetration",
                "cache avalanche", "cache invalidation", "eviction policy", "redis sentinel",
                "redis cluster", "distributed lock", "redlock", "sorted set", "lua script",
                "rate limiter", "hot key", "caching", "ttl", "rdb", "aof"));
        SUBJECT_RULES.put("aws-cloud", List.of(
                "aws", "amazon web services", "ec2", "s3 bucket", "lambda", "ecs", "fargate", "eks", "rds",
                "aurora", "dynamodb", "elasticache", "sqs", "sns", "eventbridge", "cloudwatch", "iam role",
                "iam policy", "vpc", "route 53", "cloudfront", "kms", "secrets manager", "step functions",
                "serverless", "spot instance", "auto scaling"));
        SUBJECT_RULES.put("docker-kubernetes", List.of(
                "docker", "dockerfile", "docker compose", "container image", "image layer", "multi-stage build",
                "kubernetes", "k8s", "kubectl", "pod", "deployment", "statefulset", "daemonset", "configmap",
                "readiness probe", "liveness probe", "startup probe", "ingress", "namespace",
                "horizontal pod autoscaler", "persistent volume", "helm", "kubelet", "rolling update"));
        SUBJECT_RULES.put("cicd-devops", List.of(
                "ci/cd", "continuous integration", "continuous delivery", "continuous deployment", "ci pipeline",
                "github actions", "jenkins", "gitlab ci", "pipeline", "terraform", "infrastructure as code",
                "blue-green", "blue/green", "canary deployment", "feature flag", "rollback", "slo", "sli",
                "sla", "prometheus", "grafana", "alerting", "incident", "postmortem", "runbook",
                "opentelemetry", "devops", "deployment strategy"));
        SUBJECT_RULES.put("ai-engineering", List.of(
                "llm", "large language model", "generative ai", "prompt engineering", "rag",
                "retrieval-augmented generation", "retrieval augmented generation", "embedding",
                "vector database", "vector search", "context window", "hallucination", "openai",
                "spring ai", "langchain", "function calling", "reranking", "chunking", "fine-tuning",
                "prompt injection", "guardrail", "semantic search", "token limit", "temperature"));
        SUBJECT_RULES.put("coding-agents", List.of(
                "coding agent", "agentic", "ai agent", "model context protocol", "mcp server", "mcp client",
                "tool calling", "tool use", "agent loop", "planning loop", "context engineering",
                "agent sandbox", "code generation agent", "copilot", "claude code", "cursor", "multi-agent",
                "verification loop", "code review agent", "agent memory", "human-in-the-loop"));
        SUBJECT_RULES.put("system-design", List.of(
                "system design", "high-level design", "high level design", "hld", "low-level design",
                "low level design", "lld", "scalability", "sharding", "cap theorem", "load balancer", "cdn",
                "rate limiter design", "url shortener", "news feed", "chat system", "distributed cache",
                "capacity estimation", "fault tolerance", "throughput", "latency budget", "design case study"));
        SUBJECT_RULES.put("production-troubleshooting", List.of(
                "production outage", "production incident", "troubleshooting", "root cause", "latency spike",
                "cpu spike", "memory leak", "outofmemory", "5xx", "503", "504", "error rate", "hotfix",
                "postmortem", "on-call", "crashloopbackoff", "slow query", "connection leak", "disk full",
                "degraded", "health check", "circuit open", "gc overhead", "incident response"));

        TOPIC_RULES.put("core-java/oop-solid", List.of(
                "oop", "solid principles", "encapsulation", "inheritance", "polymorphism", "abstraction",
                "composition over inheritance", "interface vs abstract class", "cohesion", "coupling",
                "object-oriented"));
        TOPIC_RULES.put("core-java/collections", List.of(
                "hashmap", "hashset", "arraylist", "linkedlist", "collections framework", "collection framework",
                "equals", "hashcode", "list vs set", "treeset", "linkedhashmap", "map internals",
                "bucket collision", "rehashing"));
        TOPIC_RULES.put("core-java/exceptions-generics", List.of(
                "exception handling", "checked exception", "unchecked exception", "try-with-resources",
                "custom exception", "generics", "type erasure", "wildcard", "pecs", "generic type"));
        TOPIC_RULES.put("core-java/streams-functional", List.of(
                "stream api", "java stream", "stream pipeline", "lambda expression", "functional interface",
                "collectors", "optional", "map filter reduce", "parallel stream"));

        TOPIC_RULES.put("advanced-java/reflection-annotations", List.of(
                "reflection", "custom annotation", "retention policy", "annotation processing",
                "runtime introspection", "annotation retention"));
        TOPIC_RULES.put("advanced-java/dynamic-proxies", List.of(
                "dynamic proxy", "jdk proxy", "cglib", "invocationhandler", "proxy creation"));
        TOPIC_RULES.put("advanced-java/io-nio", List.of(
                "java nio", "nio", "bytebuffer", "selector", "memory-mapped", "filechannel",
                "inputstream", "outputstream", "non-blocking io"));
        TOPIC_RULES.put("advanced-java/serialization", List.of(
                "java serialization", "serialization", "deserialization", "serializable", "serialversionuid",
                "sealed class", "record class", "pattern matching", "text block"));

        TOPIC_RULES.put("jvm-performance/memory-gc", List.of(
                "garbage collection", "garbage collector", "gc", "gc pause", "g1", "zgc", "shenandoah",
                "heap", "heap dump", "metaspace", "outofmemory", "memory leak", "stop-the-world",
                "young generation", "old generation", "jvm memory"));
        TOPIC_RULES.put("jvm-performance/classloading", List.of(
                "class loading", "classloader", "bootstrap classloader", "delegation model", "classpath",
                "class initialization"));
        TOPIC_RULES.put("jvm-performance/profiling-tuning", List.of(
                "profiling", "jfr", "java flight recorder", "thread dump", "jvm tuning", "jit",
                "jvm flags", "gc tuning", "performance tuning"));

        TOPIC_RULES.put("multithreading-concurrency/thread-basics-locks", List.of(
                "synchronized", "volatile", "reentrantlock", "stampedlock", "deadlock", "race condition",
                "happens-before", "java memory model", "jmm", "threadlocal", "wait notify",
                "condition variable", "thread lifecycle", "lock", "visibility", "atomicity"));
        TOPIC_RULES.put("multithreading-concurrency/executors-pools", List.of(
                "executor", "thread pool", "threadpoolexecutor", "forkjoin", "virtual thread",
                "executorservice", "task queue", "rejection policy"));
        TOPIC_RULES.put("multithreading-concurrency/concurrent-collections", List.of(
                "concurrenthashmap", "copyonwritearraylist", "blockingqueue", "concurrentlinkedqueue",
                "atomicinteger", "concurrent collection", "concurrent map"));
        TOPIC_RULES.put("multithreading-concurrency/completable-future", List.of(
                "completablefuture", "supplyasync", "runasync", "thencompose", "thenapply",
                "asynchronous pipeline", "async timeout"));

        TOPIC_RULES.put("design-patterns/creational", List.of(
                "factory pattern", "abstract factory", "builder pattern", "singleton", "prototype pattern",
                "creational pattern"));
        TOPIC_RULES.put("design-patterns/structural", List.of(
                "adapter pattern", "decorator pattern", "proxy pattern", "facade", "composite pattern",
                "bridge pattern", "structural pattern"));
        TOPIC_RULES.put("design-patterns/behavioral", List.of(
                "strategy pattern", "observer pattern", "template method", "chain of responsibility",
                "command pattern", "state pattern", "behavioral pattern"));
        TOPIC_RULES.put("design-patterns/architecture-principles", List.of(
                "clean architecture", "hexagonal architecture", "domain-driven design", "ddd",
                "repository pattern", "clean code", "cohesion", "coupling", "architecture principle"));

        TOPIC_RULES.put("spring-framework/ioc-beans", List.of(
                "ioc container", "bean lifecycle", "spring bean", "beanfactory", "applicationcontext",
                "dependency injection", "circular dependency", "bean scope", "autowired", "spring core",
                "spring framework"));
        TOPIC_RULES.put("spring-framework/aop", List.of(
                "aop", "aspectj", "pointcut", "advice", "spring proxy", "self-invocation", "aspect-oriented"));
        TOPIC_RULES.put("spring-framework/transactions", List.of(
                "transaction propagation", "declarative transaction", "transaction boundary",
                "rollback rule", "propagation behavior", "read-only transaction"));
        TOPIC_RULES.put("spring-framework/web-mvc", List.of(
                "dispatcherservlet", "spring mvc", "restcontroller", "requestmapping",
                "argument resolver", "content negotiation", "spring web"));

        TOPIC_RULES.put("spring-boot/auto-configuration", List.of(
                "auto-configuration", "autoconfiguration", "springbootapplication", "spring boot starter",
                "starter dependency", "conditional annotation", "spring factories", "auto configuration"));
        TOPIC_RULES.put("spring-boot/configuration", List.of(
                "application.yml", "application.properties", "configurationproperties", "spring profile",
                "property source", "configuration property", "spring boot configuration"));
        TOPIC_RULES.put("spring-boot/actuator-observability", List.of(
                "actuator", "health endpoint", "micrometer", "graceful shutdown", "spring boot metrics",
                "observability endpoint", "readiness probe"));
        TOPIC_RULES.put("spring-boot/testing", List.of(
                "spring boot test", "mockmvc", "testcontainers", "springboottest", "webmvctest",
                "datajpatest", "context caching"));

        TOPIC_RULES.put("spring-security/authentication-jwt", List.of(
                "spring security", "jwt", "json web token", "authentication", "security filter chain",
                "securitycontext", "bcrypt", "password encoder", "access token", "refresh token",
                "stateless session", "authorization header"));
        TOPIC_RULES.put("spring-security/authorization", List.of(
                "authorization", "preauthorize", "method security", "granted authority",
                "role-based access", "requestmatcher", "access decision", "authorities"));
        TOPIC_RULES.put("spring-security/oauth2-security", List.of(
                "oauth2", "oidc", "openid connect", "csrf", "cors", "authorization code flow",
                "resource server", "token relay", "scopes", "security misconfiguration"));

        TOPIC_RULES.put("hibernate-jpa/entity-mapping", List.of(
                "hibernate entity", "entity mapping", "@entity", "jpa entity", "embedded type",
                "attribute converter", "ddl-auto", "jakarta persistence", "hibernate mapping",
                "identity generation"));
        TOPIC_RULES.put("hibernate-jpa/relationships-fetching", List.of(
                "lazy loading", "eager fetching", "fetch type", "join fetch", "n+1", "hibernate relationship",
                "onetomany", "manytoone", "manytomany", "onetone", "lazy vs eager"));
        TOPIC_RULES.put("hibernate-jpa/caching-performance", List.of(
                "first-level cache", "second-level cache", "hibernate cache", "batch insert",
                "persistence context cache", "hibernate performance"));
        TOPIC_RULES.put("hibernate-jpa/transactions-locking", List.of(
                "optimistic locking", "pessimistic lock", "cascade type", "orphanremoval",
                "dirty checking", "hibernate transaction", "jpa transaction", "version column", "flush mode"));

        TOPIC_RULES.put("database-sql/sql-fundamentals", List.of(
                "sql", "sql query", "inner join", "left join", "sql join", "group by", "having",
                "subquery", "primary key", "foreign key", "normalization", "acid"));
        TOPIC_RULES.put("database-sql/indexing-query-tuning", List.of(
                "database index", "indexing", "b-tree", "composite index", "covering index",
                "query plan", "explain analyze", "seq scan", "index scan", "query tuning",
                "slow query", "sql index"));
        TOPIC_RULES.put("database-sql/transactions-isolation", List.of(
                "transaction isolation", "mvcc", "read committed", "repeatable read", "dirty read",
                "phantom read", "database transaction", "isolation level"));
        TOPIC_RULES.put("database-sql/postgres-operations", List.of(
                "postgresql", "postgres", "pg_stat", "vacuum", "connection pool", "hikari",
                "partitioning", "postgres replication", "autovacuum"));

        TOPIC_RULES.put("microservices/decomposition-communication", List.of(
                "microservice", "microservices", "bounded context", "grpc", "bff", "api composition",
                "service decomposition", "distributed system", "inter-service", "distributed tracing"));
        TOPIC_RULES.put("microservices/resilience-patterns", List.of(
                "circuit breaker", "bulkhead", "rate limiting", "resilience", "retry", "fallback",
                "retry storm", "fault tolerance", "timeout"));
        TOPIC_RULES.put("microservices/discovery-gateway", List.of(
                "service discovery", "eureka", "consul", "api gateway", "client-side load balancing",
                "load balancing", "service mesh", "gateway"));
        TOPIC_RULES.put("microservices/distributed-data", List.of(
                "saga pattern", "saga", "transactional outbox", "eventual consistency",
                "distributed transaction", "idempotent consumer", "idempotency", "cqrs", "event sourcing"));

        TOPIC_RULES.put("kafka-messaging/kafka-fundamentals", List.of(
                "kafka", "apache kafka", "kafka broker", "kafka topic", "kafka producer",
                "event streaming", "message queue", "rabbitmq", "pub/sub", "log compaction"));
        TOPIC_RULES.put("kafka-messaging/delivery-semantics", List.of(
                "delivery semantics", "at-least-once", "at-most-once", "exactly-once", "acknowledgment",
                "idempotent producer", "message ordering", "delivery guarantee"));
        TOPIC_RULES.put("kafka-messaging/consumers-groups", List.of(
                "consumer group", "consumer lag", "partition", "offset commit", "rebalance",
                "kafka consumer", "partition assignment"));
        TOPIC_RULES.put("kafka-messaging/operations-schema", List.of(
                "schema registry", "kafka monitor", "kafka operation", "retention policy",
                "dead letter topic", "kafka streams", "replication factor"));

        TOPIC_RULES.put("redis-caching/caching-strategies", List.of(
                "caching", "cache-aside", "cache stampede", "thundering herd", "cache penetration",
                "cache avalanche", "cache invalidation", "write-through", "write-behind"));
        TOPIC_RULES.put("redis-caching/data-structures", List.of(
                "redis", "sorted set", "redis hash", "redis list", "bitmap", "hyperloglog",
                "redis data structure", "redis set"));
        TOPIC_RULES.put("redis-caching/eviction-persistence", List.of(
                "eviction policy", "ttl", "lru", "lfu", "rdb", "aof", "redis persistence",
                "redis sentinel", "redis cluster"));
        TOPIC_RULES.put("redis-caching/distributed-locks", List.of(
                "distributed lock", "redlock", "redis lock", "rate limiter", "lua script", "hot key"));

        TOPIC_RULES.put("aws-cloud/core-services", List.of(
                "aws", "amazon web services", "ec2", "ecs", "eks", "fargate", "vpc", "route 53",
                "cloudfront", "auto scaling", "spot instance"));
        TOPIC_RULES.put("aws-cloud/storage-databases", List.of(
                "s3", "s3 bucket", "rds", "aurora", "dynamodb", "elasticache", "ebs", "aws storage"));
        TOPIC_RULES.put("aws-cloud/messaging-serverless", List.of(
                "sqs", "sns", "eventbridge", "lambda", "serverless", "step functions"));
        TOPIC_RULES.put("aws-cloud/security-cost", List.of(
                "iam role", "iam policy", "iam", "kms", "secrets manager", "cloudwatch",
                "aws security", "cost optimization"));

        TOPIC_RULES.put("docker-kubernetes/docker-images", List.of(
                "docker", "dockerfile", "docker compose", "container image", "image layer",
                "multi-stage build", "docker image"));
        TOPIC_RULES.put("docker-kubernetes/kubernetes-workloads", List.of(
                "kubernetes", "k8s", "kubectl", "pod", "deployment", "statefulset", "daemonset",
                "rolling update", "horizontal pod autoscaler"));
        TOPIC_RULES.put("docker-kubernetes/networking-storage", List.of(
                "configmap", "ingress", "namespace", "persistent volume", "kubernetes service",
                "kubernetes networking", "pvc"));
        TOPIC_RULES.put("docker-kubernetes/deployments-observability", List.of(
                "readiness probe", "liveness probe", "startup probe", "helm", "kubelet",
                "kubernetes observability", "container logs"));

        TOPIC_RULES.put("cicd-devops/ci-pipelines", List.of(
                "ci/cd", "continuous integration", "continuous delivery", "continuous deployment",
                "ci pipeline", "github actions", "jenkins", "gitlab ci", "build artifact"));
        TOPIC_RULES.put("cicd-devops/deployment-strategies", List.of(
                "blue-green", "blue/green", "canary deployment", "deployment strategy", "feature flag",
                "rollback"));
        TOPIC_RULES.put("cicd-devops/infrastructure-as-code", List.of(
                "terraform", "infrastructure as code", "ansible", "cloudformation", "pulumi"));
        TOPIC_RULES.put("cicd-devops/monitoring-sre", List.of(
                "prometheus", "grafana", "alerting", "slo", "sli", "sla", "incident", "postmortem",
                "runbook", "on-call", "opentelemetry", "observability"));

        TOPIC_RULES.put("ai-engineering/llm-fundamentals", List.of(
                "llm", "large language model", "generative ai", "prompt engineering", "token limit",
                "context window", "temperature", "hallucination"));
        TOPIC_RULES.put("ai-engineering/spring-ai-integration", List.of(
                "spring ai", "chatclient", "java ai integration", "spring ai integration"));
        TOPIC_RULES.put("ai-engineering/rag-embeddings", List.of(
                "rag", "retrieval-augmented generation", "retrieval augmented generation", "embedding",
                "vector database", "vector search", "semantic search", "chunking", "reranking"));
        TOPIC_RULES.put("ai-engineering/ai-safety-evaluation", List.of(
                "prompt injection", "guardrail", "ai safety", "ai evaluation", "ai cost", "token cost"));

        TOPIC_RULES.put("coding-agents/agent-architecture", List.of(
                "coding agent", "agentic", "ai agent", "agent loop", "planning loop", "multi-agent",
                "agent memory"));
        TOPIC_RULES.put("coding-agents/tool-calling", List.of(
                "model context protocol", "mcp server", "mcp client", "tool calling", "tool use", "mcp"));
        TOPIC_RULES.put("coding-agents/context-engineering", List.of(
                "context engineering", "context compression", "context management"));
        TOPIC_RULES.put("coding-agents/agent-verification", List.of(
                "verification loop", "code review agent", "human-in-the-loop", "agent sandbox",
                "code generation agent", "copilot", "claude code"));

        TOPIC_RULES.put("system-design/hld-fundamentals", List.of(
                "system design", "high-level design", "high level design", "hld", "scalability",
                "cap theorem", "load balancer", "cdn", "capacity estimation", "availability",
                "fault tolerance", "scaling"));
        TOPIC_RULES.put("system-design/lld-oop-design", List.of(
                "low-level design", "low level design", "lld", "object modelling", "object modeling",
                "class diagram"));
        TOPIC_RULES.put("system-design/data-storage-design", List.of(
                "sharding", "replication", "distributed cache", "database design", "data storage design"));
        TOPIC_RULES.put("system-design/messaging-resilience-design", List.of(
                "rate limiter design", "message queue design", "resilience design",
                "messaging design", "notification system design"));
        TOPIC_RULES.put("system-design/design-case-studies", List.of(
                "url shortener", "news feed", "chat system", "design rate limiter", "design notification",
                "design case study", "design url shortener"));

        TOPIC_RULES.put("production-troubleshooting/jvm-memory-triage", List.of(
                "memory leak", "outofmemory", "heap dump", "gc overhead", "cpu spike", "thread dump",
                "jvm triage"));
        TOPIC_RULES.put("production-troubleshooting/latency-throughput", List.of(
                "latency spike", "slow response", "throughput drop", "high latency", "request timeout",
                "load spike"));
        TOPIC_RULES.put("production-troubleshooting/database-incidents", List.of(
                "slow query", "connection leak", "database outage", "replication lag",
                "database incident", "connection pool exhaustion"));
        TOPIC_RULES.put("production-troubleshooting/distributed-messaging-incidents", List.of(
                "consumer lag", "kafka lag", "message backlog", "retry storm", "service outage",
                "distributed trace"));
        TOPIC_RULES.put("production-troubleshooting/observability-incident-response", List.of(
                "production incident", "production outage", "postmortem", "on-call", "incident response",
                "health check", "5xx", "503", "504", "error rate"));
    }

    public Classification classify(String title, String quick, String detailed, String realWorld,
                                   String practicalExample, String codeExample, List<String> tags,
                                   List<Subject> subjects, List<Topic> topics) {
        if (subjects == null || subjects.isEmpty()) {
            return new Classification(null, null, null, null, null, null, "NEEDS_REVIEW", 0.0, 0, 0, 0,
                    "No subjects are available in the taxonomy.", List.of(), List.of(), List.of());
        }
        Map<String, String> fields = new LinkedHashMap<>();
        fields.put("title", title);
        fields.put("tags", tags == null ? "" : String.join(" ", tags));
        fields.put("quick", quick);
        fields.put("detailed", detailed);
        fields.put("realWorld", realWorld);
        fields.put("practical", practicalExample);
        fields.put("code", codeExample);
        Map<String, String> normalizedFields = new LinkedHashMap<>();
        fields.forEach((key, value) -> normalizedFields.put(key, " " + QuestionTextNormalizer.normalize(value) + " "));

        List<Subject> orderedSubjects = new ArrayList<>(subjects);
        orderedSubjects.sort(Comparator.comparing(Subject::getSortOrder).thenComparing(Subject::getId,
                Comparator.nullsLast(Comparator.naturalOrder())));
        Map<Long, List<Topic>> topicsBySubject = new HashMap<>();
        if (topics != null) {
            for (Topic topic : topics) topicsBySubject.computeIfAbsent(topic.getSubjectId(), k -> new ArrayList<>()).add(topic);
        }
        topicsBySubject.values().forEach(list -> list.sort(Comparator.comparing(Topic::getSortOrder)
                .thenComparing(Topic::getId, Comparator.nullsLast(Comparator.naturalOrder()))));

        record Candidate(Subject subject, Topic topic, int subjectScore, int topicScore, List<String> subjectHits,
                         List<String> topicHits) {
            int total() {
                return subjectScore + topicScore;
            }
        }

        List<Candidate> candidates = new ArrayList<>();
        for (Subject subject : orderedSubjects) {
            List<String> subjectKeywords = SUBJECT_RULES.getOrDefault(subject.getSlug(), List.of());
            KeywordScore subjectScore = scoreKeywords(normalizedFields, subjectKeywords);
            List<Topic> subjectTopics = topicsBySubject.getOrDefault(subject.getId(), List.of());
            if (subjectTopics.isEmpty()) {
                candidates.add(new Candidate(subject, null, subjectScore.score(), 0, subjectScore.matches(), List.of()));
                continue;
            }
            for (Topic topic : subjectTopics) {
                String key = subject.getSlug() + "/" + topic.getSlug();
                List<String> topicKeywords = TOPIC_RULES.getOrDefault(key, List.of());
                KeywordScore topicScore = scoreKeywords(normalizedFields, topicKeywords);
                candidates.add(new Candidate(subject, topic, subjectScore.score(), topicScore.score(),
                        subjectScore.matches(), topicScore.matches()));
            }
        }
        if (candidates.isEmpty()) {
            Subject subject = orderedSubjects.get(0);
            return new Classification(subject.getId(), subject.getSlug(), subject.getTitle(), null, null, null,
                    "NEEDS_REVIEW", 0.0, 0, 0, 0, "No topic taxonomy is available for the subject.",
                    List.of(), List.of(), List.of());
        }

        candidates.sort((a, b) -> {
            int cmp = Integer.compare(b.total(), a.total());
            if (cmp != 0) return cmp;
            cmp = Integer.compare(b.topicScore(), a.topicScore());
            if (cmp != 0) return cmp;
            cmp = Integer.compare(a.subject().getSortOrder(), b.subject().getSortOrder());
            if (cmp != 0) return cmp;
            return Comparator.nullsLast(Comparator.<Long>naturalOrder()).compare(
                    a.topic() == null ? null : a.topic().getId(),
                    b.topic() == null ? null : b.topic().getId());
        });
        Candidate best = candidates.get(0);
        Candidate second = candidates.size() > 1 ? candidates.get(1) : null;
        int bestScore = best.total();
        int runnerUp = second == null ? 0 : second.total();
        int margin = Math.max(0, bestScore - runnerUp);
        boolean subjectMatched = !best.subjectHits().isEmpty();
        boolean topicMatched = best.topic() != null && !best.topicHits().isEmpty();
        boolean confident = subjectMatched && topicMatched && bestScore >= MIN_CONFIDENT_SCORE
                && (margin >= MIN_MARGIN || bestScore >= STRONG_SCORE);
        String status = confident ? "CONFIDENT" : "NEEDS_REVIEW";

        List<String> evidence = new ArrayList<>();
        for (String hit : best.subjectHits()) evidence.add("subject: " + hit);
        for (String hit : best.topicHits()) evidence.add("topic: " + hit);
        evidence = evidence.stream().distinct().limit(8).toList();

        double confidence = 0.0;
        if (bestScore > 0) {
            double strength = Math.min(1.0, bestScore / 18.0);
            double separation = 0.7 + 0.3 * Math.min(1.0, margin / (double) Math.max(bestScore, 1));
            confidence = Math.round(strength * separation * 100.0) / 100.0;
        }
        String reason;
        if (confident) {
            reason = "Matched " + String.join(", ", best.subjectHits().stream().limit(3).toList());
            if (best.topicHits() != null && !best.topicHits().isEmpty()) {
                reason += " and " + String.join(", ", best.topicHits().stream().limit(3).toList());
            }
        } else if (!subjectMatched && !topicMatched) {
            reason = "No clear taxonomy keywords were found in the title, tags or answer text; marked Needs Review instead of guessing.";
        } else if (!topicMatched) {
            reason = "Subject evidence was found, but no topic keyword reliably matched; marked Needs Review.";
        } else if (bestScore < MIN_CONFIDENT_SCORE) {
            reason = "Weak keyword evidence (score " + bestScore + "); marked Needs Review instead of guessing.";
        } else {
            reason = "Ambiguous taxonomy match (top score " + bestScore + ", runner-up " + runnerUp + "); marked Needs Review.";
        }
        return new Classification(best.subject().getId(), best.subject().getSlug(), best.subject().getTitle(),
                best.topic() == null ? null : best.topic().getId(),
                best.topic() == null ? null : best.topic().getSlug(),
                best.topic() == null ? null : best.topic().getTitle(),
                status, confidence, bestScore, runnerUp, margin, reason, evidence,
                best.subjectHits(), best.topicHits());
    }

    private record KeywordScore(int score, List<String> matches) {
    }

    private KeywordScore scoreKeywords(Map<String, String> fields, List<String> keywords) {
        if (keywords == null || keywords.isEmpty()) return new KeywordScore(0, List.of());
        int total = 0;
        List<String> matches = new ArrayList<>();
        for (String keyword : keywords) {
            String phrase = QuestionTextNormalizer.normalize(keyword);
            if (phrase.isBlank()) continue;
            String padded = " " + phrase + " ";
            int phraseScore = 0;
            boolean matched = false;
            for (Map.Entry<String, String> entry : fields.entrySet()) {
                int occurrences = countOccurrences(entry.getValue(), padded);
                if (occurrences <= 0) continue;
                matched = true;
                int weight = fieldWeight(entry.getKey());
                int multiplier = Math.min(occurrences, 2);
                int specificity = phrase.contains(" ") ? 1 : 0;
                phraseScore += (weight + specificity) * multiplier;
            }
            if (matched) {
                total += phraseScore;
                matches.add(keyword + " (+" + phraseScore + ")");
            }
        }
        matches.sort(Comparator.comparingInt((String item) -> parseScore(item)).reversed()
                .thenComparing(Comparator.naturalOrder()));
        return new KeywordScore(total, matches);
    }

    private int parseScore(String item) {
        int start = item.lastIndexOf("(+");
        if (start < 0) return 0;
        try {
            return Integer.parseInt(item.substring(start + 2, item.length() - 1));
        } catch (Exception ex) {
            return 0;
        }
    }

    private int fieldWeight(String field) {
        return switch (field) {
            case "title" -> TITLE_WEIGHT;
            case "tags" -> TAGS_WEIGHT;
            case "quick" -> QUICK_WEIGHT;
            case "detailed" -> DETAILED_WEIGHT;
            case "realWorld" -> REAL_WORLD_WEIGHT;
            default -> SUPPORT_WEIGHT;
        };
    }

    private int countOccurrences(String paddedText, String paddedPhrase) {
        if (paddedText == null || paddedPhrase == null || paddedPhrase.isBlank()) return 0;
        if (paddedText.length() < paddedPhrase.length()) return 0;
        int count = 0;
        int from = 0;
        while (count < 5) {
            int idx = paddedText.indexOf(paddedPhrase, from);
            if (idx < 0) break;
            count++;
            from = idx + Math.max(1, paddedPhrase.length() - 1);
        }
        return count;
    }
}
