package com.gitjoop.core.view;

import org.jspecify.annotations.Nullable;

public record PageMeta(
        String title,
        String shareTitle,
        String description,
        boolean noindex,
        @Nullable String canonicalUrl) {}
