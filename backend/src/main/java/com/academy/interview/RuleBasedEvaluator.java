package com.academy.interview;

import com.academy.question.Question;
import org.springframework.stereotype.Component;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Deterministic, transparent heuristic used when the user chooses a rule-based mock
 * interview or when no AI provider is configured. It is NOT an LLM: it scores concept
 * coverage, answer length, structure and practical signals, and always labels itself
 * as rule-based in the feedback. It never pretends to be an AI evaluation.
 */
@Component
public class RuleBasedEvaluator {

    public record Evaluation(double technicalAccuracy, double depth, double practicalExperience, double problemSolving,
                             double communication, double overallScore, String feedback,
                             List<String> missingConcepts, String modelAnswer) {
    }

    private static final Pattern WORD = Pattern.compile("[A-Za-z][A-Za-z0-9+#._-]{2,}");
    private static final Set<String> STOPWORDS = Set.of(
            "the", "and", "for", "with", "that", "this", "from", "are", "was", "were", "have", "has", "had", "not",
            "but", "you", "your", "they", "them", "their", "can", "could", "would", "should", "will", "what", "when",
            "where", "which", "how", "why", "into", "than", "then", "also", "been", "being", "does", "did", "doing",
            "its", "it's", "about", "more", "most", "some", "any", "all", "each", "other", "such", "only", "just",
            "very", "use", "used", "using", "one", "two", "get", "gets", "like", "make", "makes", "need", "needs",
            "there", "here", "these", "those", "over", "under", "between", "through", "after", "before", "while",
            "because", "however", "example", "instance", "answer", "question", "java", "spring", "code", "work",
            "works", "working", "case", "cases", "way", "ways", "thing", "things", "much", "many", "well", "even",
            "still", "actually", "basically", "really", "important", "different", "same", "first", "second", "new",
            "ensure", "ensures", "allow", "allows", "avoid", "avoids", "handle", "handles", "mean", "means", "based",
            "understand", "topic", "concept", "production", "system", "systems", "application", "applications");

    private static final Set<String> CONNECTORS = Set.of("because", "therefore", "so", "which", "means", "depends",
            "tradeoff", "tradeoffs", "however", "whereas", "although", "if", "unless", "while", "instead", "otherwise",
            "first", "second", "finally");
    private static final Set<String> PRACTICAL = Set.of("production", "project", "incident", "deployed", "deploy",
            "latency", "monitoring", "metrics", "metric", "logs", "log", "alert", "alerts", "team", "service", "services",
            "database", "cache", "thread", "threads", "memory", "heap", "debug", "debugged", "fixed", "measured",
            "observed", "customer", "customers", "traffic", "load", "failure", "failed", "configured", "configuration");

