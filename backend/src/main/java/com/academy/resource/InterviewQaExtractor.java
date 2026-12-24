package com.academy.resource;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.Node;
import org.jsoup.nodes.TextNode;
import org.jsoup.select.Elements;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Deterministic interview Q&A extraction from fetched pages. Supports several common
 * layouts without requiring AI: schema.org FAQ JSON-LD, microdata, details/summary
 * accordions, question headings, class-based FAQ/accordion blocks, definition lists,
 * question/answer tables, bold question paragraphs and plain-text Q/A blocks.
 * Extraction is best-effort and always requires admin review before publication.
 */
@Slf4j
@Component
public class InterviewQaExtractor {

    public record ExtractedQa(String question, String answer, String codeExample, String method) {
    }

    private static final int MAX_QUESTIONS = 100;
    private static final int MIN_QUESTION = 8;
    private static final int MAX_QUESTION = 500;
    private static final int MIN_ANSWER = 15;

    private static final Pattern QUESTION_PREFIX = Pattern.compile("(?is)^\\s*(?:q|question|faq)\\s*\\d*\\s*[:.)\\-]\\s*");
    private static final Pattern NUMBER_PREFIX = Pattern.compile("^\\s*\\d+\\s*[.)\\-]\\s+");
    private static final Pattern HEADING_PREFIX = Pattern.compile("^\\s*#{1,6}\\s+");
    private static final Pattern INLINE_QA = Pattern.compile(
            "(?is)^\\s*(?:q|question|faq)\\s*\\d*\\s*[:.)\\-]\\s*(.+?)\\s+(?:a|answer|ans)\\s*[:.)\\-]\\s*(.+)$");
    private static final Pattern LEADING_ANSWER_MARKER = Pattern.compile("(?is)^\\s*(?:a|ans|answer)\\s*[:.)\\-]\\s*");
    private static final Pattern QUESTION_START = Pattern.compile(
            "(?i)^(what|why|how|when|where|which|who|whom|whose|is|are|was|were|can|could|do|does|did|should|would|will|explain|describe|define|compare|differentiate|difference|write|implement|design|discuss|tell me|walk me|give an example)\\b.*");
    private static final Pattern CODE_HINT = Pattern.compile("[;{}()=<>]|\\b(class|interface|public|private|select|from|where|import|return|new)\\b");

    private static final Set<String> SKIP_TAGS = Set.of(
            "script", "style", "noscript", "svg", "template", "iframe", "canvas", "form", "nav", "footer", "aside", "button");
    private static final Set<String> BLOCK_TAGS = Set.of(
            "p", "div", "section", "article", "main", "header", "footer", "li", "ul", "ol", "tr", "table",
            "blockquote", "pre", "dl", "dt", "dd", "h1", "h2", "h3", "h4", "h5", "h6", "figure", "figcaption");

    private final ObjectMapper objectMapper;

