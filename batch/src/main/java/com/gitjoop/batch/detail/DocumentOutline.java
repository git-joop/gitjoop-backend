package com.gitjoop.batch.detail;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jsoup.parser.Parser;
import org.jspecify.annotations.Nullable;

record DocumentOutline(List<Section> sections, List<Span> hidden) {

    static final int NO_HEADING_LEVEL = 0;
    static final int SUMMARY_LEVEL = 7;
    static final int MAX_TAG_HEADING_CHARS = 1_500;

    record Section(int start, int bodyStart, int end, int level, String title) {}

    record Span(int start, int end) {}

    static DocumentOutline of(String text) {
        return new Reader(text).read();
    }

    private record Line(int start, int first, int end, int next, char run) {

        boolean isBlank() {
            return first == end;
        }

        int length() {
            return end - first;
        }
    }

    private record Fence(char symbol, int length) {}

    private record Tag(int start, int end, String name, boolean closing) {}

    private enum MarkKind {
        HEADING,
        UNDERLINED,
        OVERLINED,
        DETAILS_END
    }

    private record Mark(MarkKind kind, int start, int end, int level, String title) {}

    private record Heading(int level, String title) {}

    private static final class Reader {

        private static final int MIN_RUN = 3;
        private static final int MAX_INDENT = 3;
        private static final int MAX_SYMBOL_LEVEL = 6;
        private static final int NONE = Integer.MAX_VALUE;
        private static final String COMMENT_START = "<!--";
        private static final String COMMENT_END = "-->";
        private static final String REPLACEMENT_CHARACTER = "\ufffd";
        private static final char NO_BREAK_SPACE = '\u00a0';
        private static final String UNDERLINES = "=-~^\"#*+";

        private static final Pattern LIST_MARKER = Pattern.compile("(?:[-*+]|\\d{1,9}[.)])[ \\t]+");
        private static final Pattern TAG =
                Pattern.compile("(?i)<(/?)(h[1-6]|summary|details)(?![a-z0-9-])[^<>]{0,1000}+>");
        private static final Pattern IMAGE = Pattern.compile("!\\[[^\\[\\]]*+](?:\\([^()]*+\\)|\\[[^\\[\\]]*+])");
        private static final Pattern LINK = Pattern.compile("\\[([^\\[\\]]*+)](?:\\([^()]*+\\)|\\[[^\\[\\]]*+])");
        private static final Pattern ANY_TAG = Pattern.compile("</?[a-zA-Z!][^<>]*+>");
        private static final Pattern DECORATION =
                Pattern.compile("\\{#[^{}\\s]*+}|[*`~]++|(?<![\\p{L}\\p{N}_])_++|(?<!_)_++(?![\\p{L}\\p{N}])");
        private static final Pattern CHARACTER_REFERENCE =
                Pattern.compile("&(?:#(?:[0-9]{1,7}|[xX][0-9a-fA-F]{1,6})|[a-zA-Z][a-zA-Z0-9]{1,31});");
        private static final Pattern SPACES = Pattern.compile("\\s++");

        private final String text;
        private final List<Line> lines;
        private final BitSet visible = new BitSet();
        private final List<Span> hidden = new ArrayList<>();
        private final List<Mark> marks = new ArrayList<>();
        private int hiddenEnd;
        private int commentStart = -1;
        private int commentEnd = -1;
        private int lastUnderline = -1;

        Reader(String text) {
            this.text = text;
            this.lines = lines(text);
        }

        DocumentOutline read() {
            readLines();
            readTags();
            marks.sort(Comparator.comparingInt(Mark::start));
            return new DocumentOutline(sections(), List.copyOf(hidden));
        }

        private static List<Line> lines(String text) {
            List<Line> lines = new ArrayList<>();
            int start = 0;
            while (start < text.length()) {
                int newline = text.indexOf('\n', start);
                int next = newline < 0 ? text.length() : newline + 1;
                int end = newline < 0 ? next : newline;
                int first = start;
                while (first < end && Character.isWhitespace(text.charAt(first))) {
                    first++;
                }
                while (end > first && Character.isWhitespace(text.charAt(end - 1))) {
                    end--;
                }
                lines.add(new Line(start, first, end, next, run(text, first, end)));
                start = next;
            }
            return lines;
        }

        private static char run(String text, int first, int end) {
            if (end - first < MIN_RUN) {
                return 0;
            }
            char symbol = text.charAt(first);
            return symbols(text, first, end) == end - first ? symbol : 0;
        }

        private static int symbols(String text, int first, int end) {
            int i = first;
            while (i < end && text.charAt(i) == text.charAt(first)) {
                i++;
            }
            return i - first;
        }

        private void readLines() {
            int[] backticks = longestRunFrom('`');
            int[] tildes = longestRunFrom('~');
            int i = 0;
            while (i < lines.size()) {
                Line line = lines.get(i);
                if (line.start() >= hiddenEnd) {
                    Fence fence = fence(i);
                    if (fence != null && (fence.symbol() == '`' ? backticks : tildes)[i + 1] >= fence.length()) {
                        int close = closingLine(i + 1, fence);
                        hide(line.start(), lines.get(close).next());
                        i = close + 1;
                        continue;
                    }
                    visible.set(i);
                    readHeading(i);
                }
                hideComments(line);
                i++;
            }
        }

