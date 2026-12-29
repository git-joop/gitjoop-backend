package com.gitjoop.core.archive;

import com.gitjoop.core.view.HighlightSpan;
import com.gitjoop.core.view.HitView;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

final class ArchiveSearch {

    static final int MAX_QUERY_LENGTH = 50;
    static final int MAX_TERMS = 5;
    static final int BEFORE = 20;
    static final int AFTER = 70;
    static final String ELLIPSIS = "…";
    static final String JOIN = " · ";

    private static final Pattern SPACES = Pattern.compile("\\s+", Pattern.UNICODE_CHARACTER_CLASS);

    private final String query;
    private final List<String> terms;

    private ArchiveSearch(String query, List<String> terms) {
        this.query = query;
        this.terms = terms;
    }

    static ArchiveSearch of(@Nullable String raw) {
        String query = raw == null ? "" : raw.replace("\0", "").strip();
        if (query.length() > MAX_QUERY_LENGTH) {
            int end = Character.isHighSurrogate(query.charAt(MAX_QUERY_LENGTH - 1))
                    ? MAX_QUERY_LENGTH - 1
                    : MAX_QUERY_LENGTH;
            query = query.substring(0, end).strip();
        }
        List<String> terms = query.isEmpty()
                ? List.of()
                : Arrays.stream(SPACES.split(query))
                        .filter(t -> !t.isEmpty())
                        .limit(MAX_TERMS)
                        .toList();
        return new ArchiveSearch(query, terms);
    }

    String query() {
        return query;
    }

    List<String> terms() {
        return terms;
    }

    boolean active() {
        return !terms.isEmpty();
    }

    String[] likePatterns() {
        return terms.stream().map(t -> "%" + escapeLike(t) + "%").toArray(String[]::new);
    }

    static String escapeLike(String term) {
        return term.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }

    List<HighlightSpan> highlight(@Nullable String text) {
        String s = text == null ? "" : text;
        return highlight(s, 0, s.length());
    }

    List<HighlightSpan> highlight(String whole, int from, int to) {
        List<HighlightSpan> spans = new ArrayList<>();
        if (from >= to) {
            return spans;
        }
        boolean[] marked = marks(whole);
        int start = from;
        for (int i = from + 1; i <= to; i++) {
            if (i == to || marked[i] != marked[start]) {
                spans.add(new HighlightSpan(whole.substring(start, i), marked[start]));
                start = i;
            }
        }
        return spans;
    }

    private boolean[] marks(String s) {
        boolean[] marked = new boolean[s.length()];
        for (String term : terms) {
            int len = term.length();
            for (int i = 0; i + len <= s.length(); i++) {
                if (s.regionMatches(true, i, term, 0, len)) {
                    Arrays.fill(marked, i, i + len, true);
                }
            }
        }
        return marked;
    }

    List<String> missingFrom(String text) {
        return terms.stream().filter(t -> indexOf(text, t) < 0).toList();
    }

    static boolean contains(List<String> texts, String term) {
        return texts.stream().anyMatch(text -> indexOf(text, term) >= 0);
    }

    private static int firstHit(String text, List<String> wanted) {
        int first = -1;
        for (String term : wanted) {
            int at = indexOf(text, term);
            if (at >= 0 && (first < 0 || at < first)) {
                first = at;
            }
        }
        return first;
    }

    @Nullable HitView hit(String label, String text, List<String> wanted) {
        int at = firstHit(text, wanted);
        if (at < 0) {
            return null;
        }
        int from = Math.max(0, at - BEFORE);
        int to = Math.min(text.length(), at + AFTER);
        if (from > 0 && Character.isLowSurrogate(text.charAt(from))) {
            from--;
        }
        if (to < text.length() && Character.isLowSurrogate(text.charAt(to))) {
            to++;
        }
        String snippet = (from > 0 ? ELLIPSIS : "") + text.substring(from, to) + (to < text.length() ? ELLIPSIS : "");
        return new HitView(label, highlight(snippet));
    }

    private static int indexOf(String text, String term) {
        int len = term.length();
        for (int i = 0; i + len <= text.length(); i++) {
            if (text.regionMatches(true, i, term, 0, len)) {
                return i;
            }
        }
        return -1;
    }
}
