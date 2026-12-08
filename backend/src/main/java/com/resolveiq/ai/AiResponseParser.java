package com.resolveiq.ai;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.resolveiq.enums.Severity;
import com.resolveiq.enums.SupportTeam;
import com.resolveiq.enums.TicketCategory;
import com.resolveiq.enums.TicketPriority;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * Turns raw model text into typed results. Tolerant about formatting (code fences, text around the
 * JSON, "High" for HIGH) and strict about meaning: an unknown category, a missing summary or a
 * citation of a source that was never supplied is rejected.
 */
@Component
@RequiredArgsConstructor
public class AiResponseParser {

    private static final int MAX_ITEMS = 10;
    private static final int MAX_ITEM_LENGTH = 500;
    private static final int MAX_TEXT_LENGTH = 6000;

    private final ObjectMapper mapper;
    private final CommandSafetyFilter safety;

    public TriageResult parseTriage(String raw) {
        JsonNode json = readObject(raw);
        return new TriageResult(
                enumValue(json, "category", TicketCategory.class),
                enumValue(json, "priority", TicketPriority.class),
                enumValue(json, "severity", Severity.class),
                texts(json, "keywords"),
                requiredText(json, "summary"),
                enumValue(json, "supportTeam", SupportTeam.class),
                safety.keepSafe(texts(json, "troubleshootingSteps")),
                confidence(json));
    }

    public ResolutionResult parseResolution(String raw, int evidenceCount) {
        JsonNode json = readObject(raw);
        String resolution = requiredText(json, "recommendedResolution");
        if (!safety.isSafe(resolution)) {
            throw new AiResponseException("The recommended resolution contains a destructive command");
        }
        return new ResolutionResult(requiredText(json, "summary"), texts(json, "possibleCauses"),
                safety.keepSafe(texts(json, "troubleshootingSteps")), resolution, requiredText(json, "reasoning"),
                sourceNumbers(json, evidenceCount), confidence(json));
    }

    public AnswerResult parseAnswer(String raw, int evidenceCount) {
        JsonNode json = readObject(raw);
        JsonNode answered = json.get("answered");
        if (answered == null || !answered.isBoolean()) {
            throw new AiResponseException("Field 'answered' is missing or not a boolean");
        }
        List<Integer> sources = sourceNumbers(json, evidenceCount);
        // An answer that cites nothing cannot be checked by the reader, so it does not count as one.
        return new AnswerResult(answered.asBoolean() && !sources.isEmpty(), requiredText(json, "answer"), sources);
    }

    private JsonNode readObject(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new AiResponseException("The model returned an empty response");
        }
        // Reasoning models may think out loud first.
        String text = raw.replaceAll("(?s)<think>.*?</think>", "");
        int start = text.indexOf('{');
        int end = text.lastIndexOf('}');
        if (start < 0 || end <= start) {
            throw new AiResponseException("The model did not return a JSON object");
        }
        try {
            return mapper.readTree(text.substring(start, end + 1));
        } catch (JsonProcessingException e) {
            throw new AiResponseException("The model returned malformed JSON", e);
        }
    }

    private static <E extends Enum<E>> E enumValue(JsonNode json, String field, Class<E> type) {
        String value = requiredText(json, field).toUpperCase().replaceAll("[\\s-]+", "_");
        try {
            return Enum.valueOf(type, value);
        } catch (IllegalArgumentException e) {
            throw new AiResponseException("'%s' is not a valid %s".formatted(value, field));
        }
    }

    private static String requiredText(JsonNode json, String field) {
        JsonNode node = json.get(field);
        if (node == null || !node.isTextual() || node.asText().isBlank()) {
            throw new AiResponseException("Field '%s' is missing or empty".formatted(field));
        }
        return truncate(node.asText().trim(), MAX_TEXT_LENGTH);
    }

    private static List<String> texts(JsonNode json, String field) {
        Set<String> values = new LinkedHashSet<>();
        JsonNode node = json.get(field);
        if (node != null && node.isArray()) {
            for (JsonNode item : node) {
                if (item.isTextual() && !item.asText().isBlank() && values.size() < MAX_ITEMS) {
                    values.add(truncate(item.asText().trim(), MAX_ITEM_LENGTH));
                }
            }
        }
        return new ArrayList<>(values);
    }

    private static List<Integer> sourceNumbers(JsonNode json, int evidenceCount) {
        Set<Integer> numbers = new LinkedHashSet<>();
        JsonNode node = json.get("sourceNumbers");
        if (node != null && node.isArray()) {
            for (JsonNode item : node) {
                if (item.canConvertToInt() && item.asInt() >= 1 && item.asInt() <= evidenceCount) {
                    numbers.add(item.asInt());
                }
            }
        }
        return new ArrayList<>(numbers);
    }

    private static double confidence(JsonNode json) {
        JsonNode node = json.get("confidence");
        if (node == null || !node.isNumber()) {
            throw new AiResponseException("Field 'confidence' is missing or not a number");
        }
        double value = node.asDouble();
        if (value > 1 && value <= 100) {
            value = value / 100; // "85" instead of 0.85 is a common and unambiguous slip
        }
        if (value < 0 || value > 1) {
            throw new AiResponseException("Confidence %s is out of range".formatted(node.asText()));
        }
        return value;
    }

    private static String truncate(String text, int max) {
        return text.length() <= max ? text : text.substring(0, max);
    }
}
