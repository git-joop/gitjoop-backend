package com.gitjoop.core.view.admin;

import java.util.List;
import org.jspecify.annotations.Nullable;

public record AdminRepoPageView(
        String fullName,
        String githubUrl,
        String publicUrl,
        String remakeUrl,
        String imageLabel,
        boolean hasImage,
        boolean imageHidden,
        @Nullable String imageUrl,
        String imageActionUrl,
        @Nullable AdminCorrectionView correction,
        @Nullable AdminRepoDescriptionView description,
        List<AdminRepoVersionView> versions,
        List<AdminRepoCallView> calls) {}
