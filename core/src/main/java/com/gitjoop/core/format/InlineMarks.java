package com.gitjoop.core.format;

import com.gitjoop.core.view.InlineKind;
import com.gitjoop.core.view.InlineSpan;
import java.util.ArrayList;
import java.util.List;
import org.jspecify.annotations.Nullable;

public final class InlineMarks {

    private static final String CODE = "`";
    private static final String BOLD = "**";

    private InlineMarks() {}

    public static List<InlineSpan> parse(@Nullable String s) {
        List<InlineSpan> spans = new ArrayList<>();
        if (s == null || s.isEmpty()) {
            return spans;
        }
        StringBuilder text = new StringBuilder();
        int i = 0;
        while (i < s.length()) {
            InlineKind kind = s.startsWith(CODE, i) ? InlineKind.CODE : s.startsWith(BOLD, i) ? InlineKind.BOLD : null;
            if (kind != null) {
                String mark = kind == InlineKind.CODE ? CODE : BOLD;
                int start = i + mark.length();
                int end = start < s.length() ? s.indexOf(mark, start + 1) : -1;
                if (end > start) {
                    flush(spans, text);
                    spans.add(new InlineSpan(kind, s.substring(start, end)));
                    i = end + mark.length();
                    continue;
                }
                text.append(mark);
                i = start;
                continue;
            }
            text.append(s.charAt(i));
            i++;
        }
        flush(spans, text);
        return spans;
    }

    private static void flush(List<InlineSpan> spans, StringBuilder text) {
        if (!text.isEmpty()) {
            spans.add(new InlineSpan(InlineKind.TEXT, text.toString()));
            text.setLength(0);
        }
    }
}
