package com.gitjoop.batch.analyze;

import com.gitjoop.core.intro.DetailDoc;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.function.BiFunction;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JsonNode;

public record DetailOutput(
        DetailDoc.Section overview,
        List<DetailDoc.Section> sections,
        DetailDoc.Section extras,
        DetailDoc.Section recentChanges,
        DetailDoc.Section who,
        DetailDoc.Section notes) {

    static final String OVERVIEW_TITLE = "어떤 프로젝트인가요";
    static final String EXTRAS_TITLE = "이런 것도 돼요";
    static final String RECENT_CHANGES_TITLE = "최근에 바뀐 점";
    static final String WHO_TITLE = "누구에게 맞나요";
    static final String NOTES_TITLE = "알아 둘 점";
    static final String UNTITLED_SECTION = "더 알아보기";

    private static final Pattern FENCE_START = Pattern.compile("\\s*```[^`]*");
    private static final Pattern FENCE_END = Pattern.compile("\\s*```\\s*");

    private static final Comparator<DetailDoc.Release> NEWEST_FIRST =
            Comparator.comparing(DetailDoc.Release::date, Comparator.nullsLast(Comparator.reverseOrder()));

    public DetailOutput {
        sections = List.copyOf(sections);
    }

    public DetailDoc toDoc(boolean hasChanges) {
        List<DetailDoc.Section> all = new ArrayList<>();
        all.add(overview);
        all.addAll(sections);
        all.add(extras);
        if (hasChanges) {
            all.add(recentChanges);
        }
        all.add(who);
        all.add(notes);
        return new DetailDoc(
                DetailDoc.BLOCKS, all.stream().filter(DetailOutput::hasContent).toList());
    }

    boolean describesFeatures() {
        return sections.stream().anyMatch(DetailOutput::hasContent);
    }

    private static boolean hasContent(DetailDoc.Section section) {
        return !section.blocks().isEmpty();
    }

    static DetailOutput read(@Nullable JsonNode node) {
        String path = "detail";
        JsonNode detail = object(node, path);
        DetailDoc.Section overview =
                new DetailDoc.Section(OVERVIEW_TITLE, paragraphs(strings(detail, path, "overview")));
        if (overview.blocks().isEmpty()) {
            throw new FormatException(path + ".overview");
        }
        return new DetailOutput(
                overview,
                list(detail, path, "sections", DetailOutput::section),
                new DetailDoc.Section(EXTRAS_TITLE, items(strings(detail, path, "extras"))),
                new DetailDoc.Section(
                        RECENT_CHANGES_TITLE, newestFirst(list(detail, path, "recentChanges", DetailOutput::release))),
                new DetailDoc.Section(WHO_TITLE, paragraphs(strings(detail, path, "who"))),
                new DetailDoc.Section(NOTES_TITLE, items(strings(detail, path, "notes"))));
    }

    private static DetailDoc.Section section(JsonNode node, String path) {
        String title = oneLine(string(node, path, "title"));
        List<DetailDoc.Block> blocks = list(node, path, "blocks", DetailOutput::block).stream()
                .flatMap(List::stream)
                .toList();
        return new DetailDoc.Section(title.isEmpty() ? UNTITLED_SECTION : title, blocks);
    }

    private static List<DetailDoc.Block> block(JsonNode node, String path) {
        return switch (string(node, path, "type").toLowerCase(Locale.ROOT)) {
            case "paragraph" -> paragraphs(List.of(string(node, path, "text")));
            case "list" -> items(strings(node, path, "items"));
            case "flow" -> {
                List<DetailDoc.FlowStep> steps = list(node, path, "steps", DetailOutput::step).stream()
                        .filter(step ->
                                !step.name().isEmpty() || !step.description().isEmpty())
                        .toList();
                yield steps.isEmpty() ? List.of() : List.of(new DetailDoc.Flow(steps));
            }
            case "columns" -> {
                boolean linked = linked(string(node, path, "style"), path);
                String caption = oneLineOrNull(string(node, path, "caption"));
                List<DetailDoc.Column> columns = list(node, path, "columns", DetailOutput::column).stream()
                        .filter(column ->
                                !column.name().isEmpty() || !column.lines().isEmpty())
                        .toList();
                String result = oneLineOrNull(string(node, path, "result"));
                yield columns.isEmpty() ? List.of() : List.of(new DetailDoc.Columns(linked, caption, columns, result));
            }
            case "code" -> {
                String code = code(string(node, path, "text"));
                yield code.isEmpty() ? List.of() : List.of(new DetailDoc.Code(code));
            }
            default -> throw new FormatException(path + ".type");
        };
    }

    private static DetailDoc.FlowStep step(JsonNode node, String path) {
        return new DetailDoc.FlowStep(oneLine(string(node, path, "name")), oneLine(string(node, path, "description")));
    }

    private static boolean linked(String style, String path) {
        return switch (style.toLowerCase(Locale.ROOT)) {
            case "link" -> true;
            case "compare" -> false;
            default -> throw new FormatException(path + ".style");
        };
    }

    private static DetailDoc.Column column(JsonNode node, String path) {
        return new DetailDoc.Column(oneLine(string(node, path, "name")), oneLines(strings(node, path, "lines")));
    }

    private static List<DetailDoc.Block> newestFirst(List<DetailDoc.Release> releases) {
        return releases.stream()
                .filter(release -> !release.items().isEmpty())
                .sorted(NEWEST_FIRST)
                .<DetailDoc.Block>map(release -> release)
                .toList();
    }

    private static DetailDoc.Release release(JsonNode node, String path) {
        String version = oneLineOrNull(string(node, path, "version"));
        LocalDate date = date(string(node, path, "date"));
        return new DetailDoc.Release(version, date, oneLines(strings(node, path, "items")));
    }

    private static @Nullable LocalDate date(String text) {
        try {
            return LocalDate.parse(text.strip());
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    private static List<DetailDoc.Block> items(List<String> texts) {
        List<String> items = oneLines(texts);
        return items.isEmpty() ? List.of() : List.of(new DetailDoc.Items(items));
    }

    private static List<DetailDoc.Block> paragraphs(List<String> texts) {
        List<DetailDoc.Block> paragraphs = new ArrayList<>();
        for (String text : texts) {
            List<String> lines = new ArrayList<>();
            for (String line : text.lines().map(String::strip).toList()) {
                if (line.isEmpty()) {
                    addParagraph(paragraphs, lines);
                    lines.clear();
                } else {
                    lines.add(line);
                }
            }
            addParagraph(paragraphs, lines);
        }
        return paragraphs;
    }

    private static void addParagraph(List<DetailDoc.Block> paragraphs, List<String> lines) {
        if (!lines.isEmpty()) {
            paragraphs.add(new DetailDoc.Paragraph(String.join(" ", lines)));
        }
    }

    private static String code(String text) {
        List<String> lines = withoutBlankEnds(text.lines().toList());
        if (lines.size() > 1
                && FENCE_START.matcher(lines.getFirst()).matches()
                && FENCE_END.matcher(lines.getLast()).matches()) {
            lines = withoutBlankEnds(lines.subList(1, lines.size() - 1));
        }
        return String.join("\n", lines);
    }

    private static List<String> withoutBlankEnds(List<String> lines) {
        int from = 0;
        int to = lines.size();
        while (from < to && lines.get(from).isBlank()) {
            from++;
        }
        while (to > from && lines.get(to - 1).isBlank()) {
            to--;
        }
        return lines.subList(from, to);
    }

    private static List<String> oneLines(List<String> texts) {
        return texts.stream()
                .map(DetailOutput::oneLine)
                .filter(text -> !text.isEmpty())
                .toList();
    }

    private static @Nullable String oneLineOrNull(String text) {
        String line = oneLine(text);
        return line.isEmpty() ? null : line;
    }

    private static String oneLine(String text) {
        return text.lines().map(String::strip).filter(line -> !line.isEmpty()).collect(Collectors.joining(" "));
    }

    private static List<String> strings(JsonNode parent, String path, String field) {
        String fieldPath = path + "." + field;
        List<String> texts = new ArrayList<>();
        for (JsonNode item : array(parent, fieldPath, field)) {
            if (!item.isString()) {
                throw new FormatException(fieldPath);
            }
            texts.add(item.asString());
        }
        return texts;
    }

    private static <T> List<T> list(
            JsonNode parent, String path, String field, BiFunction<JsonNode, String, T> reader) {
        String fieldPath = path + "." + field;
        JsonNode array = array(parent, fieldPath, field);
        List<T> values = new ArrayList<>();
        for (int i = 0; i < array.size(); i++) {
            String itemPath = fieldPath + "[" + i + "]";
            values.add(reader.apply(object(array.get(i), itemPath), itemPath));
        }
        return values;
    }

    private static JsonNode array(JsonNode parent, String fieldPath, String field) {
        JsonNode node = parent.get(field);
        if (node == null || !node.isArray()) {
            throw new FormatException(fieldPath);
        }
        return node;
    }

    private static String string(JsonNode parent, String path, String field) {
        JsonNode node = parent.get(field);
        if (node == null || !node.isString()) {
            throw new FormatException(path + "." + field);
        }
        return node.asString();
    }

    private static JsonNode object(@Nullable JsonNode node, String path) {
        if (node == null || !node.isObject()) {
            throw new FormatException(path);
        }
        return node;
    }

    static final class FormatException extends RuntimeException {
        private static final long serialVersionUID = 1L;

        FormatException(String path) {
            super(path, null, false, false);
        }
    }
}
