package com.gitjoop.core.view;

import java.util.Map;
import org.jspecify.annotations.Nullable;

public record ThemeView(
        Map<String, String> light,
        Map<String, String> dark,
        @Nullable String fontDisplay,
        @Nullable String fontWeb,
        @Nullable String fontMono,
        String fontMail,
        String fontMailMono,
        String logoText) {

    public @Nullable String webFace() {
        return firstFace(fontWeb);
    }

    public @Nullable String displayFace() {
        return firstFace(fontDisplay);
    }

    public @Nullable String monoFace() {
        return firstFace(fontMono);
    }

    private static @Nullable String firstFace(@Nullable String stack) {
        if (stack == null) {
            return null;
        }
        int comma = stack.indexOf(',');
        return (comma < 0 ? stack : stack.substring(0, comma)).strip();
    }
}