    public InterviewQaExtractor(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public List<ExtractedQa> extract(String rawContent, String contentType, URI baseUri) {
        if (rawContent == null || rawContent.isBlank()) return List.of();
        String base = baseUri == null ? "" : baseUri.toString();
        String type = contentType == null ? "" : contentType.toLowerCase(Locale.ROOT);
        if (type.contains("html") || looksLikeHtml(rawContent)) {
            return extractHtml(rawContent, base);
        }
        Map<String, ExtractedQa> found = new LinkedHashMap<>();
        extractPlainTextInto(rawContent, "text", found);
        return limit(found);
    }

    private boolean looksLikeHtml(String raw) {
        String start = raw.stripLeading().toLowerCase(Locale.ROOT);
        return start.startsWith("<!doctype html") || start.startsWith("<html") || start.contains("<body")
                || start.contains("<article") || start.contains("<h1") || start.contains("<h2") || start.contains("<p>")
                || start.contains("<div");
    }

    private List<ExtractedQa> extractHtml(String html, String baseUri) {
        Map<String, ExtractedQa> found = new LinkedHashMap<>();
        Document doc = Jsoup.parse(html, baseUri);
        extractJsonLd(doc, found);
        extractMicrodata(doc, found);

        doc.select("script,style,noscript,svg,template,iframe,canvas,footer,nav,aside,form").remove();
        doc.select("body > header").remove();
        Element root = chooseMainRoot(doc);

        extractDetails(root, found);
        extractTables(root, found);
        extractDefinitionLists(root, found);
        extractHeadings(root, found);
        extractClassBased(root, found);
        extractStrongBlocks(root, found);
        extractPlainTextInto(domToText(root), "text", found);
        return limit(found);
    }

    private Element chooseMainRoot(Document doc) {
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

    // ------------------------------------------------------------------
    // Structured data
    // ------------------------------------------------------------------

    private void extractJsonLd(Document doc, Map<String, ExtractedQa> found) {
        for (Element script : doc.select("script[type=application/ld+json]")) {
            String json = script.data();
            if (json == null || json.isBlank()) continue;
            json = json.trim();
            try {
                walkJsonLd(objectMapper.readTree(json), found);
            } catch (Exception ex) {
                int start = json.indexOf('{');
                int end = json.lastIndexOf('}');
                if (start >= 0 && end > start) {
                    try {
                        walkJsonLd(objectMapper.readTree(json.substring(start, end + 1)), found);
                    } catch (Exception ignored) {
                        log.debug("Ignoring unparseable JSON-LD block: {}", ex.getMessage());
                    }
                }
            }
        }
    }

    private void walkJsonLd(JsonNode node, Map<String, ExtractedQa> found) {
        if (node == null || node.isNull()) return;
        if (node.isArray()) {
            for (JsonNode child : node) walkJsonLd(child, found);
            return;
        }
        if (!node.isObject()) return;
        if (isQuestionType(node.get("@type"))) {
            String question = jsonText(node.get("name"));
            if (question == null) question = jsonText(node.get("text"));
            JsonNode answerNode = node.get("acceptedAnswer");
            if (answerNode == null || answerNode.isNull()) answerNode = node.get("suggestedAnswer");
            if (answerNode == null || answerNode.isNull()) answerNode = node.get("answer");
            String answer = collectAnswerJson(answerNode);
            if (question != null && answer != null) {
                ParsedAnswer parsed = parseJsonAnswer(answer);
                add(found, question, parsed.text, parsed.code, "json-ld");
            }
        }
        Iterator<Map.Entry<String, JsonNode>> fields = node.fields();
        while (fields.hasNext()) {
            Map.Entry<String, JsonNode> field = fields.next();
            if (field.getKey().equalsIgnoreCase("acceptedAnswer") || field.getKey().equalsIgnoreCase("suggestedAnswer")) {
                continue;
            }
            walkJsonLd(field.getValue(), found);
        }
    }

    private boolean isQuestionType(JsonNode typeNode) {
        if (typeNode == null || typeNode.isNull()) return false;
        if (typeNode.isArray()) {
            for (JsonNode child : typeNode) if (isQuestionType(child)) return true;
            return false;
        }
        String value = typeNode.asText("").trim().toLowerCase(Locale.ROOT);
        return value.equals("question") || value.endsWith("/question") || value.endsWith(":question");
    }

    private String jsonText(JsonNode node) {
        if (node == null || node.isNull()) return null;
        String value = node.isTextual() ? node.asText() : node.toString();
        return value == null || value.isBlank() ? null : value;
    }

    private String collectAnswerJson(JsonNode node) {
        if (node == null || node.isNull()) return null;
        if (node.isTextual()) return node.asText();
        if (node.isArray()) {
            List<String> parts = new ArrayList<>();
            for (JsonNode child : node) {
                String text = collectAnswerJson(child);
                if (text != null && !text.isBlank()) parts.add(text);
            }
            return parts.isEmpty() ? null : String.join("\n", parts);
        }
        if (node.isObject()) {
            String text = jsonText(node.get("text"));
            if (text == null) text = jsonText(node.get("answer"));
            if (text == null) text = jsonText(node.get("acceptedAnswer"));
            return text;
        }
        return null;
    }

    private ParsedAnswer parseJsonAnswer(String answer) {
        if (answer.indexOf('<') >= 0 || answer.indexOf('&') >= 0 && answer.matches("(?s).*&(?:#\\d+|lt|gt|amp|quot|nbsp);.*")) {
            Document fragment = Jsoup.parseBodyFragment(answer);
            String code = firstCode(fragment);
            return new ParsedAnswer(domToText(fragment), code);
        }
        return new ParsedAnswer(normalizePlainText(answer), extractFencedCode(answer));
    }

    private void extractMicrodata(Document doc, Map<String, ExtractedQa> found) {
        for (Element el : doc.select("[itemtype]")) {
            String itemType = el.attr("itemtype").toLowerCase(Locale.ROOT);
            if (!isSchemaQuestionType(itemType)) continue;
            Element nameEl = el.selectFirst("[itemprop=name]");
            String question = nameEl == null ? null : nameEl.text();
            if (question == null || question.isBlank()) question = el.attr("data-question");
            Elements answerEls = el.select("[itemprop=acceptedAnswer], [itemprop=suggestedAnswer]");
            if (answerEls.isEmpty()) continue;
            for (Element answerEl : answerEls) {
                Element textEl = answerEl.selectFirst("[itemprop=text]");
                Element target = textEl == null ? answerEl : textEl;
                String answer = domToText(target);
                String code = firstCode(target);
                add(found, question, answer, code, "microdata");
            }
        }
    }

    private boolean isSchemaQuestionType(String itemType) {
        for (String token : itemType.split("\\s+")) {
            String t = token.trim();
            if (t.endsWith("/question") || t.endsWith(":question") || t.equals("question")) return true;
        }
        return false;
    }

    // ------------------------------------------------------------------
    // HTML layouts
    // ------------------------------------------------------------------

    private void extractDetails(Element root, Map<String, ExtractedQa> found) {
        for (Element details : root.select("details")) {
            Element summary = details.selectFirst("summary");
            if (summary == null) continue;
            String question = cleanQuestion(summary.text());
            Element clone = details.clone();
            clone.select("summary").remove();
            String answer = domToText(clone);
            String code = firstCode(clone);
            if (looksLikeQuestion(question) || question.length() >= MIN_QUESTION) {
                add(found, question, answer, code, "details-accordion");
            }
        }
    }

    private void extractHeadings(Element root, Map<String, ExtractedQa> found) {
        for (Element heading : root.select("h1,h2,h3,h4,h5,h6")) {
            if (heading.closest("details") != null) continue;
            String raw = heading.text();
            if (!looksLikeQuestion(raw)) continue;
            String question = cleanQuestion(raw);
            int level = heading.tagName().length() > 1 && Character.isDigit(heading.tagName().charAt(1))
                    ? heading.tagName().charAt(1) - '0' : 6;
            StringBuilder answerSb = new StringBuilder();
            StringBuilder code = new StringBuilder();
            Element sibling = heading.nextElementSibling();
            int count = 0;
            while (sibling != null && count++ < 25) {
                if (isHeadingTag(sibling.tagName())) {
                    int siblingLevel = sibling.tagName().charAt(1) - '0';
                    if (looksLikeQuestion(sibling.text()) || siblingLevel <= level) break;
                }
                if (looksLikeQuestionBlock(sibling)) break;
                appendWithNewline(answerSb, domToText(sibling));
                if (code.isEmpty()) {
                    String c = firstCode(sibling);
                    if (c != null && !c.isBlank()) code.append(c);
                }
                sibling = sibling.nextElementSibling();
            }
            add(found, question, answerSb.toString(), code.toString(), "heading");
        }
    }

    private boolean looksLikeQuestionBlock(Element el) {
        if (el == null) return false;
        String cls = (el.className() + " " + el.id()).toLowerCase(Locale.ROOT);
        return cls.contains("faq-question") || cls.contains("faq_question") || cls.contains("question-title")
                || cls.contains("accordion-button") || cls.contains("accordion-header")
                || (el.tagName().equalsIgnoreCase("dt") && looksLikeQuestion(el.text()));
    }

    private boolean isHeadingTag(String tag) {
        return tag != null && tag.matches("h[1-6]");
    }

    private void extractTables(Element root, Map<String, ExtractedQa> found) {
        for (Element table : root.select("table")) {
            Elements rows = table.select("tr");
            if (rows.size() < 2) continue;
            Elements headerCells = rows.get(0).select("th,td");
            int questionIndex = -1;
            int answerIndex = -1;
            boolean hasHeader = false;
            for (int i = 0; i < headerCells.size(); i++) {
                String text = headerCells.get(i).text().toLowerCase(Locale.ROOT);
                if (text.contains("question") || text.contains("query") || text.contains("problem")) {
                    questionIndex = i;
                    hasHeader = true;
                }
                if (text.contains("answer") || text.contains("solution") || text.contains("response")) {
                    answerIndex = i;
                    hasHeader = true;
                }
            }
            if (!hasHeader) {
                questionIndex = 0;
                answerIndex = 1;
            }
            int start = hasHeader ? 1 : 0;
            for (int r = start; r < rows.size(); r++) {
                Elements cells = rows.get(r).select("td");
                if (cells.size() < 2) continue;
                int qIdx = questionIndex >= 0 && questionIndex < cells.size() ? questionIndex : 0;
                int aIdx = answerIndex >= 0 && answerIndex < cells.size() ? answerIndex : 1;
                if (qIdx == aIdx) continue;
                String question = cleanQuestion(cells.get(qIdx).text());
                String answer;
                if (hasHeader && answerIndex >= 0) {
                    answer = domToText(cells.get(aIdx));
                } else {
                    StringBuilder sb = new StringBuilder();
                    for (int i = 0; i < cells.size(); i++) {
                        if (i == qIdx) continue;
                        appendWithNewline(sb, domToText(cells.get(i)));
                    }
                    answer = sb.toString();
                }
                String code = firstCode(cells.get(aIdx));
                if (hasHeader || looksLikeQuestion(question)) {
                    add(found, question, answer, code, "table");
                }
            }
        }
    }

    private void extractDefinitionLists(Element root, Map<String, ExtractedQa> found) {
        for (Element dl : root.select("dl")) {
            Elements children = dl.children();
            for (int i = 0; i < children.size(); i++) {
                Element term = children.get(i);
                if (!term.tagName().equalsIgnoreCase("dt")) continue;
                String question = cleanQuestion(term.text());
                StringBuilder answer = new StringBuilder();
                StringBuilder code = new StringBuilder();
                int j = i + 1;
                while (j < children.size() && children.get(j).tagName().equalsIgnoreCase("dd")) {
                    Element dd = children.get(j);
                    appendWithNewline(answer, domToText(dd));
                    if (code.isEmpty()) {
                        String c = firstCode(dd);
                        if (c != null) code.append(c);
                    }
                    j++;
                }
                if (looksLikeQuestion(question) || question.contains("?")) {
                    add(found, question, answer.toString(), code.toString(), "definition-list");
                }
            }
        }
    }

    private void extractClassBased(Element root, Map<String, ExtractedQa> found) {
        Elements candidates = root.select("h1,h2,h3,h4,h5,h6,button,strong,b,p,div,li,span,a");
        for (Element el : candidates) {
            String marker = (el.className() + " " + el.id() + " " + attr(el, "data-testid") + " " + attr(el, "aria-label"))
                    .toLowerCase(Locale.ROOT);
            if (!looksLikeQaMarker(marker)) continue;
            String rawQuestion = el.text();
            if (!looksLikeQuestion(rawQuestion) && !rawQuestion.strip().matches("(?is)^(?:q|question)\\s*\\d*.*")) continue;
            String question = cleanQuestion(rawQuestion);
            Element answerEl = findAnswerForQuestion(el, root);
            if (answerEl == null) continue;
            String answer = domToText(answerEl);
            String code = firstCode(answerEl);
            add(found, question, answer, code, "faq-block");
        }
    }

    private boolean looksLikeQaMarker(String marker) {
        String m = marker.toLowerCase(Locale.ROOT);
        return m.contains("question") || m.contains("faq-q") || m.contains("accordion-button")
                || m.contains("accordion-header") || m.contains("accordion-title")
                || m.contains("toggle-title") || m.contains("qa-q");
    }

    private String attr(Element el, String name) {
        String value = el.attr(name);
        return value == null ? "" : value;
    }

    private Element findAnswerForQuestion(Element questionEl, Element root) {
        String controls = questionEl.attr("aria-controls");
        if (!controls.isBlank()) {
            Element target = root.ownerDocument() == null ? null : root.ownerDocument().getElementById(controls);
            if (target != null && !target.text().equals(questionEl.text()) && target.text().strip().length() >= MIN_ANSWER) {
                return target;
            }
        }
        Element sibling = questionEl.nextElementSibling();
        for (int i = 0; i < 3 && sibling != null; i++) {
            if (!looksLikeQuestionBlock(sibling) && sibling.text().strip().length() >= MIN_ANSWER) {
                if (looksLikeAnswerMarker(classAndId(sibling)) || !looksLikeQuestion(sibling.text())) {
                    return sibling;
                }
            }
            sibling = sibling.nextElementSibling();
        }
        Element parent = questionEl.parent();
        if (parent != null) {
            for (Element candidate : parent.select("[class*=answer],[class*=faq-answer],[class*=faq_ans],[class*=accordion-content],"
                    + "[class*=accordion-body],[class*=panel-body],[class*=toggle-content],[class*=qa-answer],[class*=solution]")) {
                if (candidate == questionEl || candidate.text().equals(questionEl.text())) continue;
                if (candidate.text().strip().length() >= MIN_ANSWER) return candidate;
            }
            Element next = parent.nextElementSibling();
            if (next != null && !looksLikeQuestionBlock(next) && next.text().strip().length() >= MIN_ANSWER) return next;
        }
        return null;
    }

    private String classAndId(Element el) {
        return (el.className() + " " + el.id()).toLowerCase(Locale.ROOT);
    }

    private boolean looksLikeAnswerMarker(String marker) {
        return marker.contains("answer") || marker.contains("faq-ans") || marker.contains("accordion-content")
                || marker.contains("accordion-body") || marker.contains("panel-body")
                || marker.contains("toggle-content") || marker.contains("solution");
    }

    private void extractStrongBlocks(Element root, Map<String, ExtractedQa> found) {
        for (Element bold : root.select("strong,b")) {
            if (bold.closest("details") != null) continue;
            String raw = bold.text();
            if (!looksLikeQuestion(raw)) continue;
            String question = cleanQuestion(raw);
            Element parent = bold.parent();
            if (parent != null) {
                String parentText = domToText(parent);
                String strippedParent = parentText.strip();
                if (strippedParent.startsWith(raw.strip()) && strippedParent.length() > raw.strip().length() + MIN_ANSWER) {
                    String remainder = strippedParent.substring(raw.strip().length()).strip();
                    if (remainder.startsWith("?") || remainder.startsWith(".")) remainder = remainder.substring(1).strip();
                    remainder = LEADING_ANSWER_MARKER.matcher(remainder).replaceFirst("").strip();
                    if (remainder.length() >= MIN_ANSWER) {
                        add(found, question, remainder, firstCode(parent), "inline-question");
                        continue;
                    }
                }
            }
            StringBuilder answer = new StringBuilder();
            StringBuilder code = new StringBuilder();
            Element sibling = bold.nextElementSibling();
            if (sibling == null && parent != null) sibling = parent.nextElementSibling();
            int count = 0;
            while (sibling != null && count++ < 8) {
                if (isHeadingTag(sibling.tagName()) || looksLikeQuestionBlock(sibling)) break;
                if (sibling.select("strong,b").stream().anyMatch(e -> looksLikeQuestion(e.text()))) break;
                appendWithNewline(answer, domToText(sibling));
                if (code.isEmpty()) {
                    String c = firstCode(sibling);
                    if (c != null) code.append(c);
                }
                sibling = sibling.nextElementSibling();
            }
            add(found, question, answer.toString(), code.toString(), "bold-question");
        }
    }

    // ------------------------------------------------------------------
    // Plain text Q/A extraction (also used for saved extracted content retry)
    // ------------------------------------------------------------------

    private void extractPlainTextInto(String text, String method, Map<String, ExtractedQa> found) {
        if (text == null || text.isBlank()) return;
        String normalized = text.replace("\r\n", "\n").replace('\r', '\n');
        String[] lines = normalized.split("\n", -1);
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i].strip();
            if (line.isEmpty()) continue;
            Matcher inline = INLINE_QA.matcher(line);
            if (inline.matches()) {
                add(found, inline.group(1), inline.group(2), "", method);
                continue;
            }
            ParsedQuestion parsedQuestion = parseQuestionLine(line);
            if (parsedQuestion == null) continue;
            List<String> answerLines = new ArrayList<>();
            int j = i + 1;
            while (j < lines.length) {
                String next = lines[j].strip();
                if (next.isEmpty()) {
                    if (!answerLines.isEmpty()) answerLines.add("");
                    j++;
                    continue;
                }
                if (parseQuestionLine(next) != null || INLINE_QA.matcher(next).matches()) break;
                answerLines.add(lines[j]);
                j++;
            }
            String answer = cleanAnswerLines(answerLines);
            if (!parsedQuestion.explicit && answer.length() < 25) continue;
            if (answer.length() < MIN_ANSWER) continue;
            add(found, parsedQuestion.question, answer, extractFencedCode(answer), method);
            i = j - 1;
        }
    }

