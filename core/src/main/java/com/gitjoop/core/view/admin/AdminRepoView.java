package com.gitjoop.core.view.admin;

public record AdminRepoView(
        int rank,
        String rankLabel,
        String fullName,
        String githubUrl,
        String anchorId,
        String volumeLabel,
        String shortReasonLabel,
        String shortReasonDetail,
        String analysisStatus,
        String aiRawOutput,
        String aiFailureReason,
        String cost,
        String analyzedAtLabel,
        String inputUrl,
        String reanalyzeUrl,
        boolean reanalyzable) {}
