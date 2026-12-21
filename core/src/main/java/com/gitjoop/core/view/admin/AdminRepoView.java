package com.gitjoop.core.view.admin;

import org.jspecify.annotations.Nullable;

public record AdminRepoView(
        int rank,
        String rankLabel,
        String fullName,
        String githubUrl,
        String anchorId,
        String kindLabel,
        String volumeLabel,
        @Nullable String skipLabel,
        @Nullable String shortReasonLabel,
        @Nullable String shortReasonDetail,
        String analysisStatus,
        @Nullable String aiRawOutput,
        @Nullable String aiFailureReason,
        @Nullable String aiModel,
        @Nullable String refusal,
        @Nullable String cost,
        @Nullable String analyzedAtLabel,
        String inputUrl,
        String reanalyzeUrl,
        boolean reanalyzable) {}
