package com.gitjoop.core.describe;

import java.util.Objects;
import org.jspecify.annotations.Nullable;

public record ShownDescription(long repoId, DescriptionCategory category, String summary) {

    public ShownDescription(RepoDescription ai, @Nullable RepoCorrection correction) {
        this(
                ai.getRepoId(),
                Objects.requireNonNullElse(correction == null ? null : correction.getCategory(), ai.getCategory()),
                Objects.requireNonNullElse(correction == null ? null : correction.getSummary(), ai.getSummary()));
    }
}
