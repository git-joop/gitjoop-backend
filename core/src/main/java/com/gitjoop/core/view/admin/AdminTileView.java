package com.gitjoop.core.view.admin;

import org.jspecify.annotations.Nullable;

public record AdminTileView(
        String label, String value, @Nullable String note) {}
