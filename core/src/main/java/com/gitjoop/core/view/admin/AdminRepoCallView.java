package com.gitjoop.core.view.admin;

import org.jspecify.annotations.Nullable;

public record AdminRepoCallView(
        String dateLabel,
        String kindLabel,
        String statusLabel,
        @Nullable String judgement,
        @Nullable String cost,
        @Nullable String failureReason,
        @Nullable String aiRawOutput) {}
