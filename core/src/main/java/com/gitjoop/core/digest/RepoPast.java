package com.gitjoop.core.digest;

import com.gitjoop.core.format.InlineMarks;
import java.time.LocalDate;
import org.jspecify.annotations.Nullable;

public record RepoPast(
        boolean introduced,
        @Nullable LocalDate fullDate,
        @Nullable String fullHook,
        @Nullable String summary) {

    public static final RepoPast NONE = new RepoPast(false, null, null, null);

    RepoPast withSummary(@Nullable String newSummary) {
        return new RepoPast(introduced, fullDate, fullHook, newSummary);
    }

    @Nullable String title() {
        String hook = InlineMarks.strip(fullHook);
        return hook == null ? InlineMarks.strip(summary) : hook;
    }
}