        private int[] longestRunFrom(char symbol) {
            int[] longest = new int[lines.size() + 1];
            for (int i = lines.size() - 1; i >= 0; i--) {
                Line line = lines.get(i);
                longest[i] = Math.max(longest[i + 1], line.run() == symbol ? line.length() : 0);
            }
            return longest;
        }

        private @Nullable Fence fence(int i) {
            Line line = lines.get(i);
            Matcher marker = LIST_MARKER.matcher(text).region(line.first(), line.end());
            int first = marker.lookingAt() ? marker.end() : line.first();
            if (first == line.end()) {
                return null;
            }
            char symbol = text.charAt(first);
            int length = symbols(text, first, line.end());
            if ((symbol != '`' && symbol != '~') || length < MIN_RUN) {
                return null;
            }
            boolean inlineCode =
                    symbol == '`' && text.substring(first + length, line.end()).indexOf('`') >= 0;
            boolean titleLine = line.run() == '~' && length > MIN_RUN && (isUnderline(i) || isOverline(i));
            return inlineCode || titleLine ? null : new Fence(symbol, length);
        }

        private int closingLine(int from, Fence fence) {
            int i = from;
            while (lines.get(i).run() != fence.symbol() || lines.get(i).length() < fence.length()) {
                i++;
            }
            return i;
        }

        private void hide(int start, int end) {
            hidden.add(new Span(start, end));
            hiddenEnd = end;
        }

        private void hideComments(Line line) {
            int from = Math.max(line.start(), hiddenEnd);
            while (nextCommentStart(from) < line.end()) {
                int end = nextCommentEnd(commentStart + COMMENT_START.length());
                if (end == NONE) {
                    return;
                }
                hide(commentStart, end + COMMENT_END.length());
                from = hiddenEnd;
            }
        }

        private int nextCommentStart(int from) {
            if (commentStart < from) {
                commentStart = indexOf(COMMENT_START, from);
            }
            return commentStart;
        }

        private int nextCommentEnd(int from) {
            if (commentEnd < from) {
                commentEnd = indexOf(COMMENT_END, from);
            }
            return commentEnd;
        }

        private int indexOf(String target, int from) {
            int found = text.indexOf(target, from);
            return found < 0 ? NONE : found;
        }

        private void readHeading(int i) {
            Line line = lines.get(i);
            int level = symbolLevel(line);
            if (level > 0) {
                String title = withoutClosingSymbols(line.first() + level, line.end(), text.charAt(line.first()));
                marks.add(new Mark(MarkKind.HEADING, line.start(), line.next(), level, title));
            } else if (isUnderline(i)) {
                Line title = lines.get(i - 1);
                boolean overlined = i >= 2 && lastUnderline != i - 2 && isSameRun(i - 2, i);
                marks.add(new Mark(
                        overlined ? MarkKind.OVERLINED : MarkKind.UNDERLINED,
                        overlined ? lines.get(i - 2).start() : title.start(),
                        line.next(),
                        line.run(),
                        text.substring(title.first(), title.end())));
                lastUnderline = i;
            }
        }

        private int symbolLevel(Line line) {
            if (line.isBlank() || isIndentedCode(line)) {
                return 0;
            }
            char symbol = text.charAt(line.first());
            int count = symbols(text, line.first(), line.end());
            int after = line.first() + count;
            boolean spaced = after < line.end() && Character.isWhitespace(text.charAt(after));
            if (!spaced || count > MAX_SYMBOL_LEVEL) {
                return 0;
            }
            boolean asciiDoc = symbol == '=' && count >= 2 && hasLetter(after, line.end());
            return symbol == '#' || asciiDoc ? count : 0;
        }

        private String withoutClosingSymbols(int from, int to, char symbol) {
            int end = to;
            while (end > from && text.charAt(end - 1) == symbol) {
                end--;
            }
            boolean closing = end == from || Character.isWhitespace(text.charAt(end - 1));
            return text.substring(from, closing ? end : to);
        }

        private boolean isUnderline(int i) {
            Line line = lines.get(i);
            if (i == 0 || line.run() == 0 || UNDERLINES.indexOf(line.run()) < 0 || !visible.get(i - 1)) {
                return false;
            }
            return isTitleOver(lines.get(i - 1), line)
                    && (i == 1 || lines.get(i - 2).isBlank() || isSameRun(i - 2, i));
        }

        private boolean isOverline(int i) {
            return i + 2 < lines.size() && isSameRun(i, i + 2) && isTitleOver(lines.get(i + 1), lines.get(i + 2));
        }

        private boolean isSameRun(int a, int b) {
            return lines.get(a).run() == lines.get(b).run()
                    && lines.get(a).length() == lines.get(b).length();
        }

