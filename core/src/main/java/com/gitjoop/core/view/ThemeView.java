package com.gitjoop.core.view;

import java.util.Map;

public record ThemeView(
        Map<String, String> light, Map<String, String> dark, String fontWeb, String fontMail, String logoText) {

    public String webFace() {
        if (fontWeb == null) {
            return null;
        }
        int comma = fontWeb.indexOf(',');
        return (comma < 0 ? fontWeb : fontWeb.substring(0, comma)).strip();
    }
}
