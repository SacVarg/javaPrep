package com.academy.question;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Pure, deterministic answer-section consolidation. It removes duplicate or
 * near-duplicate paragraphs/code blocks while retaining every distinct detail.
 * When all non-empty answer sections are essentially duplicates, the unique
 * content is merged into the interview-ready answer and the duplicate sections
 * are cleared (their original content is preserved by the caller for rollback).
 */
public final class AnswerConsolidator {

    public static final String QUICK = "Interview-ready answer";
    public static final String DETAILED = "Detailed technical explanation";
    public static final String REAL_WORLD = "Real-world answer";

    private static final String[] LABELS = {QUICK, DETAILED, REAL_WORLD};

    private AnswerConsolidator() {
    }

    public record Result(
            String quick, String detailed, String realWorld,
            int removedBlocks, List<String> reasons, boolean changed
    ) {
    }

    private record Block(String text, String normalized, Set<String> tokens, boolean code) {
    }

    private record PlacedBlock(int section, Block block) {
    }

    public static Result consolidate(String quick, String detailed, String realWorld) {
        String[] originals = {safe(quick), safe(detailed), safe(realWorld)};
        List<List<Block>> sectionBlocks = new ArrayList<>();
        int nonEmptySections = 0;
        for (String section : originals) {
            List<Block> blocks = splitBlocks(section);
            sectionBlocks.add(blocks);
            if (!blocks.isEmpty()) nonEmptySections++;
        }

        boolean duplicateFamily = isDuplicateFamily(sectionBlocks, nonEmptySections);
        List<String> reasons = new ArrayList<>();
        int removedBlocks = 0;
        String[] consolidated = new String[3];

        if (duplicateFamily) {
            List<Block> kept = new ArrayList<>();
            for (int i = 0; i < 3; i++) {
                for (Block block : sectionBlocks.get(i)) {
                    int duplicateIndex = duplicateIndexOf(block, kept);
                    if (duplicateIndex >= 0) {
                        // Keep the richer wording when one version contains the other
                        // plus extra technical detail instead of dropping that detail.
                        if (isRicher(block, kept.get(duplicateIndex))) {
                            kept.set(duplicateIndex, block);
                        }
                        removedBlocks++;
                    } else {
                        kept.add(block);
                    }
                }
            }
            consolidated[0] = kept.stream().map(Block::text).reduce((a, b) -> a + "\n\n" + b).orElse("").trim();
            consolidated[1] = "";
            consolidated[2] = "";
            if (!consolidated[0].equals(originals[0])) {
                reasons.add("Consolidated duplicate answer sections into the interview-ready answer; all distinct paragraphs and code blocks were kept.");
            }
        } else {
            List<PlacedBlock> placed = new ArrayList<>();
            for (int i = 0; i < 3; i++) {
                for (Block block : sectionBlocks.get(i)) {
                    int duplicateIndex = -1;
                    for (int j = 0; j < placed.size(); j++) {
                        if (blocksDuplicate(block, placed.get(j).block())) {
                            duplicateIndex = j;
                            break;
                        }
                    }
                    if (duplicateIndex >= 0) {
                        PlacedBlock existing = placed.get(duplicateIndex);
                        if (isRicher(block, existing.block())) {
                            placed.set(duplicateIndex, new PlacedBlock(existing.section(), block));
                        }
                        removedBlocks++;
                    } else {
                        placed.add(new PlacedBlock(i, block));
                    }
                }
            }
            for (int i = 0; i < 3; i++) {
                StringBuilder sectionText = new StringBuilder();
                for (PlacedBlock item : placed) {
                    if (item.section() != i) continue;
                    if (sectionText.length() > 0) sectionText.append("\n\n");
                    sectionText.append(item.block().text());
                }
                consolidated[i] = sectionText.toString().trim();
                if (!consolidated[i].equals(originals[i]) && !sectionBlocks.get(i).isEmpty()) {
                    reasons.add("Removed duplicate content from " + LABELS[i].toLowerCase(Locale.ROOT) + ".");
                }
            }
        }

        boolean changed = !consolidated[0].equals(originals[0])
                || !consolidated[1].equals(originals[1])
                || !consolidated[2].equals(originals[2]);
        if (changed && removedBlocks > 0) {
            reasons.add("Removed " + removedBlocks + " duplicate block" + (removedBlocks == 1 ? "" : "s") + ".");
        }
        return new Result(consolidated[0], consolidated[1], consolidated[2], removedBlocks,
                reasons.stream().distinct().toList(), changed);
    }

    private static boolean isDuplicateFamily(List<List<Block>> sections, int nonEmptySections) {
        if (nonEmptySections < 2) return false;
        String base = null;
        for (String text : joinAllSections(sections)) {
            if (base == null || text.length() > base.length()) base = text;
        }
        if (base == null || base.isBlank()) return false;
        int matching = 0;
        for (String text : joinAllSections(sections)) {
            if (text.isBlank()) continue;
            if (isSimilarSection(text, base)) matching++;
        }
        return matching >= nonEmptySections;
    }

