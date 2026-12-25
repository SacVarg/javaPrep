package com.academy.question;

import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;

/**
 * Deterministic duplicate and near-duplicate detection over titles and answer content.
 * Exact matches use normalized title and normalized full-content keys. Near duplicates
 * require both title and content similarity (token Jaccard and TF-IDF cosine) so two
 * distinct questions that merely share a keyword are not treated as duplicates.
 */
@Component
public class QuestionSimilarityAnalyzer {

    public record QuestionText(
            Long id,
            String title,
            String quick,
            String detailed,
            String realWorld,
            String practicalExample,
            String codeExample,
            List<String> tags
    ) {
        public QuestionText(Long id, String title, String quick, String detailed, String realWorld,
                            String practicalExample, String codeExample, List<String> tags) {
            this.id = id;
            this.title = title == null ? "" : title;
            this.quick = quick == null ? "" : quick;
            this.detailed = detailed == null ? "" : detailed;
            this.realWorld = realWorld == null ? "" : realWorld;
            this.practicalExample = practicalExample == null ? "" : practicalExample;
            this.codeExample = codeExample == null ? "" : codeExample;
            this.tags = tags == null ? List.of() : tags;
        }
    }

    public record PairResult(
            Long firstId,
            Long secondId,
            boolean exact,
            boolean similar,
            double score,
            double titleJaccard,
            double contentJaccard,
            double tfidfCosine,
            int sharedTokens,
            List<String> reasons
    ) {
    }

    public record Features(
            QuestionText text,
            String exactTitleKey,
            String exactContentKey,
            String exactAnswerKey,
            Set<String> titleTokenSet,
            Set<String> contentTokenSet,
            Map<String, Integer> termFrequency,
            int tokenCount
    ) {
    }

    public record PairBatch(
            List<PairResult> results,
            int compared,
            int nextI,
            int nextJ,
            boolean done
    ) {
    }

    public record PreparedCorpus(List<Features> features, Map<String, Double> idf) {
    }

    private static final double TITLE_ONLY_THRESHOLD = 0.82;
    private static final double TITLE_WITH_CONTENT_THRESHOLD = 0.55;
    private static final double CONTENT_WITH_TITLE_THRESHOLD = 0.45;
    private static final double CONTENT_ONLY_THRESHOLD = 0.86;
    private static final double TFIDF_WITH_TITLE_THRESHOLD = 0.58;
    private static final int MIN_SHARED_TOKENS = 3;

    public Features features(QuestionText text) {
        String titleKey = QuestionTextNormalizer.normalizeTitle(text.title());
        String fullContent = QuestionTextNormalizer.normalize(
                String.join(" ", safe(text.title()), safe(text.quick()), safe(text.detailed()), safe(text.realWorld())));
        String answerBlob = QuestionTextNormalizer.normalize(
                String.join(" ", safe(text.quick()), safe(text.detailed()), safe(text.realWorld())));
        String contentKey = fullContent.isBlank() ? "" : sha256(fullContent);
        String answerKey = answerBlob.length() >= 60 ? sha256(answerBlob) : "";

        Set<String> titleTokens = new LinkedHashSet<>(QuestionTextNormalizer.titleTokens(text.title()));
        List<String> bodyTokens = new ArrayList<>();
        for (String field : List.of(safe(text.quick()), safe(text.detailed()), safe(text.realWorld()),
                safe(text.practicalExample()), safe(text.codeExample()))) {
            bodyTokens.addAll(QuestionTextNormalizer.tokens(field));
        }
        if (text.tags() != null) {
            for (String tag : text.tags()) {
                bodyTokens.addAll(QuestionTextNormalizer.tokens(tag));
            }
        }
        Set<String> contentTokens = new LinkedHashSet<>(titleTokens);
        contentTokens.addAll(bodyTokens);

        Map<String, Integer> tf = new HashMap<>();
        for (String token : titleTokens) tf.merge(token, 2, Integer::sum);
        for (String token : bodyTokens) tf.merge(token, 1, Integer::sum);
        int total = tf.values().stream().mapToInt(Integer::intValue).sum();
        return new Features(text, titleKey, contentKey, answerKey, titleTokens, contentTokens, tf, total);
    }

