package com.gitjoop.acceptance.design;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.assertj.core.api.SoftAssertions;
import org.junit.jupiter.api.Test;

/**
 * TE-014 기준 1·2: {@code theme.yml}의 색 토큰 값과 글자 대비 (F-043, DEC-31, DESIGN.md §2·§7·§10).
 *
 * <p>값은 앱이 읽는 실제 {@code theme/theme.yml}에서 꺼낸다. 앱을 띄울 필요가 없는 확인이지만, 같은 파일을 앱이 쓰는지까지 보도록 인수 테스트
 * 기반(공용 컨텍스트)에서 돈다.
 */
class ThemeTokenAcceptanceTest extends DesignAcceptanceSupport {

    /** 기대값의 출처: gitjoop-docs {@code design/DESIGN.md} 맨 위 YAML {@code colors.light} (2026-12-17 흙과 별 20개 + 땅굴 38개, 2026-12-29 분류 타일 7개, 토큰 65개). */
    static final Map<String, String> DESIGN_LIGHT = ordered(
            "bg", "#fbf4ec",
            "surface", "#f4e4d2",
            "paper", "#fffdf9",
            "text", "#1e1611",
            "text-muted", "#6e5646",
            "border", "#1e1611",
            "divider", "#e2cdb7",
            "accent", "#7a4a2e",
            "on-accent", "#fffdf9",
            "star", "#f8aa00",
            "on-star", "#1e1611",
            "link", "#7a4a2e",
            "up", "#c3261b",
            "down", "#2f52c4",
            "error", "#b42318",
            "preview-text", "#5a4100",
            "preview-bg", "#fce3a6",
            "tag", "#ffd8d2",
            "on-tag", "#8e2f27",
            "mark", "#fce3a6",
            "page", "#ffffff",
            "ink", "#1e1611",
            "text-soft", "#5c5048",
            "ink-link", "#7a4a2e",
            "card", "#ffffff",
            "card-line", "#ebe3da",
            "story", "#fdf6ec",
            "sky-top", "#f6fbfd",
            "sky-mid", "#eaf5f7",
            "sky-low", "#dceff2",
            "sky-read", "#e3f1f4",
            "field", "#ffffff",
            "field-line", "#a08f82",
            "on-paper", "#1e1611",
            "on-paper-soft", "#5c5048",
            "on-paper-link", "#7a4a2e",
            "seat", "#f8ead9",
            "seat-lead", "#ffd171",
            "sheet", "#fdf6ec",
            "sheet-inner", "#ffffff",
            "close", "#fff3dc",
            "close-disc", "#ffe2a6",
            "shadow", "#965c1e",
            "mail-page", "#f1f4f5",
            "lang-js", "#f1d64a",
            "lang-rust", "#c98a63",
            "lang-ts", "#3f78c0",
            "lang-html", "#dd5f3b",
            "lang-shell", "#7fbf4d",
            "lang-python", "#3a6ea0",
            "lang-csharp", "#4d8f3a",
            "lang-go", "#3fa7a3",
            "lang-java", "#a8552f",
            "lang-cpp", "#b4587f",
            "lang-c", "#6a5a94",
            "lang-kotlin", "#8a5fc0",
            "lang-swift", "#e8793e",
            "lang-other", "#8b8079",
            "cat-ai-llm", "#e3d8fb",
            "cat-docs", "#c9defc",
            "cat-media", "#ffd8d2",
            "cat-dev-tools", "#d9dbdd",
            "cat-automation", "#ffe2a6",
            "cat-security", "#cdebd3",
            "cat-collab", "#bfecee");

