package com.gitjoop.core.view.admin;

import java.time.LocalDate;
import org.jspecify.annotations.Nullable;

public record AdminRepoListRowView(
        String fullName,
        String url,
        LocalDate lastIntroDate,
        String lastIntroDateLabel,
        String descriptionLabel,
        String imageLabel,
        @Nullable String infoDateLabel,
        @Nullable String infoFailLabel) {}