    /** Compares all pairs in the supplied corpus using a corpus-level inverse document frequency. */
    public List<PairResult> compareAll(List<QuestionText> questions) {
        if (questions == null || questions.size() < 2) return List.of();
        List<Features> features = questions.stream().map(this::features).toList();
        Map<String, Double> idf = idf(features);
        List<PairResult> results = new ArrayList<>();
        for (int i = 0; i < features.size(); i++) {
            for (int j = i + 1; j < features.size(); j++) {
                results.add(compare(features.get(i), features.get(j), idf));
            }
        }
        return results;
    }

    /**
     * Prepares the deterministic corpus features and inverse document frequencies once so a
     * resumable cleanup job can compare the same pair sequence in checkpoints. The comparison
     * rules are identical to {@link #compareAll(List)}; this only exposes paged execution.
     */
    public PreparedCorpus prepareCorpus(List<QuestionText> questions) {
        if (questions == null || questions.isEmpty()) {
            return new PreparedCorpus(List.of(), Map.of());
        }
        List<Features> features = questions.stream().map(this::features).toList();
        return new PreparedCorpus(features, idf(features));
    }

    /** Compares the next slice of the exact same i/j pair sequence used by compareAll. */
    public PairBatch compareNext(PreparedCorpus corpus, int startI, int startJ, int maxPairs) {
        List<Features> features = corpus.features();
        int n = features.size();
        if (n < 2 || maxPairs <= 0) {
            return new PairBatch(List.of(), 0, Math.max(0, n - 1), n, true);
        }
        int i = Math.max(0, startI);
        int j = Math.max(0, startJ);
        if (j <= i) j = i + 1;
        List<PairResult> results = new ArrayList<>();
        int compared = 0;
        while (i < n - 1 && compared < maxPairs) {
            while (j < n && compared < maxPairs) {
                results.add(compare(features.get(i), features.get(j), corpus.idf()));
                compared++;
                j++;
            }
            if (j >= n) {
                i++;
                j = i + 1;
            }
        }
        boolean done = i >= n - 1;
        int nextI = done ? n - 1 : i;
        int nextJ = done ? n : j;
        return new PairBatch(results, compared, nextI, nextJ, done);
    }

    /** Compares one candidate against existing questions. */
    public List<PairResult> compareCandidate(QuestionText candidate, List<QuestionText> existing) {
        List<QuestionText> corpus = new ArrayList<>();
        corpus.add(candidate);
        if (existing != null) corpus.addAll(existing);
        List<Features> features = corpus.stream().map(this::features).toList();
        Map<String, Double> idf = idf(features);
        List<PairResult> results = new ArrayList<>();
        Features first = features.get(0);
        for (int i = 1; i < features.size(); i++) {
            results.add(compare(first, features.get(i), idf));
        }
        return results;
    }

    public PairResult compare(Features a, Features b) {
        return compare(a, b, idf(List.of(a, b)));
    }

