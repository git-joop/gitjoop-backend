package com.gitjoop.batch.detail;

import com.github.difflib.DiffUtils;
import com.github.difflib.UnifiedDiffUtils;
import com.github.difflib.patch.AbstractDelta;
import com.github.difflib.patch.DeltaType;
import com.github.difflib.patch.Patch;
import java.util.ArrayList;
import java.util.List;
import org.jspecify.annotations.Nullable;

final class TextChanges {

    static final int README_CONTEXT_LINES = 2;

    private TextChanges() {}

    static @Nullable String readmeDiff(@Nullable String before, @Nullable String after) {
        List<String> a = lines(before);
        List<String> b = lines(after);
        Patch<String> patch = DiffUtils.diff(a, b);
        if (patch.getDeltas().isEmpty()) {
            return null;
        }
        List<String> unified =
                UnifiedDiffUtils.generateUnifiedDiff("README (직전)", "README (오늘)", a, patch, README_CONTEXT_LINES);
        return String.join("\n", unified);
    }

    static @Nullable String changelogAdded(@Nullable String before, @Nullable String after) {
        Patch<String> patch = DiffUtils.diff(lines(before), lines(after));
        List<String> added = new ArrayList<>();
        for (AbstractDelta<String> delta : patch.getDeltas()) {
            if (delta.getType() == DeltaType.INSERT || delta.getType() == DeltaType.CHANGE) {
                added.addAll(delta.getTarget().getLines());
            }
        }
        String text = String.join("\n", added);
        return text.isBlank() ? null : text;
    }

    private static List<String> lines(@Nullable String text) {
        return text == null ? List.of() : text.lines().toList();
    }
}
