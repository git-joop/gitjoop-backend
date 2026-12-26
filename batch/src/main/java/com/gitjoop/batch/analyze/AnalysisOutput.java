package com.gitjoop.batch.analyze;

import com.gitjoop.core.intro.DetailDoc;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.jspecify.annotations.Nullable;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

public record AnalysisOutput(
        String hook,
        @Nullable String label,
        String oneLiner,
        String easyExplanation,
        @Nullable String reason,
        DetailOutput detail) {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    public static Optional<AnalysisOutput> parse(String text) {
        return Optional.ofNullable(read(text).output());
    }

    public record Read(
            @Nullable AnalysisOutput output, @Nullable String failure) {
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
        if (hook == null || oneLiner == null || easy == null) {
            List<String> missing = new ArrayList<>();
            if (hook == null) missing.add("hook");
            if (oneLiner == null) missing.add("oneLiner");
            if (easy == null) missing.add("easyExplanation");
            return Read.fail("문자열 필드가 없음 (" + String.join(", ", missing) + ")");
        }
        DetailOutput detail;
        try {
            detail = DetailOutput.read(root.get("detail"));
        } catch (DetailOutput.FormatException e) {
            return Read.fail("detail 형식이 아님 (" + e.getMessage() + ")");
        }
        return Read.ok(new AnalysisOutput(hook, label(root), oneLiner, easy, reason(root), detail));
    }

    private static @Nullable String label(JsonNode root) {
        return nonBlankString(root, "label");
    }

    static @Nullable String reason(JsonNode root) {
        return nonBlankString(root, "reason");
    }

    private static @Nullable String nonBlankString(JsonNode root, String field) {
        String value = string(root, field);
        return value == null || value.isBlank() ? null : value;
    }

    public DetailDoc detailWithin(boolean hasChanges) {
        return detail.toDoc(hasChanges);
    }

    static @Nullable String string(JsonNode root, String field) {
        JsonNode node = root.get(field);
        return node != null && node.isString() ? node.asString() : null;
    }
}