        private boolean isTitleOver(Line title, Line underline) {
            if (title.isBlank() || isIndentedCode(title) || symbolLevel(title) > 0) {
                return false;
            }
            boolean longEnough =
                    underline.run() == '=' || underline.run() == '-' || underline.length() >= title.length();
            boolean block = "|<>".indexOf(text.charAt(title.first())) >= 0
                    || text.charAt(title.end() - 1) == '|'
                    || LIST_MARKER
                            .matcher(text)
                            .region(title.first(), title.end())
                            .lookingAt();
            return longEnough && !block && hasLetter(title.first(), title.end());
        }

        private boolean isIndentedCode(Line line) {
            return line.first() - line.start() > MAX_INDENT
                    || text.substring(line.start(), line.first()).indexOf('\t') >= 0;
        }

        private boolean hasLetter(int from, int to) {
            return text.substring(from, to).codePoints().anyMatch(Character::isLetterOrDigit);
        }

        private void readTags() {
            List<Tag> tags = visibleTags();
            Map<Boolean, Tag> nextByHeading = new HashMap<>();
            for (Tag tag : tags.reversed()) {
                if (tag.name().equals("details")) {
                    if (tag.closing()) {
                        marks.add(new Mark(MarkKind.DETAILS_END, tag.start(), tag.end(), NO_HEADING_LEVEL, ""));
                    }
                    continue;
                }
                boolean summary = tag.name().equals("summary");
                Tag next = nextByHeading.put(!summary, tag);
                if (!tag.closing()
                        && next != null
                        && next.closing()
                        && next.name().equals(tag.name())
                        && next.end() - tag.start() <= MAX_TAG_HEADING_CHARS) {
                    int level = summary ? SUMMARY_LEVEL : tag.name().charAt(1) - '0';
                    marks.add(new Mark(
                            MarkKind.HEADING, tag.start(), next.end(), level, text.substring(tag.end(), next.start())));
                }
            }
        }

        private List<Tag> visibleTags() {
            List<Tag> tags = new ArrayList<>();
            Matcher matcher = TAG.matcher(text);
            int span = 0;
            while (matcher.find()) {
                while (span < hidden.size() && hidden.get(span).end() <= matcher.start()) {
                    span++;
                }
                if (span == hidden.size() || matcher.start() < hidden.get(span).start()) {
                    tags.add(new Tag(
                            matcher.start(),
                            matcher.end(),
                            matcher.group(2).toLowerCase(Locale.ROOT),
                            !matcher.group(1).isEmpty()));
                }
            }
            return tags;
        }

        private List<Section> sections() {
            List<Section> sections = new ArrayList<>();
            Map<List<Object>, Integer> underlineLevels = new HashMap<>();
            Deque<Heading> summaries = new ArrayDeque<>();
            Heading outer = new Heading(NO_HEADING_LEVEL, "");
            Heading current = outer;
            int start = 0;
            int bodyStart = 0;
            for (Mark mark : marks) {
                if (mark.start() < bodyStart || (mark.kind() == MarkKind.DETAILS_END && summaries.isEmpty())) {
                    continue;
                }
                boolean detailsEnd = mark.kind() == MarkKind.DETAILS_END;
                int sectionEnd = detailsEnd ? mark.end() : mark.start();
                addSection(sections, start, bodyStart, sectionEnd, current);
                if (detailsEnd) {
                    summaries.pop();
                    current = summaries.isEmpty() ? outer : summaries.peek();
                } else {
                    int level = mark.kind() == MarkKind.HEADING
                            ? mark.level()
                            : underlineLevels.computeIfAbsent(
                                    List.of(mark.kind(), mark.level()), style -> underlineLevels.size() + 1);
                    current = new Heading(level, plain(mark.title()));
                    if (level == SUMMARY_LEVEL && mark.kind() == MarkKind.HEADING) {
                        summaries.push(current);
                    } else {
                        summaries.clear();
                        outer = current;
                    }
                }
                start = sectionEnd;
                bodyStart = mark.end();
            }
            addSection(sections, start, bodyStart, text.length(), current);
            return List.copyOf(sections);
        }

        private static void addSection(List<Section> sections, int start, int bodyStart, int end, Heading heading) {
            if (start < end) {
                sections.add(new Section(start, bodyStart, end, heading.level(), heading.title()));
            }
        }

        private static String plain(String title) {
            String plain = IMAGE.matcher(title).replaceAll(" ");
            plain = LINK.matcher(plain).replaceAll("$1");
            plain = ANY_TAG.matcher(plain).replaceAll(" ");
            plain = DECORATION.matcher(plain).replaceAll("");
            plain = CHARACTER_REFERENCE
                    .matcher(plain)
                    .replaceAll(found -> Matcher.quoteReplacement(character(found.group())))
                    .replace(NO_BREAK_SPACE, ' ');
            return SPACES.matcher(plain).replaceAll(" ").strip();
        }

        private static String character(String reference) {
            String character = Parser.unescapeEntities(reference, true);
            int first = character.codePointAt(0);
            boolean invalid = first == 0 || Character.getType(first) == Character.SURROGATE;
            return invalid ? REPLACEMENT_CHARACTER : character;
        }
    }
}
