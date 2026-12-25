package com.academy.question;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Deterministic text normalization and tokenization shared by cleanup and create/import checks. */
public final class QuestionTextNormalizer {

    private static final Set<String> STOP_WORDS = Set.of(
            "a", "an", "and", "are", "as", "at", "be", "by", "can", "do", "does", "for", "from",
            "how", "in", "is", "it", "its", "of", "on", "or", "should", "so", "that", "the",
            "their", "them", "then", "there", "these", "they", "this", "to", "use", "using",
            "was", "we", "what", "when", "where", "which", "who", "why", "will", "with", "would",
            "you", "your", "vs", "versus", "explain", "describe", "difference", "between", "java"
    );

    private QuestionTextNormalizer() {
    }

    public static String normalize(String value) {
        if (value == null) return "";
        String text = Normalizer.normalize(value, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT);
        text = text.replaceAll("(?s)<[^>]+>", " ");
        text = text.replaceAll("&[a-z0-9#]+;", " ");
        text = text.replaceAll("```[a-z0-9+#-]*", " ");
        text = text.replaceAll("[^a-z0-9+#]+", " ");
        return text.replaceAll("\\s+", " ").trim();
    }

    /** Canonical title key: strips leading question numbers / Q labels and punctuation. */
    public static String normalizeTitle(String value) {
        if (value == null) return "";
        String text = value.toLowerCase(Locale.ROOT).trim();
        text = text.replaceAll("^(?:q|question|faq)\\s*\\d*\\s*[:.)-]\\s*", "");
        text = text.replaceAll("^\\d+\\s*[.)-]\\s*", "");
        text = text.replaceAll("&[a-z0-9#]+;", " ");
        text = text.replaceAll("[^a-z0-9+#]+", " ");
        text = text.replaceAll("\\s+", " ").trim();
        return text.length() > 500 ? text.substring(0, 500).trim() : text;
    }

    public static List<String> tokens(String value) {
        String normalized = normalize(value);
        if (normalized.isEmpty()) return List.of();
        List<String> result = new ArrayList<>();
        for (String raw : normalized.split(" ")) {
            if (raw.isBlank() || raw.length() < 2) continue;
            if (STOP_WORDS.contains(raw)) continue;
            String token = stem(raw);
            if (token.isBlank() || STOP_WORDS.contains(token)) continue;
            if (!result.contains(token)) result.add(token);
        }
        return result;
    }

    /** Keeps title tokens (including short technical tokens) but drops generic question words. */
    public static Set<String> titleTokens(String title) {
        String normalized = normalizeTitle(title);
        if (normalized.isEmpty()) return Set.of();
        Set<String> tokens = new LinkedHashSet<>();
        for (String raw : normalized.split(" ")) {
            if (raw.isBlank() || raw.length() < 2) continue;
            if (STOP_WORDS.contains(raw)) continue;
            tokens.add(stem(raw));
        }
        return tokens;
    }

    public static String stem(String raw) {
        if (raw == null) return "";
        String t = raw;
        if (t.length() > 4 && t.endsWith("ies")) return t.substring(0, t.length() - 3) + "y";
        if (t.length() > 5 && t.endsWith("ing")) {
            t = t.substring(0, t.length() - 3);
        } else if (t.length() > 4 && t.endsWith("ed")) {
            t = t.substring(0, t.length() - 2);
        } else if (t.length() > 3 && t.endsWith("es") && !t.endsWith("ses")) {
            t = t.substring(0, t.length() - 2);
        } else if (t.length() > 3 && t.endsWith("s") && !t.endsWith("ss")) {
            t = t.substring(0, t.length() - 1);
        }
        if (t.length() > 4 && t.endsWith("e")) t = t.substring(0, t.length() - 1);
        return t;
    }

    public static double jaccard(Set<String> a, Set<String> b) {
        if (a == null || b == null || (a.isEmpty() && b.isEmpty())) return 0.0;
        if (a.isEmpty() || b.isEmpty()) return 0.0;
        int intersection = 0;
        for (String value : a) {
            if (b.contains(value)) intersection++;
        }
        int union = a.size() + b.size() - intersection;
        return union == 0 ? 0.0 : (double) intersection / union;
    }

    public static int intersectionSize(Set<String> a, Set<String> b) {
        if (a == null || b == null || a.isEmpty() || b.isEmpty()) return 0;
        int count = 0;
        for (String value : a) {
            if (b.contains(value)) count++;
        }
        return count;
    }
}
