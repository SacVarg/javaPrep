package com.academy.resource;

import com.academy.ai.AiService;
import com.academy.common.ApiException;
import com.academy.common.JsonUtils;
import com.academy.question.QuestionDtos.FollowUpDto;
import com.academy.question.QuestionDtos.ReferenceDto;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Generates draft interview questions from an ingested resource using the optional
 * AI provider. Never fabricates content when AI is unavailable: callers receive an
 * explicit generation status/message and the extracted resource is preserved.
 */
@Slf4j
@Component
public class ContentQuestionGenerator {

    public record Outcome(String status, String message, int questionCount) {
    }

    private static final String SYSTEM_PROMPT = """
            You are a senior Java backend interview coach building a rigorous question bank for
            engineers with around eight years of experience. Given extracted content from one
            technical resource, create 3 to 5 high-value interview questions grounded in that
            content. Avoid generic textbook filler. Use clear, simple engineering English.

            Return ONLY a JSON array. Each element must be an object with exactly these fields:
            - title: interview question, specific and natural (string)
            - difficulty: one of EASY, MEDIUM, HARD, EXPERT
            - experienceLevel: one of JUNIOR, MID, SENIOR, LEAD, ARCHITECT
            - questionType: one of CONCEPTUAL, SCENARIO, CODING, ARCHITECTURE, TROUBLESHOOTING
            - tags: array of 3-6 short lowercase topic tags (strings)
            - frequentlyAsked: boolean
            - javaVersion: short string or ""
            - springVersion: short string or ""
            - quick: natural 2-4 sentence interview-ready answer (string)
            - detailed: deeper technical explanation including internals/mechanisms/trade-offs (string)
            - realWorld: concrete production scenario or experience-based example (string)
            - practicalExample: practical guidance or example of applying it (string)
            - codeExample: short Java/config/SQL snippet when applicable, otherwise "" (string)
            - commonMistakes: common misconceptions or mistakes (string)
            - interviewerExpectations: what a strong candidate is expected to cover (string)
            - followUps: array of 2-3 objects {"prompt": string, "answer": string}
            - references: array of 0-2 objects {"title": string, "url": string} only if URLs appear in the content

            Do not invent statistics, credentials or citations. Do not wrap the JSON in commentary.
            """;

    private final AiService aiService;
    private final GeneratedQuestionWriter writer;
    private final ObjectMapper objectMapper;

    public ContentQuestionGenerator(AiService aiService, GeneratedQuestionWriter writer, ObjectMapper objectMapper) {
        this.aiService = aiService;
        this.writer = writer;
        this.objectMapper = objectMapper;
    }

    public Outcome generate(Long adminId, ResourceIngestionJob job, LearningResource resource,
                            IngestionClassifier.Classification classification) {
        AiService.AiStatus status = aiService.status(adminId);
        if (!status.available()) {
            if (!status.enabled() || !status.keyConfigured()) {
                return new Outcome("NOT_CONFIGURED",
                        status.message() + " Extracted content was saved, but question generation did not run.", 0);
            }
            return new Outcome("SKIPPED",
                    status.message() + " Extracted content was saved, but question generation did not run.", 0);
        }
        String prompt = buildPrompt(resource, classification);
        String raw;
        try {
            raw = aiService.chat(adminId, "resource-question-generation", SYSTEM_PROMPT, prompt);
        } catch (ApiException ex) {
            return new Outcome("FAILED", "Question generation failed: " + ex.getMessage()
                    + " Extracted content was saved and can be reviewed; retry generation later.", 0);
        } catch (Exception ex) {
            log.warn("AI question generation failed for resource {}: {}", resource.getId(), ex.toString());
            return new Outcome("FAILED", "Question generation failed because the AI provider request errored. "
                    + "Extracted content was saved and can be reviewed; retry generation later.", 0);
        }
        try {
            List<GeneratedQuestion> questions = parse(raw);
            if (questions.isEmpty()) {
                return new Outcome("FAILED", "The AI response did not contain usable questions. "
                        + "Extracted content was saved and can be reviewed; retry generation later.", 0);
            }
            int count = writer.saveDrafts(adminId, job, resource, classification, questions).size();
            return new Outcome("GENERATED", "Generated " + count + " draft question"
                    + (count == 1 ? "" : "s") + " from the extracted content. Review, edit and publish them.", count);
        } catch (Exception ex) {
            log.warn("Could not parse AI generated questions for resource {}: {}", resource.getId(), ex.toString());
            return new Outcome("FAILED", "The AI response could not be parsed into draft questions. "
                    + "Extracted content was saved and can be reviewed; retry generation later.", 0);
        }
    }