    private record ParsedQuestion(String question, boolean explicit) {
    }

    private ParsedQuestion parseQuestionLine(String rawLine) {
        String line = rawLine.strip();
        if (line.isEmpty()) return null;
        line = HEADING_PREFIX.matcher(line).replaceFirst("");
        boolean explicit = false;
        String candidate = line;
        Matcher qp = QUESTION_PREFIX.matcher(candidate);
        if (qp.find()) {
            explicit = true;
            candidate = candidate.substring(qp.end()).strip();
        } else {
            Matcher np = NUMBER_PREFIX.matcher(candidate);
            if (np.find()) {
                String rest = candidate.substring(np.end()).strip();
                if (looksLikeQuestion(rest)) candidate = rest;
            }
        }
        String question = cleanQuestion(candidate);
        if (!isUsableQuestionText(question)) return null;
        if (!explicit && !looksLikeQuestion(question)) return null;
        return new ParsedQuestion(question, explicit);
    }

    // ------------------------------------------------------------------
    // Text/code helpers
    // ------------------------------------------------------------------

    private void add(Map<String, ExtractedQa> found, String rawQuestion, String rawAnswer, String rawCode, String method) {
        String question = cleanQuestion(rawQuestion);
        String answer = normalizeAnswerText(rawAnswer);
        if (!isUsableQuestionText(question) || answer == null || answer.length() < MIN_ANSWER) return;
        if (QuestionKeys.normalizeTitle(question).equals(QuestionKeys.normalizeTitle(answer))) return;
        String key = QuestionKeys.normalizeTitle(question);
        if (key.length() < 4) return;
        String code = cleanCode(rawCode);
        if (code == null) code = extractFencedCode(answer);
        ExtractedQa candidate = new ExtractedQa(question, answer, code, method);
        ExtractedQa existing = found.get(key);
        if (existing == null) {
            if (found.size() < MAX_QUESTIONS) found.put(key, candidate);
        } else if (answer.length() > existing.answer().length() + 40) {
            found.put(key, candidate);
        }
    }

