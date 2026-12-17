package com.gitjoop.batch.analyze;

import com.gitjoop.core.intro.DetailDoc;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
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
        List<String> evidenceIds,
        Detail detail) {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    static final String OVERVIEW_TITLE = "어떤 프로젝트인가요";
    static final String RECENT_CHANGES_TITLE = "최근에 바뀐 점";
    static final String NOTES_TITLE = "알아 둘 점";
    static final String UNTITLED_SECTION = "더 알아보기";

    private static final Pattern BLANK_LINE = Pattern.compile("\\n\\s*\\n");
    private static final Pattern LINE_BREAK = Pattern.compile("\\r*\\n\\r*");

    public AnalysisOutput {
        evidenceIds = List.copyOf(evidenceIds);
    }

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
        Detail detail;
        try {
            detail = Detail.read(root.get("detail"));
        } catch (DetailFormatException e) {
            return Read.fail("detail 형식이 아님 (" + e.getMessage() + ")");
        }
        return Read.ok(new AnalysisOutput(hook, label(root), oneLiner, easy, reason(root), evidenceIds(root), detail));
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

    static List<String> evidenceIds(JsonNode root) {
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

    static List<String> within(List<String> evidenceIds, Set<String> allowed) {
        return evidenceIds.stream()
                .map(String::strip)
                .filter(allowed::contains)
                .distinct()
                .toList();
    }

    public List<String> evidenceIdsWithin(Set<String> allowed) {
        return within(evidenceIds, allowed);
    }

    public DetailDoc detailWithin(Set<String> allowedEvidenceIds) {
        List<DetailDoc.Section> sections = new ArrayList<>();
        sections.add(detail.overview());
        sections.addAll(detail.sections());
        if (!allowedEvidenceIds.isEmpty() && detail.recentChanges() != null) {
            sections.add(detail.recentChanges());
        }
        if (detail.notes() != null) {
            sections.add(detail.notes());
        }
        return new DetailDoc(sections);
    }

    public record Detail(
            DetailDoc.Section overview,
            List<DetailDoc.Section> sections,
            DetailDoc.@Nullable Section recentChanges,
            DetailDoc.@Nullable Section notes) {

        public Detail {
            sections = List.copyOf(sections);
        }

        static Detail read(JsonNode node) {
            String path = "detail";
            requireObject(node, path);
            DetailDoc.Section overview = section(node.get("overview"), path + ".overview", OVERVIEW_TITLE, true);
            if (overview == null) {
                throw new DetailFormatException(path + ".overview");
            }
            JsonNode sectionsNode = node.get("sections");
            if (sectionsNode == null || !sectionsNode.isArray()) {
                throw new DetailFormatException(path + ".sections");
            }
            List<DetailDoc.Section> sections = new ArrayList<>();
            for (int i = 0; i < sectionsNode.size(); i++) {
                String itemPath = path + ".sections[" + i + "]";
                JsonNode item = sectionsNode.get(i);
                requireObject(item, itemPath);
                JsonNode titleNode = item.get("title");
                if (titleNode == null || !titleNode.isString()) {
                    throw new DetailFormatException(itemPath + ".title");
                }
                String title = titleNode.asString().strip();
                DetailDoc.Section section = section(item, itemPath, title.isEmpty() ? UNTITLED_SECTION : title, true);
                if (section != null) {
                    sections.add(section);
                }
            }
            DetailDoc.Section recent = optionalSection(node, path, "recentChanges", RECENT_CHANGES_TITLE);
            DetailDoc.Section notes = optionalSection(node, path, "notes", NOTES_TITLE);
            return new Detail(overview, sections, recent, notes);
        }

        private static DetailDoc.@Nullable Section optionalSection(
                JsonNode parent, String path, String field, String title) {
            JsonNode node = parent.get(field);
            if (node != null && node.isNull()) {
                return null;
            }
            return section(node, path + "." + field, title, false);
        }

        private static DetailDoc.@Nullable Section section(JsonNode node, String path, String title, boolean withFlow) {
            requireObject(node, path);
            List<String> paragraphs = paragraphs(node.get("paragraphs"), path + ".paragraphs");
            List<DetailDoc.FlowStep> flow = withFlow ? flow(node.get("flow"), path + ".flow") : null;
            if (paragraphs.isEmpty() && flow == null) {
                return null;
            }
            return new DetailDoc.Section(title, paragraphs, flow);
        }

        private static List<String> paragraphs(JsonNode node, String path) {
            if (node == null || !node.isArray()) {
                throw new DetailFormatException(path);
            }
            List<String> paragraphs = new ArrayList<>();
            for (JsonNode p : node) {
                if (!p.isString()) {
                    throw new DetailFormatException(path);
                }
                for (String piece : BLANK_LINE.split(p.asString().strip(), -1)) {
                    String paragraph = LINE_BREAK.matcher(piece.strip()).replaceAll(" ");
                    if (!paragraph.isEmpty()) {
                        paragraphs.add(paragraph);
                    }
                }
            }
            return paragraphs;
        }

        private static @Nullable List<DetailDoc.FlowStep> flow(JsonNode node, String path) {
            if (node == null || !(node.isArray() || node.isNull())) {
                throw new DetailFormatException(path);
            }
            List<DetailDoc.FlowStep> steps = new ArrayList<>();
            for (int i = 0; i < node.size(); i++) {
                String stepPath = path + "[" + i + "]";
                JsonNode step = node.get(i);
                requireObject(step, stepPath);
                String name = requireString(step, stepPath, "name").strip();
                String description =
                        requireString(step, stepPath, "description").strip();
                if (!name.isEmpty() || !description.isEmpty()) {
                    steps.add(new DetailDoc.FlowStep(name, description));
                }
            }
            return steps.isEmpty() ? null : steps;
        }

        private static String requireString(JsonNode parent, String path, String field) {
            JsonNode node = parent.get(field);
            if (node == null || !node.isString()) {
                throw new DetailFormatException(path + "." + field);
            }
            return node.asString();
        }

        private static void requireObject(JsonNode node, String path) {
            if (node == null || !node.isObject()) {
                throw new DetailFormatException(path);
            }
        }
    }

    private static final class DetailFormatException extends RuntimeException {
        private static final long serialVersionUID = 1L;

        DetailFormatException(String path) {
            super(path, null, false, false);
        }
    }

    static String toJsonArray(List<String> values) {
        return JSON.writeValueAsString(values);
    }

    static @Nullable String string(JsonNode root, String field) {
        JsonNode node = root.get(field);
        return node != null && node.isString() ? node.asString() : null;
    }
}
