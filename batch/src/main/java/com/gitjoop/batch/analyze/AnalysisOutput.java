package com.gitjoop.batch.analyze;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

public record AnalysisOutput(
        String hook, String oneLiner, String easyExplanation, String reason, List<String> evidenceIds, String detail) {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    public AnalysisOutput {
        evidenceIds = List.copyOf(evidenceIds);
    }

    public static Optional<AnalysisOutput> parse(String text) {
        return Optional.ofNullable(read(text).output());
    }

    public record Read(AnalysisOutput output, String failure) {
        static Read ok(AnalysisOutput output) {
            return new Read(output, null);
        }

        static Read fail(String failure) {
            return new Read(null, failure);
        }
    }

    public static Read read(String text) {
        if (text == null || text.isBlank()) {
            return Read.fail("본문이 비어 있음");
        }
        JsonNode root;
        try {
            root = JSON.readTree(text);
        } catch (JacksonException e) {
            return Read.fail("JSON이 아님 (" + e.getOriginalMessage() + ")");
        }
        if (root == null || !root.isObject()) {
            return Read.fail("JSON 객체가 아님");
        }
        String hook = string(root, "hook");
        String oneLiner = string(root, "oneLiner");
        String easy = string(root, "easyExplanation");
        String detail = string(root, "detail");
        if (hook == null || oneLiner == null || easy == null || detail == null) {
            List<String> missing = new ArrayList<>();
            if (hook == null) missing.add("hook");
            if (oneLiner == null) missing.add("oneLiner");
            if (easy == null) missing.add("easyExplanation");
            if (detail == null) missing.add("detail");
            return Read.fail("문자열 필드가 없음 (" + String.join(", ", missing) + ")");
        }
        String reason = string(root, "reason");
        if (reason != null && reason.isBlank()) {
            reason = null;
        }
        List<String> ids = new ArrayList<>();
        JsonNode idsNode = root.get("evidenceIds");
        if (idsNode != null && idsNode.isArray()) {
            for (JsonNode id : idsNode) {
                if (id.isString()) {
                    ids.add(id.asString());
                }
            }
        }
        return Read.ok(new AnalysisOutput(hook, oneLiner, easy, reason, ids, detail));
    }

    public List<String> evidenceIdsWithin(Set<String> allowed) {
        return evidenceIds.stream()
                .map(String::strip)
                .filter(allowed::contains)
                .distinct()
                .toList();
    }

    static String toJsonArray(List<String> values) {
        return JSON.writeValueAsString(values);
    }

    private static String string(JsonNode root, String field) {
        JsonNode node = root.get(field);
        return node != null && node.isString() ? node.asString() : null;
    }
}
