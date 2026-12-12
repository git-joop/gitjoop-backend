package com.gitjoop.core.view.admin;

import org.jspecify.annotations.Nullable;

public record AdminRepoVersionView(
        String dateLabel, String kindLabel, @Nullable String changeNote, boolean current) {}