    private List<ExtractedQa> limit(Map<String, ExtractedQa> found) {
        if (found.size() <= MAX_QUESTIONS) return new ArrayList<>(found.values());
        return new ArrayList<>(found.values()).subList(0, MAX_QUESTIONS);
    }

    private boolean looksLikeQuestion(String raw) {
        if (raw == null) return false;
        String text = raw.replaceAll("\\s+", " ").strip();
        if (text.length() < MIN_QUESTION || text.length() > MAX_QUESTION + 40) return false;
        if (QUESTION_PREFIX.matcher(text).find()) return isUsableQuestionText(cleanQuestion(text));
        String withoutNumber = NUMBER_PREFIX.matcher(text).replaceFirst("").strip();
        if (withoutNumber.endsWith("?")) return isUsableQuestionText(cleanQuestion(withoutNumber));
        if (QUESTION_START.matcher(withoutNumber).matches()) {
            if (withoutNumber.length() <= MAX_QUESTION && !withoutNumber.endsWith(".")) return isUsableQuestionText(cleanQuestion(withoutNumber));
        }
        return false;
    }

    private boolean isUsableQuestionText(String question) {
        if (question == null) return false;
        String q = question.strip();
        if (q.length() < MIN_QUESTION || q.length() > MAX_QUESTION) return false;
        if (q.matches("(?i)^(home|menu|contact|about|login|register|share|tweet|related posts?|read more|next|previous)$")) return false;
        return q.chars().anyMatch(Character::isLetter);
    }