    private String buildPrompt(LearningResource resource, IngestionClassifier.Classification classification) {
        String content = resource.getExtractedContent() == null ? "" : resource.getExtractedContent();
        if (content.length() > 8500) content = content.substring(0, 8500);
        ObjectNode root = objectMapper.createObjectNode();
        root.put("resourceTitle", resource.getTitle());
        root.put("resourceUrl", resource.getUrl());
        root.put("publisher", resource.getPublisher() == null ? "" : resource.getPublisher());
        root.put("summary", resource.getSummary() == null ? "" : resource.getSummary());
        root.put("assignedSubject", classification.subjectTitle());
        root.put("assignedTopic", classification.topicTitle());
        root.put("extractedContent", content);
        return "Create interview questions from this resource:\n" + root.toPrettyString();
    }

    private List<GeneratedQuestion> parse(String raw) throws Exception {
        String cleaned = raw.trim();
        if (cleaned.startsWith("```")) {
            int firstNewline = cleaned.indexOf('\n');
            if (firstNewline > 0) cleaned = cleaned.substring(firstNewline + 1);
            int fence = cleaned.lastIndexOf("```");
            if (fence >= 0) cleaned = cleaned.substring(0, fence);
        }
        int start = cleaned.indexOf('[');
        int end = cleaned.lastIndexOf(']');
        JsonNode root = null;
        if (start >= 0 && end > start) {
            root = objectMapper.readTree(cleaned.substring(start, end + 1));
        } else {
            int objStart = cleaned.indexOf('{');
            int objEnd = cleaned.lastIndexOf('}');
            if (objStart >= 0 && objEnd > objStart) {
                JsonNode obj = objectMapper.readTree(cleaned.substring(objStart, objEnd + 1));
                root = obj.isArray() ? obj : obj.path("questions");
            }
        }
        if (root == null || !root.isArray()) {
            throw new IllegalArgumentException("No JSON array in AI response");
        }
        List<GeneratedQuestion> questions = new ArrayList<>();
        for (JsonNode n : root) {
            if (questions.size() >= 5) break;
            if (!n.isObject()) continue;
            String title = firstText(n, "title", "question");
            if (title == null || title.length() < 12) continue;
            JsonNode answers = n.path("answers");
            String quick = firstText(n, "quick", "quickAnswer", "shortAnswer");
            if (quick == null) quick = text(answers, "quick");
            String detailed = firstText(n, "detailed", "detailedAnswer", "explanation");
            if (detailed == null) detailed = text(answers, "detailed");
            String realWorld = firstText(n, "realWorld", "realWorldExample", "real_world");
            if (realWorld == null) realWorld = text(answers, "realWorld");
            if (quick == null || detailed == null || realWorld == null) continue;

            String difficulty = normalizeDifficulty(firstText(n, "difficulty"));
            String level = normalizeLevel(firstText(n, "experienceLevel", "experience_level", "level"));
            String type = normalizeType(firstText(n, "questionType", "question_type", "type"));

            List<String> tags = new ArrayList<>();
            JsonNode tagsNode = n.get("tags");
            if (tagsNode != null && tagsNode.isArray()) {
                for (JsonNode t : tagsNode) {
                    if (t.isTextual() && !t.asText().isBlank() && tags.size() < 8) {
                        tags.add(t.asText().trim().toLowerCase(Locale.ROOT));
                    }
                }
            } else if (tagsNode != null && tagsNode.isTextual()) {
                for (String t : tagsNode.asText().split(",")) {
                    String v = t.trim().toLowerCase(Locale.ROOT);
                    if (!v.isEmpty() && tags.size() < 8) tags.add(v);
                }
            }
            if (tags.isEmpty()) tags.add("ingested-resource");

            List<FollowUpDto> followUps = new ArrayList<>();
            JsonNode fuNode = n.path("followUps");
            if (!fuNode.isArray()) fuNode = n.path("follow_ups");
            if (fuNode.isArray()) {
                for (JsonNode f : fuNode) {
                    if (followUps.size() >= 4) break;
                    String prompt = firstText(f, "prompt", "question");
                    String answer = text(f, "answer");
                    if (prompt != null && answer != null) followUps.add(new FollowUpDto(prompt, answer));
                }
            }
            if (followUps.isEmpty()) {
                followUps.add(new FollowUpDto("Where would this break down in a production system?",
                        "Discuss the main assumptions, failure modes and trade-offs for the scenario described in the detailed answer."));
            }

            List<ReferenceDto> refs = new ArrayList<>();
            JsonNode refNode = n.path("references");
            if (refNode.isArray()) {
                for (JsonNode r : refNode) {
                    if (refs.size() >= 2) break;
                    String rt = firstText(r, "title", "name");
                    String ru = text(r, "url");
                    if (rt != null && ru != null && (ru.startsWith("https://") || ru.startsWith("http://"))) {
                        refs.add(new ReferenceDto(rt, ru));
                    }
                }
            }

            String practical = firstText(n, "practicalExample", "practical_example", "practical");
            String code = firstText(n, "codeExample", "code_example", "code");
            String mistakes = firstText(n, "commonMistakes", "common_mistakes", "mistakes");
            String expectations = firstText(n, "interviewerExpectations", "interviewer_expectations");
            if (practical == null) practical = "Apply the approach from the detailed answer to a small service and verify the behavior with tests and metrics.";
            if (mistakes == null) mistakes = "Stating a rule without explaining its failure mode or trade-offs.";
            if (expectations == null) expectations = "A clear explanation of the mechanism, a practical trade-off and an example from real work.";
            if (code == null) code = "";

            questions.add(new GeneratedQuestion(limit(title, 500), difficulty, level, type, tags,
                    n.path("frequentlyAsked").asBoolean(n.path("frequently_asked").asBoolean(false)),
                    limit(text(n, "javaVersion"), 80), limit(text(n, "springVersion"), 80),
                    quick.trim(), detailed.trim(), realWorld.trim(), practical.trim(), code.trim(),
                    mistakes.trim(), expectations.trim(), followUps, refs));
        }
        return questions;
    }

