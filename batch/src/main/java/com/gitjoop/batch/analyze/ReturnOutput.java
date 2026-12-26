package com.gitjoop.batch.analyze;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

public record ReturnOutput(String hook, @Nullable String reason, List<String> evidenceIds) {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    public ReturnOutput {
        evidenceIds = List.copyOf(evidenceIds);
    }

    public record Read(
            @Nullable ReturnOutput output, @Nullable String failure) {}

    public static Read read(@Nullable String text) {
        if (text == null || text.isBlank()) {
            return new Read(null, "본문이 비어 있음");
        }
        JsonNode root;
        try {
            root = JSON.readTree(text);
        } catch (JacksonException e) {
            return new Read(null, "JSON이 아님 (" + e.getOriginalMessage() + ")");
        }
        if (root == null || !root.isObject()) {
            return new Read(null, "JSON 객체가 아님");
        }
        String hook = AnalysisOutput.string(root, "hook");
        if (hook == null) {
            return new Read(null, "문자열 필드가 없음 (hook)");
        }
        return new Read(new ReturnOutput(hook, AnalysisOutput.reason(root), evidenceIds(root)), null);
    }

    private static List<String> evidenceIds(JsonNode root) {
        List<String> ids = new ArrayList<>();
        JsonNode idsNode = root.get("evidenceIds");
        if (idsNode != null && idsNode.isArray()) {
            for (JsonNode id : idsNode) {
                if (id.isString()) {
                    ids.add(id.asString());
                }
            }
        }
        return ids;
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
}