    public Evaluation evaluate(Question question, String quick, String detailed, String answerText) {
        String referenceModelAnswer = "Quick answer:\n" + safe(quick) + "\n\nDetailed explanation:\n" + safe(detailed);
        String answer = answerText == null ? "" : answerText.trim();
        List<String> referenceKeywords = keywords(question.getTitle() + " " + safe(quick) + " " + safe(detailed));

        if (answer.isEmpty()) {
            return new Evaluation(0, 0, 0, 0, 0, 0,
                    "Rule-based evaluation: no answer was provided. Record a spoken-style answer so the heuristic can "
                            + "compare it with the reference concepts.",
                    referenceKeywords.stream().limit(6).toList(), referenceModelAnswer);
        }

        List<String> words = words(answer);
        Set<String> candidateTokens = new HashSet<>(words);
        int wordCount = words.size();
        List<String> matched = new ArrayList<>();
        List<String> missing = new ArrayList<>();
        for (String keyword : referenceKeywords) {
            if (candidateTokens.contains(keyword) || answer.toLowerCase(Locale.ROOT).contains(keyword)) matched.add(keyword);
            else if (missing.size() < 6) missing.add(keyword);
        }
        int considered = Math.min(12, Math.max(1, referenceKeywords.size()));
        double keywordRatio = Math.min(1.0, matched.size() / (double) considered);
        if (wordCount < 5) keywordRatio = 0;

        long connectorCount = words.stream().filter(CONNECTORS::contains).count();
        long practicalCount = words.stream().filter(PRACTICAL::contains).count();
        long sentenceCount = Arrays.stream(answer.split("[.!?\\n]+")).filter(s -> s.trim().split("\\s+").length > 2).count();
        boolean structured = answer.contains("\n") || answer.contains("- ") || answer.contains("1.") || answer.contains("•");
        double structure = clamp(35 + connectorCount * 9 + (sentenceCount >= 2 ? 15 : 0) + (structured ? 10 : 0), 0, 100);
        double practicalSignal = clamp(practicalCount / 4.0 * 100, 0, 100);
        double length60 = clamp(wordCount / 60.0 * 100, 0, 100);
        double length90 = clamp(wordCount / 90.0 * 100, 0, 100);
        double length110 = clamp(wordCount / 110.0 * 100, 0, 100);

        double technical = 100 * (0.55 * keywordRatio + 0.25 * length60 / 100.0 + 0.20 * structure / 100.0);
        double depth = 100 * (0.45 * keywordRatio + 0.25 * length110 / 100.0 + 0.15 * structure / 100.0
                + 0.15 * practicalSignal / 100.0);
        double practical = 100 * (0.35 * keywordRatio + 0.25 * length90 / 100.0
                + 0.25 * practicalSignal / 100.0 + 0.15 * structure / 100.0);
        double problemSolving = 100 * (0.35 * keywordRatio + 0.35 * structure / 100.0
                + 0.30 * clamp(connectorCount / 4.0, 0, 1));
        double communication = 100 * (0.45 * structure / 100.0 + 0.35 * length60 / 100.0
                + 0.20 * (sentenceCount >= 2 && sentenceCount <= 14 ? 1.0 : 0.6));
        double overall = 0.35 * technical + 0.20 * depth + 0.15 * practical + 0.15 * problemSolving + 0.15 * communication;

        String strength;
        if (matched.isEmpty()) strength = "The answer stays high-level and does not mention the key mechanisms expected for this question.";
        else strength = "You touched on " + String.join(", ", matched.stream().limit(6).toList()) + ".";
        String gap = missing.isEmpty()
                ? "No major reference keywords were missed, so deepen the answer with concrete trade-offs and a production example."
                : "Concepts to add: " + String.join(", ", missing) + ".";
        String feedback = "Rule-based evaluation (heuristic, not AI). "
                + (wordCount >= 60 ? "Good answer length (" + wordCount + " words). " : "The answer is short (" + wordCount + " words); aim for 60-120 words with a mechanism, a trade-off and an example. ")
                + strength + " " + gap + " Next step: restate the answer aloud in 45-60 seconds, then compare with the model answer.";

        return new Evaluation(round(technical), round(depth), round(practical), round(problemSolving),
                round(communication), round(overall), feedback, missing, referenceModelAnswer);
    }

    private List<String> keywords(String text) {
        Map<String, Integer> counts = new LinkedHashMap<>();
        List<String> ordered = words(text);
        for (String word : ordered) {
            if (STOPWORDS.contains(word) || word.length() < 3) continue;
            counts.merge(word, 1, Integer::sum);
        }
        // Prefer specific terms (longer, repeated) and keep stable ordering for ties.
        List<String> unique = new ArrayList<>(counts.keySet());
        unique.sort((a, b) -> {
            int cmp = Integer.compare(counts.get(b), counts.get(a));
            if (cmp != 0) return cmp;
            return Integer.compare(b.length(), a.length());
        });
        return unique.stream().limit(40).toList();
    }

    private List<String> words(String text) {
        List<String> result = new ArrayList<>();
        Matcher matcher = WORD.matcher(text.toLowerCase(Locale.ROOT));
        while (matcher.find()) {
            String token = matcher.group();
            if (token.endsWith("'s")) token = token.substring(0, token.length() - 2);
            result.add(token);
        }
        return result;
    }

    private String safe(String value) {
        return value == null ? "" : value;
    }

    private double clamp(double value, double min, double max) {
        return Math.max(min, Math.min(max, value));
    }

    private double round(double value) {
        return Math.round(value * 10.0) / 10.0;
    }
}
