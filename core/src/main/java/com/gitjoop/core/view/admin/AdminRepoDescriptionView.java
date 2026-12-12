package com.gitjoop.core.view.admin;

import java.util.List;
import org.jspecify.annotations.Nullable;

public record AdminRepoDescriptionView(
        String dateLabel,
        String kindLabel,
        String categoryLabel,
        String summary,
        List<String> features,
        List<String> what,
        List<String> how,
        List<String> flow,
        List<String> who,
        @Nullable String changeNote) {}
