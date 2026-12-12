package com.gitjoop.core.view.admin;

import org.jspecify.annotations.Nullable;

public record AdminRepoVersionView(
        String dateLabel, String kind, @Nullable String changeNote, boolean current) {}
