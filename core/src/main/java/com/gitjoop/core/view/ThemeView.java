package com.gitjoop.core.view;

import java.util.Map;

public record ThemeView(
        Map<String, String> light,
        Map<String, String> dark,
        String fontDisplay,
        String fontWeb,
        String fontMono,
        String fontMail,
        String fontMailMono,
        String logoText) {

    public String webFace() {
        return firstFace(fontWeb);
    }

    public String displayFace() {
        return firstFace(fontDisplay);
    }

    public String monoFace() {
        return firstFace(fontMono);
    }

    private static String firstFace(String stack) {
        if (stack == null) {
            return null;
        }
        int comma = stack.indexOf(',');
        return (comma < 0 ? stack : stack.substring(0, comma)).strip();
    }
}
