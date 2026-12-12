package com.gitjoop.batch.describe;

import com.gitjoop.core.describe.DescriptionCategory;
import com.gitjoop.core.describe.DescriptionHow;
import com.gitjoop.core.describe.RepoDescriptionContent;
import com.gitjoop.core.intro.DetailDoc;
import java.util.ArrayList;
import java.util.List;
import org.jspecify.annotations.Nullable;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

final class DescribeOutput {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private DescribeOutput() {}

    record Read(
            @Nullable RepoDescriptionContent content,
            @Nullable String failure) {}

    record Judgement(boolean affects, String reason) {}

    record JudgeRead(
            @Nullable Judgement judgement, @Nullable String failure) {}

    static Read read(String text) {
        JsonNode root;
        try {
            root = JSON.readTree(text);
        } catch (JacksonException e) {
            return new Read(null, "JSON이 아님");
        }
        if (root == null || !root.isObject()) {
            return new Read(null, "JSON 객체가 아님");
        }
        try {
            String summary = string(root, "summary");
            List<String> features = strings(root.get("features"), "features");
            DescriptionCategory category = category(root.get("category"));
            List<String> what = strings(root.get("what"), "what");
            DescriptionHow how = how(root.get("how"));
            List<String> who = strings(root.get("who"), "who");
            return new Read(
                    new RepoDescriptionContent(summary, features, category, what, how, who, changeNote(root)), null);
        } catch (FormatException e) {
            return new Read(null, "형식이 맞지 않음: " + e.getMessage());
        }
    }

    static JudgeRead readJudgement(String text) {
        JsonNode root;
        try {
            root = JSON.readTree(text);
        } catch (JacksonException e) {
            return new JudgeRead(null, "JSON이 아님");
        }
        if (root == null || !root.isObject()) {
            return new JudgeRead(null, "JSON 객체가 아님");
        }
        JsonNode affects = root.get("affects");
        if (affects == null || !affects.isBoolean()) {
            return new JudgeRead(null, "형식이 맞지 않음: affects");
        }
        JsonNode reason = root.get("reason");
        if (reason == null || !reason.isString()) {
            return new JudgeRead(null, "형식이 맞지 않음: reason");
        }
        return new JudgeRead(
                new Judgement(affects.asBoolean(), reason.asString().strip()), null);
    }

    private static DescriptionCategory category(@Nullable JsonNode node) {
        if (node == null || !node.isString()) {
            throw new FormatException("category");
        }
        for (DescriptionCategory c : DescriptionCategory.values()) {
            if (c.name().equals(node.asString())) {
                return c;
            }
        }
        throw new FormatException("category가 정한 분류가 아님(" + node.asString() + ")");
    }

    private static DescriptionHow how(@Nullable JsonNode node) {
        if (node == null || !node.isObject()) {
            throw new FormatException("how");
        }
        List<String> paragraphs = strings(node.get("paragraphs"), "how.paragraphs");
        JsonNode flowNode = node.get("flow");
        if (flowNode == null || !(flowNode.isArray() || flowNode.isNull())) {
            throw new FormatException("how.flow");
        }
        List<DetailDoc.FlowStep> flow = new ArrayList<>();
        for (int i = 0; i < flowNode.size(); i++) {
            JsonNode step = flowNode.get(i);
            String path = "how.flow[" + i + "]";
            if (step == null || !step.isObject()) {
                throw new FormatException(path);
            }
            flow.add(new DetailDoc.FlowStep(string(step, "name", path), string(step, "description", path)));
        }
        return new DescriptionHow(paragraphs, flowNode.isNull() ? null : flow);
    }

    private static List<String> strings(@Nullable JsonNode node, String path) {
        if (node == null || !node.isArray()) {
            throw new FormatException(path);
        }
        List<String> values = new ArrayList<>();
        for (JsonNode item : node) {
            if (!item.isString()) {
                throw new FormatException(path);
            }
            values.add(item.asString());
        }
        return values;
    }

    private static @Nullable String changeNote(JsonNode root) {
        JsonNode node = root.get("changeNote");
        if (node == null || !node.isString() || node.asString().isBlank()) {
            return null;
        }
        return node.asString().strip();
    }

    private static String string(JsonNode parent, String field) {
        return string(parent, field, null);
    }

    private static String string(JsonNode parent, String field, @Nullable String path) {
        JsonNode node = parent.get(field);
        if (node == null || !node.isString()) {
            throw new FormatException(path == null ? field : path + "." + field);
        }
        return node.asString();
    }

    private static final class FormatException extends RuntimeException {
        private static final long serialVersionUID = 1L;

        FormatException(String message) {
            super(message, null, false, false);
        }
    }
}