    /** 기대값의 출처: gitjoop-docs {@code design/DESIGN.md} 맨 위 YAML {@code colors.dark} (2026-12-17 흙과 별 20개 + 땅굴 38개, 2026-12-29 분류 타일 7개, 토큰 65개). */
    static final Map<String, String> DESIGN_DARK = ordered(
            "bg", "#1c140f",
            "surface", "#2a1e16",
            "paper", "#241a13",
            "text", "#f8ebdc",
            "text-muted", "#c9b19c",
            "border", "#5a4434",
            "divider", "#453428",
            "accent", "#f8aa00",
            "on-accent", "#1e1611",
            "star", "#f8aa00",
            "on-star", "#1e1611",
            "link", "#ffc54d",
            "up", "#ff7a6e",
            "down", "#8fa8ff",
            "error", "#ff8b80",
            "preview-text", "#f3d67a",
            "preview-bg", "#2c250a",
            "tag", "#4a2a25",
            "on-tag", "#ffc2b8",
            "mark", "#5a4100",
            "page", "#15100c",
            "ink", "#fff6ea",
            "text-soft", "#d6c4b3",
            "ink-link", "#ffc95c",
            "card", "#211913",
            "card-line", "#392c22",
            "story", "#211913",
            "sky-top", "#0f151c",
            "sky-mid", "#16202a",
            "sky-low", "#22303d",
            "sky-read", "#1b2733",
            "field", "#ffffff",
            "field-line", "#a08f82",
            "on-paper", "#1e1611",
            "on-paper-soft", "#5c5048",
            "on-paper-link", "#7a4a2e",
            "seat", "#e6cdb2",
            "seat-lead", "#ffd171",
            "sheet", "#fffaf3",
            "sheet-inner", "#f8ead9",
            "close", "#211913",
            "close-disc", "#ffd171",
            "shadow", "#15100c",
            "mail-page", "#15100c",
            "lang-js", "#f1d64a",
            "lang-rust", "#c98a63",
            "lang-ts", "#3f78c0",
            "lang-html", "#dd5f3b",
            "lang-shell", "#7fbf4d",
            "lang-python", "#3a6ea0",
            "lang-csharp", "#4d8f3a",
            "lang-go", "#3fa7a3",
            "lang-java", "#a8552f",
            "lang-cpp", "#b4587f",
            "lang-c", "#6a5a94",
            "lang-kotlin", "#8a5fc0",
            "lang-swift", "#e8793e",
            "lang-other", "#8b8079",
            "cat-ai-llm", "#e3d8fb",
            "cat-docs", "#c9defc",
            "cat-media", "#ffd8d2",
            "cat-dev-tools", "#d9dbdd",
            "cat-automation", "#ffe2a6",
            "cat-security", "#cdebd3",
            "cat-collab", "#bfecee");

    /** DESIGN.md §2.2 재는 쌍: 글자 6개 × 바탕 3개. */
    private static final List<String> TEXTS = List.of("text", "text-muted", "link", "up", "down", "error");

    private static final List<String> GROUNDS = List.of("bg", "surface", "paper");

    /** DESIGN.md §2.2 재는 쌍: 글자 / 배경. */
    private static final List<String[]> ON_PAIRS = List.of(
            new String[] {"on-accent", "accent"},
            new String[] {"on-star", "star"},
            new String[] {"on-tag", "tag"},
            new String[] {"preview-text", "preview-bg"},
            new String[] {"text", "mark"});

    /** DESIGN.md §11.6 재는 쌍: 글자 3개 × 바탕 8개. */
    private static final List<String> BURROW_TEXTS = List.of("ink", "text-soft", "ink-link");

    private static final List<String> BURROW_GROUNDS =
            List.of("page", "card", "story", "sky-top", "sky-mid", "sky-low", "sky-read", "close");

    /** DESIGN.md §11.6 재는 쌍: 글자 / 배경. */
    private static final List<String[]> BURROW_PAIRS = List.of(
            new String[] {"page", "ink"},
            new String[] {"error", "page"},
            new String[] {"error", "sky-top"},
            new String[] {"error", "sky-mid"},
            new String[] {"error", "sky-low"},
            new String[] {"error", "sky-read"},
            new String[] {"error", "close"},
            new String[] {"up", "page"},
            new String[] {"down", "page"},
            new String[] {"on-paper", "field"},
            new String[] {"on-paper", "seat"},
            new String[] {"on-paper", "seat-lead"},
            new String[] {"on-paper", "sheet"},
            new String[] {"on-paper", "sheet-inner"},
            new String[] {"on-paper", "cat-ai-llm"},
            new String[] {"on-paper", "cat-docs"},
            new String[] {"on-paper", "cat-media"},
            new String[] {"on-paper", "cat-dev-tools"},
            new String[] {"on-paper", "cat-automation"},
            new String[] {"on-paper", "cat-security"},
            new String[] {"on-paper", "cat-collab"},
            new String[] {"on-paper-soft", "field"},
            new String[] {"on-paper-link", "sheet"});

    /** WCAG 2.1 AA 글자 기준. */
    private static final double MIN_CONTRAST = 4.5;

    @Test
    void 기준1_theme_yml의_라이트_색_65개가_DESIGN_md_YAML과_글자까지_같다() {
        assertThat(DESIGN_LIGHT).hasSize(65);
        assertThat(themeColors(realThemeYaml(), "light"))
                .as("[기준1] theme.yml colors.light = DESIGN.md YAML colors.light (이름·순서·값)")
                .containsExactlyEntriesOf(DESIGN_LIGHT);
    }

