package com.gitjoop.core.intro;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.jspecify.annotations.Nullable;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

public final class DetailDocJson {

    public static final int VERSION = 1;

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private DetailDocJson() {}

    public static String write(DetailDoc doc) {
        ObjectNode root = JSON.createObjectNode();
        root.put("version", VERSION);
        ArrayNode sections = root.putArray("sections");
        for (DetailDoc.Section s : doc.sections()) {
            ObjectNode section = sections.addObject();
            section.put("title", s.title());
            ArrayNode paragraphs = section.putArray("paragraphs");
            s.paragraphs().forEach(paragraphs::add);
            if (s.flow() == null) {
                section.putNull("flow");
            } else {
                ArrayNode flow = section.putArray("flow");
                for (DetailDoc.FlowStep step : s.flow()) {
                    flow.addObject().put("name", step.name()).put("description", step.description());
                }
            }
        }
        return JSON.writeValueAsString(root);
    }

    public static Optional<DetailDoc> read(String json) {
        if (json == null || json.isBlank()) {
            return Optional.empty();
        }
        JsonNode root;
        try {
            root = JSON.readTree(json);
        } catch (JacksonException e) {
            return Optional.empty();
        }
        if (root == null || !root.isObject()) {
            return Optional.empty();
        }
        JsonNode version = root.get("version");
        if (version == null || !version.isInt() || version.intValue() != VERSION) {
            return Optional.empty();
        }
        JsonNode sectionsNode = root.get("sections");
        if (sectionsNode == null || !sectionsNode.isArray()) {
            return Optional.empty();
        }
        List<DetailDoc.Section> sections = new ArrayList<>();
        for (JsonNode node : sectionsNode) {
            DetailDoc.Section section = section(node);
            if (section == null) {
                return Optional.empty();
            }
            sections.add(section);
        }
        return Optional.of(new DetailDoc(sections));
    }

    private static DetailDoc.@Nullable Section section(JsonNode node) {
        if (!node.isObject()) {
            return null;
        }
        String title = string(node.get("title"));
        JsonNode paragraphsNode = node.get("paragraphs");
        if (title == null || paragraphsNode == null || !paragraphsNode.isArray()) {
            return null;
        }
        List<String> paragraphs = new ArrayList<>();
        for (JsonNode p : paragraphsNode) {
            String paragraph = string(p);
            if (paragraph == null) {
                return null;
            }
            paragraphs.add(paragraph);
        }
        JsonNode flowNode = node.get("flow");
        if (flowNode == null || flowNode.isNull()) {
            return new DetailDoc.Section(title, paragraphs, null);
        }
        if (!flowNode.isArray()) {
            return null;
        }
        List<DetailDoc.FlowStep> flow = new ArrayList<>();
        for (JsonNode step : flowNode) {
            String name = step.isObject() ? string(step.get("name")) : null;
            String description = step.isObject() ? string(step.get("description")) : null;
            if (name == null || description == null) {
                return null;
            }
            flow.add(new DetailDoc.FlowStep(name, description));
        }
        return new DetailDoc.Section(title, paragraphs, flow);
    }

    private static @Nullable String string(@Nullable JsonNode node) {
        return node != null && node.isString() ? node.asString() : null;
    }
}