    private String cleanQuestion(String raw) {
        if (raw == null) return "";
        String text = raw.replace('\u00a0', ' ').replaceAll("\\s+", " ").strip();
        text = HEADING_PREFIX.matcher(text).replaceFirst("");
        text = QUESTION_PREFIX.matcher(text).replaceFirst("");
        if (text.matches("^\\d+\\s*[.)-]\\s+.*")) text = text.replaceFirst("^\\d+\\s*[.)-]\\s+", "");
        text = text.replaceAll("^[\\-*•]+\\s*", "");
        if (text.length() > MAX_QUESTION) text = text.substring(0, MAX_QUESTION).strip();
        return text;
    }

    private String normalizeAnswerText(String raw) {
        if (raw == null) return null;
        String answer = normalizePlainText(raw);
        answer = LEADING_ANSWER_MARKER.matcher(answer).replaceFirst("").strip();
        return answer.isBlank() ? null : answer;
    }

    private String cleanAnswerLines(List<String> lines) {
        if (lines.isEmpty()) return "";
        List<String> cleaned = new ArrayList<>();
        boolean firstContent = true;
        for (String line : lines) {
            String l = line == null ? "" : line.replaceAll("[ \\t]+$", "");
            if (l.isBlank()) {
                if (!cleaned.isEmpty() && !cleaned.get(cleaned.size() - 1).isEmpty()) cleaned.add("");
                continue;
            }
            if (firstContent) {
                l = LEADING_ANSWER_MARKER.matcher(l.strip()).replaceFirst("").strip();
                if (l.isEmpty()) continue;
                firstContent = false;
            } else {
                l = l.strip();
            }
            cleaned.add(l);
        }
        return String.join("\n", cleaned).strip();
    }

