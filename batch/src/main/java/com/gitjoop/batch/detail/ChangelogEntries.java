package com.gitjoop.batch.detail;

import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

public final class ChangelogEntries {

    static final int MAX_HEADING_CHARS = 1_000;
    static final int MAX_VERSION_CHARS = 50;

    private static final int BARE_LINE_LEVEL = 2;
    private static final int MAX_HEADING_INDENT = 3;

    private static final String MONTH = "(jan(?:uary)?|feb(?:ruary)?|mar(?:ch)?|apr(?:il)?|may|june?|july?|aug(?:ust)?"
            + "|sep(?:t(?:ember)?)?|oct(?:ober)?|nov(?:ember)?|dec(?:ember)?)";
    private static final String MONTHS = "janfebmaraprmayjunjulaugsepoctnovdec";
    private static final String ORDINAL = "(?:st|nd|rd|th)?";

    private static final Pattern NUMERIC_DATE =
            Pattern.compile("(?<![0-9A-Za-z.])(?<y>\\d{4})(?<sep>[-/])(?<m>\\d{1,2})\\k<sep>(?<d>\\d{1,2})(?!\\d)");
    private static final Pattern EAST_ASIAN_DATE = Pattern.compile(
            "(?<!\\d)(?<y>\\d{4})\\s{0,3}[年년]\\s{0,3}(?<m>\\d{1,2})\\s{0,3}[月월]\\s{0,3}(?<d>\\d{1,2})\\s{0,3}[日일]");
    private static final Pattern MONTH_FIRST_DATE = Pattern.compile(
            "(?<![A-Za-z])(?<m>" + MONTH + ")\\.?\\s{1,3}(?<d>\\d{1,2})" + ORDINAL
                    + "(?:,\\s{0,3}|\\s{1,3})(?<y>\\d{4})(?!\\d)",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern DAY_FIRST_DATE = Pattern.compile(
            "(?<![0-9A-Za-z.])(?<d>\\d{1,2})" + ORDINAL + "\\s{1,3}(?<m>" + MONTH
                    + ")\\.?,?\\s{1,3}(?<y>\\d{4})(?!\\d)",
            Pattern.CASE_INSENSITIVE);
    private static final List<Pattern> DATES = List.of(NUMERIC_DATE, EAST_ASIAN_DATE, MONTH_FIRST_DATE, DAY_FIRST_DATE);

    private static final String VERSION_CORE = "[vV]?+\\d++(?:\\.\\d++)++(?:[._+-]?[0-9A-Za-z]++)*+";
    private static final Pattern VERSION = Pattern.compile("(?<![0-9A-Za-z])(?<!\\d\\.)" + VERSION_CORE);
    private static final String VERSION_PREFIX =
            "[\\s\\[(*_`\\\\]*+(?:(?:version|release)[\\s:-]++)?+(?:@?[\\w./-]++@)?+";
    private static final Pattern VERSION_TITLE = Pattern.compile(
            VERSION_PREFIX + "(?:unreleased\\b|v\\.?\\d|\\d++\\.\\d|\\d++[^\\p{L}\\p{N}]*+$)",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern VERSION_ONLY =
            Pattern.compile(VERSION_PREFIX + VERSION_CORE + "[^\\p{L}\\p{N}]*+", Pattern.CASE_INSENSITIVE);

    private static final Pattern MARKED_HEADING = Pattern.compile(" {0,3}(#{1,6}|={1,6})\\s++(\\S.*)");
    private static final Pattern UNDERLINE = Pattern.compile("(?:={3,}|-{3,}|~{3,})\\s*+");
    private static final Pattern NOT_A_PARAGRAPH = Pattern.compile("\\s*+(?:[-*+]\\s|\\d++[.)]\\s|[>|<]).*");
    private static final Pattern FENCE = Pattern.compile("\\s*+(`{3,}+|~{3,}+)(.*)");
    private static final Pattern WORD_BREAK = Pattern.compile("[^\\p{L}\\p{N}]+");
    private static final Set<String> DATE_LINE_WORDS =
            Set.of("released", "release", "date", "published", "on", "날짜", "출시일", "배포일");

    private final List<String> lines;
    private final List<Entry> entries = new ArrayList<>();
    private @Nullable Open open;
    private @Nullable String fence;

    private ChangelogEntries(String changelog) {
        this.lines = changelog.lines().toList();
    }

    public static List<Entry> recent(@Nullable String changelog, LocalDate runDate, int maxAgeDays) {
        if (changelog == null) {
            return List.of();
        }
        return new ChangelogEntries(changelog)
                .read().stream()
                        .filter(entry -> {
                            long age = ChronoUnit.DAYS.between(entry.date(), runDate);
                            return age >= 0 && age <= maxAgeDays;
                        })
                        .filter(entry -> entry.body().codePoints().anyMatch(Character::isLetterOrDigit))
                        .toList();
    }

    private List<Entry> read() {
        int i = 0;
        while (i < lines.size()) {
            i = fence == null ? readLine(i) : readFenced(i);
        }
        close();
        return entries;
    }

    private int readFenced(int i) {
        String line = lines.get(i);
        String marker = line.strip();
        if (fence != null && marker.startsWith(fence) && marker.chars().allMatch(c -> c == marker.charAt(0))) {
            fence = null;
        }
        keep(i, i + 1);
        return i + 1;
    }

    private int readLine(int i) {
        Heading heading = headingAt(i);
        if (heading == null) {
            fence = fenceOpenedBy(lines.get(i));
            keep(i, i + 1);
            return i + 1;
        }
        int next = i + heading.lineCount();
        boolean version = VERSION_TITLE.matcher(heading.title()).lookingAt();
        FoundDate found = findDate(heading.title());
        LocalDate date = found == null ? null : found.date();
        if (date == null && version) {
            int candidate = firstNotBlank(next);
            date = candidate < lines.size() ? dateOnly(lines.get(candidate)) : null;
            next = date == null ? next : candidate + 1;
        }
        if (date != null) {
            close();
            open = new Open(heading.level(), versionName(heading.title(), found), date, new ArrayList<>());
        } else if (open != null && (heading.level() < open.level() || (version && heading.level() == open.level()))) {
            close();
        } else {
            keep(i, next);
        }
        return next;
    }

    private void keep(int from, int to) {
        if (open != null) {
            open.body().addAll(lines.subList(from, to));
        }
    }

    private void close() {
        if (open != null) {
            int first = 0;
            while (first < open.body().size() && open.body().get(first).isBlank()) {
                first++;
            }
            String body =
                    String.join("\n", open.body().subList(first, open.body().size()));
            entries.add(new Entry(open.version(), open.date(), body.stripTrailing()));
            open = null;
        }
    }

    private int firstNotBlank(int from) {
        int i = from;
        while (i < lines.size() && lines.get(i).isBlank()) {
            i++;
        }
        return i;
    }

    private @Nullable Heading headingAt(int i) {
        String line = lines.get(i);
        if (line.length() > MAX_HEADING_CHARS || line.isBlank()) {
            return null;
        }
        Matcher marked = MARKED_HEADING.matcher(line);
        if (marked.matches()) {
            return new Heading(
                    withoutLinkTargets(marked.group(2)), marked.group(1).length(), 1);
        }
        if (indent(line) > MAX_HEADING_INDENT || NOT_A_PARAGRAPH.matcher(line).matches()) {
            return null;
        }
        String title = withoutLinkTargets(line);
        if (isUnderlined(i, title)) {
            return new Heading(title, underlineLevel(lines.get(i + 1).charAt(0)), 2);
        }
        FoundDate found = findDate(title);
        return found != null && VERSION_ONLY.matcher(found.removedFrom(title)).matches()
                ? new Heading(title, BARE_LINE_LEVEL, 1)
                : null;
    }

    private boolean isUnderlined(int i, String title) {
        if (i + 1 >= lines.size() || isUnderline(lines.get(i))) {
            return false;
        }
        String underline = lines.get(i + 1);
        if (!isUnderline(underline)) {
            return false;
        }
        boolean coversTitle = underline.strip().length() >= lines.get(i).strip().length();
        if (underline.charAt(0) == '~' && !coversTitle) {
            return false;
        }
        if (i == 0 || VERSION_TITLE.matcher(title).lookingAt()) {
            return true;
        }
        String above = lines.get(i - 1);
        return above.isBlank() || (coversTitle && above.strip().equals(underline.strip()));
    }

    private static boolean isUnderline(String line) {
        return UNDERLINE.matcher(line).matches();
    }

    private static int underlineLevel(char mark) {
        return switch (mark) {
            case '=' -> 1;
            case '-' -> 2;
            default -> 3;
        };
    }

    private static int indent(String line) {
        int i = 0;
        while (i < line.length() && Character.isWhitespace(line.charAt(i))) {
            i++;
        }
        return i;
    }

    private static @Nullable String fenceOpenedBy(String line) {
        Matcher m = FENCE.matcher(line);
        if (!m.matches() || (m.group(1).charAt(0) == '`' && m.group(2).indexOf('`') >= 0)) {
            return null;
        }
        return m.group(1);
    }

    private static @Nullable LocalDate dateOnly(String line) {
        if (line.length() > MAX_HEADING_CHARS) {
            return null;
        }
        String text = withoutLinkTargets(line);
        FoundDate found = findDate(text);
        if (found == null) {
            return null;
        }
        boolean nothingElse = WORD_BREAK
                .splitAsStream(found.removedFrom(text).toLowerCase(Locale.ROOT))
                .filter(word -> !word.isEmpty())
                .allMatch(DATE_LINE_WORDS::contains);
        return nothingElse ? found.date() : null;
    }

    private static @Nullable FoundDate findDate(String text) {
        FoundDate first = null;
        for (Pattern pattern : DATES) {
            FoundDate found = findDate(pattern, text);
            if (found != null && (first == null || found.start() < first.start())) {
                first = found;
            }
        }
        return first;
    }

    private static @Nullable FoundDate findDate(Pattern pattern, String text) {
        Matcher m = pattern.matcher(text);
        while (m.find()) {
            LocalDate date =
                    calendarDate(Integer.parseInt(m.group("y")), month(m.group("m")), Integer.parseInt(m.group("d")));
            if (date != null) {
                return new FoundDate(date, m.start(), m.end());
            }
        }
        return null;
    }

    private static @Nullable LocalDate calendarDate(int year, int month, int day) {
        try {
            return LocalDate.of(year, month, day);
        } catch (DateTimeException notInCalendar) {
            return null;
        }
    }

    private static int month(String text) {
        return Character.isDigit(text.charAt(0))
                ? Integer.parseInt(text)
                : MONTHS.indexOf(text.substring(0, 3).toLowerCase(Locale.ROOT)) / 3 + 1;
    }

    private static @Nullable String versionName(String title, @Nullable FoundDate inTitle) {
        Matcher m = VERSION.matcher(inTitle == null ? title : inTitle.removedFrom(title));
        return m.find() && m.group().length() <= MAX_VERSION_CHARS ? m.group() : null;
    }

    private static String withoutLinkTargets(String text) {
        StringBuilder sb = new StringBuilder();
        int from = 0;
        int target = text.indexOf("](");
        while (target >= 0) {
            int end = closingParenthesis(text, target + 1);
            if (end < 0) {
                break;
            }
            sb.append(text, from, target + 1);
            from = end + 1;
            target = text.indexOf("](", from);
        }
        return sb.append(text, from, text.length()).toString();
    }

    private static int closingParenthesis(String text, int opening) {
        int depth = 0;
        for (int i = opening; i < text.length(); i++) {
            if (text.charAt(i) == '(') {
                depth++;
            } else if (text.charAt(i) == ')' && --depth == 0) {
                return i;
            }
        }
        return -1;
    }

    public record Entry(@Nullable String version, LocalDate date, String body) {}

    private record Heading(String title, int level, int lineCount) {}

    private record Open(int level, @Nullable String version, LocalDate date, List<String> body) {}

    private record FoundDate(LocalDate date, int start, int end) {
        String removedFrom(String text) {
            return text.substring(0, start) + " " + text.substring(end);
        }
    }
}