    private static List<String> joinAllSections(List<List<Block>> sections) {
        List<String> texts = new ArrayList<>();
        for (List<Block> blocks : sections) {
            texts.add(blocks.stream().map(Block::text).reduce((a, b) -> a + "\n\n" + b).orElse(""));
        }
        return texts;
    }

    private static boolean isSimilarSection(String first, String second) {
        String a = normalizeProse(first);
        String b = normalizeProse(second);
        if (a.isEmpty() || b.isEmpty()) return false;
        if (a.equals(b)) return true;
        if (a.contains(b) || b.contains(a)) {
            int shorter = Math.min(a.length(), b.length());
            int longer = Math.max(a.length(), b.length());
            if (shorter >= 40 && (double) shorter / longer >= 0.72) return true;
        }
        Set<String> ta = tokens(a);
        Set<String> tb = tokens(b);
        if (ta.size() < 4 || tb.size() < 4) return false;
        int intersection = 0;
        for (String token : ta) if (tb.contains(token)) intersection++;
        double jaccard = (double) intersection / (ta.size() + tb.size() - intersection);
        double containment = (double) intersection / Math.min(ta.size(), tb.size());
        return jaccard >= 0.82 || containment >= 0.92;
    }

    private static int duplicateIndexOf(Block block, List<Block> kept) {
        for (int i = 0; i < kept.size(); i++) {
            if (blocksDuplicate(block, kept.get(i))) return i;
        }
        return -1;
    }

    /**
     * Overlapping paraphrases are treated as one block, but the longer text always
     * wins so a paragraph that repeats a shorter answer and adds extra detail is
     * never discarded in favour of the shorter version.
     */
    private static boolean isRicher(Block candidate, Block existing) {
        return candidate.normalized().length() > existing.normalized().length();
    }

    private static boolean blocksDuplicate(Block a, Block b) {
        if (a.normalized().isEmpty() || b.normalized().isEmpty()) return false;
        if (a.normalized().equals(b.normalized())) return true;
        if (a.code() || b.code()) return false;
        if ((a.normalized().contains(b.normalized()) || b.normalized().contains(a.normalized()))
                && Math.min(a.normalized().length(), b.normalized().length()) >= 40) {
            return true;
        }
        if (Math.min(a.tokens().size(), b.tokens().size()) < 6) return false;
        int intersection = 0;
        for (String token : a.tokens()) if (b.tokens().contains(token)) intersection++;
        double jaccard = (double) intersection / (a.tokens().size() + b.tokens().size() - intersection);
        double containment = (double) intersection / Math.min(a.tokens().size(), b.tokens().size());
        return jaccard >= 0.86 || containment >= 0.92;
    }

    private static List<Block> splitBlocks(String text) {
        List<Block> blocks = new ArrayList<>();
        String normalizedLineEndings = safe(text).replace("\r\n", "\n").replace('\r', '\n');
        String[] lines = normalizedLineEndings.split("\n", -1);
        StringBuilder current = new StringBuilder();
        boolean inCode = false;
        for (String line : lines) {
            String trimmed = line.trim();
            if (trimmed.startsWith("```")) {
                if (!inCode) {
                    addBlock(blocks, current.toString(), false);
                    current.setLength(0);
                    current.append(line);
                    inCode = true;
                } else {
                    if (current.length() > 0) current.append('\n');
                    current.append(line);
                    addBlock(blocks, current.toString(), true);
                    current.setLength(0);
                    inCode = false;
                }
            } else if (inCode) {
                if (current.length() > 0) current.append('\n');
                current.append(line);
            } else if (trimmed.isEmpty()) {
                addBlock(blocks, current.toString(), false);
                current.setLength(0);
            } else {
                if (current.length() > 0) current.append('\n');
                current.append(line);
            }
        }
        addBlock(blocks, current.toString(), inCode);
        return blocks;
    }

    private static void addBlock(List<Block> blocks, String raw, boolean code) {
        String text = raw == null ? "" : raw.trim();
        if (text.isEmpty()) return;
        String normalized = code ? normalizeCode(text) : normalizeProse(text);
        blocks.add(new Block(text, normalized, tokens(normalized), code));
    }

    private static String normalizeProse(String value) {
        return safe(value).toLowerCase(Locale.ROOT)
                .replace("**", "")
                .replace("__", "")
                .replace("`", "")
                .replaceAll("[\\s\\u00a0]+", " ")
                .trim();
    }

    private static String normalizeCode(String value) {
        return safe(value).replace("\r\n", "\n").replace('\r', '\n')
                .replaceAll("[ \\t]+", " ").trim();
    }

    private static Set<String> tokens(String normalized) {
        Set<String> result = new HashSet<>();
        if (normalized == null || normalized.isBlank()) return result;
        for (String token : normalized.split("[^a-z0-9_]+")) {
            if (token.length() >= 2) result.add(token);
        }
        if (result.isEmpty()) {
            for (String token : normalized.split("\\s+")) {
                if (!token.isBlank()) result.add(token);
            }
        }
        return result;
    }

    private static String safe(String value) {
        return value == null ? "" : value.trim();
    }
}
