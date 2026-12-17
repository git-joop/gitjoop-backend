package com.gitjoop.core.view;

import java.util.List;
import org.jspecify.annotations.Nullable;

public record RepoRowView(
        String pageUrl,
        TileView tile,
        List<HighlightSpan> owner,
        List<HighlightSpan> name,
        List<HighlightSpan> summary,
        @Nullable String language,
        @Nullable String languageTone,
        @Nullable String categoryLabel,
        @Nullable String starsLabel,
        String lastIntroLabel,
        @Nullable HitView hit) {

    public RepoRowView {
        owner = List.copyOf(owner);
        name = List.copyOf(name);
        summary = List.copyOf(summary);
    }
}