    private String firstText(JsonNode node, String... fields) {
        for (String field : fields) {
            String value = text(node, field);
            if (value != null) return value;
        }
        return null;
    }

    private String text(JsonNode node, String field) {
        if (node == null) return null;
        JsonNode value = node.get(field);
        if (value == null || value.isNull()) return null;
        String text = value.isTextual() ? value.asText() : value.toString();
        text = text.trim();
        return text.isEmpty() ? null : text;
    }

    private String normalizeDifficulty(String value) {
        String v = value == null ? "" : value.trim().toUpperCase(Locale.ROOT);
        return switch (v) {
            case "BASIC", "EASY", "BEGINNER" -> "EASY";
            case "INTERMEDIATE", "MEDIUM" -> "MEDIUM";
            case "ADVANCED", "HARD" -> "HARD";
            case "EXPERT" -> "EXPERT";
            default -> "MEDIUM";
        };
    }

    private String normalizeLevel(String value) {
        String v = value == null ? "" : value.trim().toUpperCase(Locale.ROOT);
        return switch (v) {
            case "JUNIOR", "BASIC" -> "JUNIOR";
            case "MID", "INTERMEDIATE" -> "MID";
            case "SENIOR", "ADVANCED" -> "SENIOR";
            case "LEAD" -> "LEAD";
            case "ARCHITECT", "EXPERT" -> "ARCHITECT";
            default -> "MID";
        };
    }

    private String normalizeType(String value) {
        String v = value == null ? "" : value.trim().toUpperCase(Locale.ROOT);
        return switch (v) {
            case "CONCEPTUAL" -> "CONCEPTUAL";
            case "SCENARIO", "SCENARIO_BASED" -> "SCENARIO";
            case "CODING", "CODE" -> "CODING";
            case "ARCHITECTURE", "SYSTEM_DESIGN" -> "ARCHITECTURE";
            case "TROUBLESHOOTING", "DEBUGGING" -> "TROUBLESHOOTING";
            default -> "CONCEPTUAL";
        };
    }

    private String limit(String value, int max) {
        if (value == null) return null;
        String trimmed = value.trim();
        return trimmed.length() <= max ? trimmed : trimmed.substring(0, max);
    }
}
