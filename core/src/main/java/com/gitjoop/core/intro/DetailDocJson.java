package com.gitjoop.core.intro;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import org.jspecify.annotations.Nullable;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

public final class DetailDocJson {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private DetailDocJson() {}

    public static String write(DetailDoc doc) {
        if (doc.version() != DetailDoc.BLOCKS) {
            throw new IllegalArgumentException("쓸 수 없는 저장 형식입니다: " + doc.version());
        }
        ObjectNode root = JSON.createObjectNode();
        root.put("version", doc.version());
        ArrayNode sections = root.putArray("sections");
        for (DetailDoc.Section s : doc.sections()) {
            writeSection(sections.addObject(), s);
        }
        return JSON.writeValueAsString(root);
    }

    private static void writeSection(ObjectNode section, DetailDoc.Section s) {
        section.put("title", s.title());
        ArrayNode blocks = section.putArray("blocks");
        for (DetailDoc.Block block : s.blocks()) {
            writeBlock(blocks.addObject(), block);
        }
    }

    private static void writeBlock(ObjectNode node, DetailDoc.Block block) {
        switch (block) {
            case DetailDoc.Paragraph p -> node.put("type", "paragraph").put("text", p.text());
            case DetailDoc.Items list -> {
                node.put("type", "list");
                list.items().forEach(node.putArray("items")::add);
            }
            case DetailDoc.Flow f -> {
                node.put("type", "flow");
                ArrayNode steps = node.putArray("steps");
                for (DetailDoc.FlowStep step : f.steps()) {
                    steps.addObject().put("name", step.name()).put("description", step.description());
                }
            }
            case DetailDoc.Columns c -> {
                node.put("type", "columns").put("style", c.linked() ? "link" : "compare");
                node.put("caption", c.caption());
                ArrayNode columns = node.putArray("columns");
                for (DetailDoc.Column column : c.columns()) {
                    ObjectNode cell = columns.addObject().put("name", column.name());
                    column.lines().forEach(cell.putArray("lines")::add);
                }
                node.put("result", c.result());
            }
            case DetailDoc.Code c -> node.put("type", "code").put("text", c.text());
            case DetailDoc.Release r -> {
                node.put("type", "release").put("version", r.version());
                node.put("date", r.date() == null ? null : r.date().toString());
                r.items().forEach(node.putArray("items")::add);
            }
        }
    }

    public static Optional<DetailDoc> read(@Nullable String json) {
        if (json == null || json.isBlank()) {
            return Optional.empty();
        }
        try {
            return Optional.of(doc(JSON.readTree(json)));
        } catch (JacksonException | UnreadableException e) {
            return Optional.empty();
        }
    }

    private static DetailDoc doc(JsonNode root) {
        JsonNode version = root.get("version");
        if (version == null || !version.isInt()) {
            throw new UnreadableException();
        }
        return switch (version.intValue()) {
            case DetailDoc.PARAGRAPHS_AND_FLOW ->
                new DetailDoc(
                        DetailDoc.PARAGRAPHS_AND_FLOW, list(root.get("sections"), DetailDocJson::paragraphsAndFlow));
            case DetailDoc.BLOCKS ->
                new DetailDoc(
                        DetailDoc.BLOCKS,
                        list(
                                root.get("sections"),
                                s -> new DetailDoc.Section(
                                        string(s.get("title")), list(s.get("blocks"), DetailDocJson::block))));
            default -> throw new UnreadableException();
        };
    }

    private static DetailDoc.Section paragraphsAndFlow(JsonNode node) {
        JsonNode flow = node.get("flow");
        return DetailDoc.Section.of(
                string(node.get("title")), strings(node.get("paragraphs")), absent(flow) ? null : steps(flow));
    }

    private static DetailDoc.Block block(JsonNode node) {
        return switch (string(node.get("type"))) {
            case "paragraph" -> new DetailDoc.Paragraph(string(node.get("text")));
            case "list" -> new DetailDoc.Items(strings(node.get("items")));
            case "flow" -> new DetailDoc.Flow(steps(node.get("steps")));
            case "columns" ->
                new DetailDoc.Columns(
                        linked(string(node.get("style"))),
                        optionalString(node.get("caption")),
                        list(
                                node.get("columns"),
                                c -> new DetailDoc.Column(string(c.get("name")), strings(c.get("lines")))),
                        optionalString(node.get("result")));
            case "code" -> new DetailDoc.Code(string(node.get("text")));
            case "release" ->
                new DetailDoc.Release(
                        optionalString(node.get("version")), date(node.get("date")), strings(node.get("items")));
            default -> throw new UnreadableException();
        };
    }

    private static boolean linked(String style) {
        return switch (style) {
            case "link" -> true;
            case "compare" -> false;
            default -> throw new UnreadableException();
        };
    }

    private static @Nullable LocalDate date(@Nullable JsonNode node) {
        String text = optionalString(node);
        if (text == null) {
            return null;
        }
        try {
            return LocalDate.parse(text);
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    private static List<DetailDoc.FlowStep> steps(@Nullable JsonNode node) {
        return list(node, s -> new DetailDoc.FlowStep(string(s.get("name")), string(s.get("description"))));
    }

    private static List<String> strings(@Nullable JsonNode node) {
        return list(node, DetailDocJson::string);
    }

    private static <T> List<T> list(@Nullable JsonNode node, Function<JsonNode, T> item) {
        if (node == null || !node.isArray()) {
            throw new UnreadableException();
        }
        List<T> items = new ArrayList<>();
        for (JsonNode child : node) {
            items.add(item.apply(child));
        }
        return items;
    }

    private static @Nullable String optionalString(@Nullable JsonNode node) {
        if (absent(node)) {
            return null;
        }
        String text = string(node);
        return text.isBlank() ? null : text;
    }

    private static String string(@Nullable JsonNode node) {
        if (node == null || !node.isString()) {
            throw new UnreadableException();
        }
        return node.asString();
    }

    private static boolean absent(@Nullable JsonNode node) {
        return node == null || node.isNull();
    }

    private static final class UnreadableException extends RuntimeException {
        private static final long serialVersionUID = 1L;

        UnreadableException() {
            super(null, null, false, false);
        }
    }
}
