package com.academy.resource;

import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.Node;
import org.jsoup.nodes.TextNode;
import org.jsoup.select.Elements;

import java.util.Set;

/**
 * Shared Jsoup text extraction used by the Q&amp;A extractor and the readable
 * resource-content extractor. Preserves paragraph/heading boundaries, list
 * markers and preformatted code blocks (including Medium-style code blocks
 * where lines are separated by &lt;br&gt; elements).
 */
final class HtmlTextExtractor {

    private static final Set<String> SKIP_TAGS = Set.of(
            "script", "style", "noscript", "svg", "template", "iframe", "canvas", "form", "nav", "footer", "aside", "button");
    private static final Set<String> BLOCK_TAGS = Set.of(
            "p", "div", "section", "article", "main", "header", "footer", "li", "ul", "ol", "tr", "table",
            "blockquote", "pre", "dl", "dt", "dd", "h1", "h2", "h3", "h4", "h5", "h6", "figure", "figcaption");

    private HtmlTextExtractor() {
    }

    static Element prepareContentRoot(Document doc) {
        doc.select("script,style,noscript,svg,template,iframe,canvas,footer,nav,aside,form").remove();
        doc.select("body > header").remove();
        return chooseMainRoot(doc);
    }

    static Element chooseMainRoot(Document doc) {
        Element body = doc.body();
        if (body == null) return doc;
        int bodyLength = body.text().length();
        Element best = body;
        int bestLength = 0;
        Elements candidates = doc.select("main, article, [role=main], .post-content, .entry-content, .article-content, "
                + ".article-body, .markdown-body, .docs-content, .documentation, #content, .content, .faq");
        for (Element candidate : candidates) {
            int length = candidate.text().length();
            if (length > bestLength) {
                bestLength = length;
                best = candidate;
            }
        }
        if (best != body && bodyLength > 0 && bestLength < bodyLength * 0.30) return body;
        return best;
    }

    static String toText(Element root) {
        if (root == null) return "";
        StringBuilder sb = new StringBuilder();
        walk(root, sb);
        return normalizePlainText(sb.toString());
    }

    private static void walk(Node node, StringBuilder sb) {
        if (node instanceof TextNode tn) {
            String text = tn.getWholeText();
            if (text == null || text.isBlank()) return;
            String collapsed = text.replace('\u00a0', ' ').replaceAll("[ \\t\\x0B\\f\\r\\n]+", " ");
            if (collapsed.isBlank()) return;
            char last = sb.length() == 0 ? '\n' : sb.charAt(sb.length() - 1);
            if (last != '\n' && last != ' ' && !collapsed.startsWith(" ")) sb.append(' ');
            sb.append(collapsed);
            return;
        }
        if (!(node instanceof Element el)) return;
        String tag = el.normalName();
        if (SKIP_TAGS.contains(tag)) return;
        if (tag.equals("br")) {
            sb.append('\n');
            return;
        }
        if (tag.equals("pre")) {
            ensureNewline(sb);
            String code = preformattedText(el).replace("\r\n", "\n").replace('\r', '\n');
            String[] codeLines = code.split("\n", -1);
            sb.append("```\n");
            for (String line : codeLines) sb.append(line.replaceAll("[ \\t]+$", "")).append('\n');
            sb.append("```\n");
            return;
        }
        boolean block = BLOCK_TAGS.contains(tag);
        if (block) ensureNewline(sb);
        if (tag.equals("li")) sb.append("- ");
        for (Node child : el.childNodes()) walk(child, sb);
        if (block) ensureNewline(sb);
    }

    static String preformattedText(Element pre) {
        if (pre == null) return "";
        StringBuilder sb = new StringBuilder();
        collectPreformatted(pre, sb);
        return sb.toString();
    }

    private static void collectPreformatted(Node node, StringBuilder sb) {
        if (node instanceof TextNode tn) {
            sb.append(tn.getWholeText());
            return;
        }
        if (!(node instanceof Element el)) return;
        String tag = el.normalName();
        if (tag.equals("br")) {
            sb.append('\n');
            return;
        }
        boolean block = tag.equals("div") || tag.equals("p") || tag.equals("li")
                || tag.matches("h[1-6]");
        if (block && sb.length() > 0 && sb.charAt(sb.length() - 1) != '\n') sb.append('\n');
        for (Node child : el.childNodes()) collectPreformatted(child, sb);
        if (block && sb.length() > 0 && sb.charAt(sb.length() - 1) != '\n') sb.append('\n');
    }

    private static void ensureNewline(StringBuilder sb) {
        if (sb.length() > 0 && sb.charAt(sb.length() - 1) != '\n') sb.append('\n');
    }

    private static String normalizePlainText(String raw) {
        if (raw == null) return "";
        String input = raw.replace("\r\n", "\n").replace('\r', '\n').replace('\u00a0', ' ');
        String[] lines = input.split("\n", -1);
        java.util.List<String> out = new java.util.ArrayList<>();
        boolean inCode = false;
        for (String line : lines) {
            String trimmed = line.strip();
            if (trimmed.startsWith("```")) {
                inCode = !inCode;
                out.add(trimmed);
                continue;
            }
            if (inCode) {
                out.add(line.replaceAll("[ \\t]+$", ""));
            } else {
                String normalized = trimmed.replaceAll("[ \\t\\x0B\\f]+", " ");
                if (normalized.isEmpty()) {
                    if (!out.isEmpty() && !out.get(out.size() - 1).isEmpty()) out.add("");
                } else {
                    out.add(normalized);
                }
            }
        }
        while (!out.isEmpty() && out.get(out.size() - 1).isEmpty()) out.remove(out.size() - 1);
        while (!out.isEmpty() && out.get(0).isEmpty()) out.remove(0);
        return String.join("\n", out).strip();
    }
}