    @Test
    void 기준1_theme_yml의_다크_색_65개가_DESIGN_md_YAML과_글자까지_같다() {
        assertThat(DESIGN_DARK).hasSize(65);
        assertThat(themeColors(realThemeYaml(), "dark"))
                .as("[기준1] theme.yml colors.dark = DESIGN.md YAML colors.dark (이름·순서·값)")
                .containsExactlyEntriesOf(DESIGN_DARK);
    }

    @Test
    void 기준2_재는_쌍이_라이트와_다크_모두_4_5대_1_이상이다() {
        String yaml = realThemeYaml();
        SoftAssertions soft = new SoftAssertions();
        for (String scheme : List.of("light", "dark")) {
            Map<String, String> colors = themeColors(yaml, scheme);
            for (String[] pair : pairs()) {
                double ratio = contrast(color(colors, pair[0]), color(colors, pair[1]));
                soft.assertThat(ratio)
                        .as("[기준2] %s %s / %s = %.2f:1", scheme, pair[0], pair[1], ratio)
                        .isGreaterThanOrEqualTo(MIN_CONTRAST);
            }
        }
        soft.assertAll();
    }

    @Test
    void 기준2_대비_계산은_DESIGN_md_2_2_표의_값과_같다() {
        // 표 값은 소수 첫째 자리에서 버린 값이다 (DESIGN.md §2.2)
        Map<String, String> light = themeColors(realThemeYaml(), "light");
        Map<String, String> dark = themeColors(realThemeYaml(), "dark");

        assertThat(floor1(contrast(light.get("text"), light.get("bg")))).isEqualTo(16.3);
        assertThat(floor1(contrast(light.get("link"), light.get("surface")))).isEqualTo(5.9);
        assertThat(floor1(contrast(light.get("on-star"), light.get("star")))).isEqualTo(9.1);
        assertThat(floor1(contrast(light.get("on-tag"), light.get("tag")))).isEqualTo(6.1);
        assertThat(floor1(contrast(dark.get("on-tag"), dark.get("tag")))).isEqualTo(8.2);
        assertThat(floor1(contrast(dark.get("text-muted"), dark.get("surface"))))
                .isEqualTo(7.9);
        assertThat(floor1(contrast(dark.get("preview-text"), dark.get("preview-bg"))))
                .isEqualTo(10.6);
    }

    @Test
    void 기준2_기준_아래인_쌍은_실패로_잡힌다() {
        // 별색은 미색 위 1.7:1이라 글자로 쓰지 않는다 (DESIGN.md §2.1)
        Map<String, String> light = themeColors(realThemeYaml(), "light");

        assertThat(contrast(light.get("star"), light.get("bg"))).isLessThan(MIN_CONTRAST);
    }

    // ── 도우미 ──────────────────────────────────────────────────

    /** DESIGN.md §2.2·§11.6 재는 쌍 전체(글자 / 배경). */
    static List<String[]> pairs() {
        List<String[]> pairs = new ArrayList<>();
        for (String text : TEXTS) {
            for (String ground : GROUNDS) {
                pairs.add(new String[] {text, ground});
            }
        }
        pairs.addAll(ON_PAIRS);
        for (String text : BURROW_TEXTS) {
            for (String ground : BURROW_GROUNDS) {
                pairs.add(new String[] {text, ground});
            }
        }
        pairs.addAll(BURROW_PAIRS);
        return pairs;
    }

    private static String color(Map<String, String> colors, String token) {
        assertThat(colors).as("theme.yml에 %s가 있다", token).containsKey(token);
        return colors.get(token);
    }

    /** WCAG 2.1 대비 (L1 + 0.05) / (L2 + 0.05). */
    static double contrast(String a, String b) {
        double la = luminance(a);
        double lb = luminance(b);
        return (Math.max(la, lb) + 0.05) / (Math.min(la, lb) + 0.05);
    }

    /** WCAG 2.1 상대 휘도. */
    private static double luminance(String hex) {
        assertThat(hex).matches("#[0-9a-fA-F]{6}");
        int rgb = Integer.parseInt(hex.substring(1), 16);
        return 0.2126 * channel(rgb >> 16) + 0.7152 * channel(rgb >> 8) + 0.0722 * channel(rgb);
    }

    private static double channel(int value) {
        double c = (value & 0xff) / 255.0;
        return c <= 0.03928 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4);
    }

    private static double floor1(double value) {
        return Math.floor(value * 10) / 10;
    }

    private static Map<String, String> ordered(String... keyValues) {
        Map<String, String> map = new LinkedHashMap<>();
        for (int i = 0; i < keyValues.length; i += 2) {
            map.put(keyValues[i], keyValues[i + 1]);
        }
        return map;
    }
}
