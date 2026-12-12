package com.gitjoop.core.describe;

import java.util.List;
import org.jspecify.annotations.Nullable;

public record RepoDescriptionContent(
        String summary,
        List<String> features,
        DescriptionCategory category,
        List<String> what,
        DescriptionHow how,
        List<String> who,
        @Nullable String changeNote) {

    public RepoDescriptionContent {
        features = List.copyOf(features);
        what = List.copyOf(what);
        who = List.copyOf(who);
    }
}