    private String normalizePlainText(String raw) {
        if (raw == null) return "";
        String input = raw.replace("\r\n", "\n").replace('\r', '\n').replace('\u00a0', ' ');
        String[] lines = input.split("\n", -1);
        List<String> out = new ArrayList<>();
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

    private String domToText(Element root) {
        if (root == null) return "";
        StringBuilder sb = new StringBuilder();
        walk(root, sb);
        return normalizePlainText(sb.toString());
    }

    private void walk(Node node, StringBuilder sb) {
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
            String code = el.wholeText().replace("\r\n", "\n").replace('\r', '\n');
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

    private void ensureNewline(StringBuilder sb) {
        if (sb.length() > 0 && sb.charAt(sb.length() - 1) != '\n') sb.append('\n');
    }

    private void appendWithNewline(StringBuilder sb, String text) {
        if (text == null || text.isBlank()) return;
        if (sb.length() > 0) sb.append('\n');
        sb.append(text.strip());
    }

    private String firstCode(Element root) {
        if (root == null) return null;
        for (Element pre : root.select("pre")) {
            String code = pre.wholeText().trim();
            if (code.length() >= 10) return cleanCode(code);
        }
        for (Element codeEl : root.select("code")) {
            String code = codeEl.wholeText().trim();
            if (code.length() >= 30 && (code.contains("\n") || CODE_HINT.matcher(code).find())) {
                return cleanCode(code);
            }
        }
        return null;
    }

    private String cleanCode(String raw) {
        if (raw == null) return null;
        String code = raw.replace("\r\n", "\n").replace('\r', '\n').strip();
        if (code.length() < 10) return null;
        return code.length() > 4000 ? code.substring(0, 4000).strip() : code;
    }

    private String extractFencedCode(String text) {
        if (text == null || !text.contains("```")) return null;
        Matcher m = Pattern.compile("(?s)```[^\\n]*\\n?(.*?)```").matcher(text);
        while (m.find()) {
            String code = cleanCode(m.group(1));
            if (code != null) return code;
        }
        return null;
    }

    private record ParsedAnswer(String text, String code) {
    }
}