    private PairResult compare(Features a, Features b, Map<String, Double> idf) {
        double titleJaccard = QuestionTextNormalizer.jaccard(a.titleTokenSet(), b.titleTokenSet());
        double contentJaccard = QuestionTextNormalizer.jaccard(a.contentTokenSet(), b.contentTokenSet());
        double cosine = tfidfCosine(a, b, idf);
        int sharedTitle = QuestionTextNormalizer.intersectionSize(a.titleTokenSet(), b.titleTokenSet());
        int sharedContent = QuestionTextNormalizer.intersectionSize(a.contentTokenSet(), b.contentTokenSet());

        boolean titleExact = !a.exactTitleKey().isBlank() && a.exactTitleKey().equals(b.exactTitleKey());
        boolean contentExact = (!a.exactContentKey().isBlank() && a.exactContentKey().equals(b.exactContentKey()))
                || (!a.exactAnswerKey().isBlank() && a.exactAnswerKey().equals(b.exactAnswerKey()));
        boolean exact = titleExact || contentExact;
        List<String> reasons = new ArrayList<>();
        if (titleExact) reasons.add("Exact normalized title match");
        if (contentExact) reasons.add("Exact normalized question and answer content match");

        boolean similar = false;
        if (!exact) {
            if (titleJaccard >= TITLE_ONLY_THRESHOLD && (sharedTitle >= MIN_SHARED_TOKENS || contentJaccard >= 0.25)) {
                similar = true;
                reasons.add("Very similar question titles");
            } else if (titleJaccard >= TITLE_WITH_CONTENT_THRESHOLD && contentJaccard >= CONTENT_WITH_TITLE_THRESHOLD
                    && sharedContent >= MIN_SHARED_TOKENS) {
                similar = true;
                reasons.add("Similar title and answer content");
            } else if (contentJaccard >= CONTENT_ONLY_THRESHOLD && titleJaccard >= 0.3 && sharedTitle >= 1) {
                similar = true;
                reasons.add("Near-identical answer content for the same topic");
            } else if (cosine >= TFIDF_WITH_TITLE_THRESHOLD && titleJaccard >= 0.5 && sharedTitle >= 2
                    && sharedContent >= MIN_SHARED_TOKENS + 2) {
                similar = true;
                reasons.add("High TF-IDF cosine similarity across title and answers");
            }
        }
        double score = exact ? 1.0 : Math.max(Math.max(titleJaccard, contentJaccard), cosine);
        return new PairResult(a.text().id(), b.text().id(), exact, similar || exact, round(score),
                round(titleJaccard), round(contentJaccard), round(cosine), sharedContent, reasons);
    }

    private double tfidfCosine(Features a, Features b, Map<String, Double> idf) {
        if (a.tokenCount() == 0 || b.tokenCount() == 0) return 0.0;
        Set<String> vocabulary = new HashSet<>(a.termFrequency().keySet());
        vocabulary.addAll(b.termFrequency().keySet());
        double dot = 0.0;
        double normA = 0.0;
        double normB = 0.0;
        for (String token : vocabulary) {
            double weight = idf.getOrDefault(token, 1.0);
            double va = a.termFrequency().getOrDefault(token, 0) * weight;
            double vb = b.termFrequency().getOrDefault(token, 0) * weight;
            dot += va * vb;
            normA += va * va;
            normB += vb * vb;
        }
        if (normA == 0.0 || normB == 0.0) return 0.0;
        return dot / (Math.sqrt(normA) * Math.sqrt(normB));
    }

    private Map<String, Double> idf(List<Features> features) {
        Map<String, Integer> documentFrequency = new HashMap<>();
        for (Features f : features) {
            for (String token : f.termFrequency().keySet()) {
                documentFrequency.merge(token, 1, Integer::sum);
            }
        }
        int documents = Math.max(1, features.size());
        Map<String, Double> idf = new HashMap<>();
        for (Map.Entry<String, Integer> entry : documentFrequency.entrySet()) {
            idf.put(entry.getKey(), Math.log((documents + 1.0) / (entry.getValue() + 1.0)) + 1.0);
        }
        return idf;
    }

    private static String safe(String value) {
        return value == null ? "" : value;
    }

    private static double round(double value) {
        return Math.round(value * 1000.0) / 1000.0;
    }

    private static String sha256(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(value.getBytes(StandardCharsets.UTF_8));
            StringBuilder builder = new StringBuilder();
            for (byte b : hash) builder.append(String.format("%02x", b));
            return builder.toString();
        } catch (Exception ex) {
            return Integer.toHexString(value.hashCode());
        }
    }
}
