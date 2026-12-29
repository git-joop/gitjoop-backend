package com.gitjoop.web.fragments;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.core.theme.ThemeLoader;
import com.gitjoop.core.view.ThemeView;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.assertj.core.api.SoftAssertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.core.io.ClassPathResource;

/**
 * 글자 명암비 4.5:1 이상(라이트·다크). DESIGN.md §2.2·§11.6의 재는 쌍을 theme.yml 값으로 WCAG 2 상대 휘도 공식으로 잰다.
 */
class ThemeContrastTest {

    static final double MIN_RATIO = 4.5;

    static final List<String> SURFACES = List.of("bg", "surface", "paper");

    static final List<String> BURROW_SURFACES =
            List.of("page", "card", "story", "sky-top", "sky-mid", "sky-low", "sky-read", "close");

    /** 글자 토큰 → 그 글자가 놓이는 배경 토큰들. */
    static final Map<String, List<String>> PAIRS = Map.ofEntries(
            Map.entry("text", List.of("bg", "surface", "paper", "mark")),
            Map.entry("text-muted", SURFACES),
            Map.entry("link", SURFACES),
            Map.entry("up", List.of("bg", "surface", "paper", "page", "card")),
            Map.entry("down", List.of("bg", "surface", "paper", "page", "card")),
            Map.entry(
                    "error",
                    List.of("bg", "surface", "paper", "page", "sky-top", "sky-mid", "sky-low", "sky-read", "close")),
            Map.entry("on-accent", List.of("accent")),
            Map.entry("on-star", List.of("star")),
            Map.entry("on-tag", List.of("tag")),
            Map.entry("preview-text", List.of("preview-bg")),
            Map.entry("ink", BURROW_SURFACES),
            Map.entry("text-soft", BURROW_SURFACES),
            Map.entry("ink-link", BURROW_SURFACES),
            Map.entry("page", List.of("ink")),
            Map.entry(
                    "on-paper",
                    List.of(
                            "field",
                            "seat",
                            "seat-lead",
                            "sheet",
                            "sheet-inner",
                            "cat-ai-llm",
                            "cat-docs",
                            "cat-media",
                            "cat-dev-tools",
                            "cat-automation",
                            "cat-security",
                            "cat-collab")),
            Map.entry("on-paper-soft", List.of("field")),
            Map.entry("on-paper-link", List.of("sheet")));

    /**
     * DESIGN.md §2.2·§11.6 표 값(소수 첫째 자리에서 버림). 글자 / 배경 → {밝은, 어두운}. FE-030 흙과 별(DEC-31), FE-037 땅굴(DEC-44) 값.
     */
    static final Map<String, double[]> TABLE = Map.ofEntries(
            Map.entry("text/bg", new double[] {16.3, 15.4}),
            Map.entry("text/surface", new double[] {14.3, 13.8}),
            Map.entry("text/paper", new double[] {17.5, 14.5}),
            Map.entry("text-muted/bg", new double[] {6.2, 8.8}),
            Map.entry("text-muted/surface", new double[] {5.4, 7.9}),
            Map.entry("text-muted/paper", new double[] {6.7, 8.3}),
            Map.entry("link/bg", new double[] {6.7, 11.5}),
            Map.entry("link/surface", new double[] {5.9, 10.2}),
            Map.entry("link/paper", new double[] {7.2, 10.8}),
            Map.entry("up/bg", new double[] {5.3, 7.1}),
            Map.entry("up/surface", new double[] {4.6, 6.3}),
            Map.entry("up/paper", new double[] {5.7, 6.7}),
            Map.entry("down/bg", new double[] {6.1, 7.9}),
            Map.entry("down/surface", new double[] {5.4, 7.1}),
            Map.entry("down/paper", new double[] {6.6, 7.4}),
            Map.entry("error/bg", new double[] {6.0, 8.0}),
            Map.entry("error/surface", new double[] {5.2, 7.1}),
            Map.entry("error/paper", new double[] {6.4, 7.5}),
            Map.entry("on-accent/accent", new double[] {7.2, 9.1}),
            Map.entry("on-star/star", new double[] {9.1, 9.1}),
            Map.entry("on-tag/tag", new double[] {6.1, 8.2}),
            Map.entry("preview-text/preview-bg", new double[] {7.6, 10.6}),
            Map.entry("text/mark", new double[] {14.1, 8.1}),
            Map.entry("ink/page", new double[] {17.8, 17.6}),
            Map.entry("ink/card", new double[] {17.8, 16.1}),
            Map.entry("ink/story", new double[] {16.6, 16.1}),
            Map.entry("ink/sky-top", new double[] {17.0, 17.1}),
            Map.entry("ink/sky-mid", new double[] {16.0, 15.4}),
            Map.entry("ink/sky-low", new double[] {15.0, 12.5}),
            Map.entry("ink/sky-read", new double[] {15.4, 14.1}),
            Map.entry("ink/close", new double[] {16.2, 16.1}),
            Map.entry("text-soft/page", new double[] {7.7, 11.1}),
            Map.entry("text-soft/card", new double[] {7.7, 10.2}),
            Map.entry("text-soft/story", new double[] {7.2, 10.2}),
            Map.entry("text-soft/sky-top", new double[] {7.4, 10.8}),
            Map.entry("text-soft/sky-mid", new double[] {7.0, 9.7}),
            Map.entry("text-soft/sky-low", new double[] {6.5, 7.9}),
            Map.entry("text-soft/sky-read", new double[] {6.7, 8.9}),
            Map.entry("text-soft/close", new double[] {7.0, 10.2}),
            Map.entry("ink-link/page", new double[] {7.3, 12.3}),
            Map.entry("ink-link/card", new double[] {7.3, 11.3}),
            Map.entry("ink-link/story", new double[] {6.8, 11.3}),
            Map.entry("ink-link/sky-top", new double[] {7.0, 12.0}),
            Map.entry("ink-link/sky-mid", new double[] {6.6, 10.8}),
            Map.entry("ink-link/sky-low", new double[] {6.2, 8.8}),
            Map.entry("ink-link/sky-read", new double[] {6.3, 9.9}),
            Map.entry("ink-link/close", new double[] {6.7, 11.3}),
            Map.entry("page/ink", new double[] {17.8, 17.6}),
            Map.entry("error/page", new double[] {6.5, 8.3}),
            Map.entry("error/sky-top", new double[] {6.3, 8.0}),
            Map.entry("error/sky-mid", new double[] {5.9, 7.2}),
            Map.entry("error/sky-low", new double[] {5.5, 5.9}),
            Map.entry("error/sky-read", new double[] {5.6, 6.6}),
            Map.entry("error/close", new double[] {5.9, 7.6}),
            Map.entry("on-paper/field", new double[] {17.8, 17.8}),
            Map.entry("on-paper/seat", new double[] {15.0, 11.6}),
            Map.entry("on-paper/seat-lead", new double[] {12.4, 12.4}),
            Map.entry("on-paper/sheet", new double[] {16.6, 17.1}),
            Map.entry("on-paper/sheet-inner", new double[] {17.8, 15.0}),
            Map.entry("on-paper/cat-ai-llm", new double[] {13.1, 13.1}),
            Map.entry("on-paper/cat-docs", new double[] {13.0, 13.0}),
            Map.entry("on-paper/cat-media", new double[] {13.5, 13.5}),
            Map.entry("on-paper/cat-dev-tools", new double[] {12.8, 12.8}),
            Map.entry("on-paper/cat-automation", new double[] {14.1, 14.1}),
            Map.entry("on-paper/cat-security", new double[] {13.9, 13.9}),
            Map.entry("on-paper/cat-collab", new double[] {13.9, 13.9}),
            Map.entry("on-paper-soft/field", new double[] {7.7, 7.7}),
            Map.entry("on-paper-link/sheet", new double[] {6.8, 7.1}),
            Map.entry("up/page", new double[] {5.8, 7.4}),
            Map.entry("down/page", new double[] {6.7, 8.2}),
            Map.entry("up/card", new double[] {5.8, 6.8}),
            Map.entry("down/card", new double[] {6.7, 7.5}));

    @Test
    void 재는_쌍은_DESIGN_2_2와_11_6_표의_쌍과_같다() {
        List<String> measured = PAIRS.entrySet().stream()
                .flatMap(e -> e.getValue().stream().map(bg -> e.getKey() + "/" + bg))
                .toList();
        assertThat(measured).containsExactlyInAnyOrderElementsOf(TABLE.keySet());
    }

    @Test
    void 대비_값은_DESIGN_2_2와_11_6_표와_같다() {
        ThemeView theme = ThemeLoader.load(new ClassPathResource("theme/theme.yml"));
        SoftAssertions soft = new SoftAssertions();
        TABLE.forEach((pair, expected) -> {
            String fg = pair.substring(0, pair.indexOf('/'));
            String bg = pair.substring(pair.indexOf('/') + 1);
            soft.assertThat(floor1(contrast(theme.light().get(fg), theme.light().get(bg))))
                    .as("light %s", pair)
                    .isEqualTo(expected[0]);
            soft.assertThat(floor1(contrast(theme.dark().get(fg), theme.dark().get(bg))))
                    .as("dark %s", pair)
                    .isEqualTo(expected[1]);
        });
        soft.assertAll();
    }

    @Test
    void 별색은_밝은_바탕_위_글자_기준에_못_미쳐_재는_쌍에_없다() {
        ThemeView theme = ThemeLoader.load(new ClassPathResource("theme/theme.yml"));
        assertThat(contrast(theme.light().get("star"), theme.light().get("bg"))).isLessThan(MIN_RATIO);
        assertThat(PAIRS).doesNotContainKey("star");
    }

    static double floor1(double value) {
        return Math.floor(value * 10) / 10;
    }

    static Stream<Arguments> pairs() {
        ThemeView theme = ThemeLoader.load(new ClassPathResource("theme/theme.yml"));
        Stream.Builder<Arguments> b = Stream.builder();
        for (var mode : Map.of("light", theme.light(), "dark", theme.dark()).entrySet()) {
            PAIRS.forEach((fg, bgs) -> bgs.forEach(bg -> b.add(Arguments.of(
                    mode.getKey(),
                    fg,
                    bg,
                    mode.getValue().get(fg),
                    mode.getValue().get(bg)))));
        }
        return b.build();
    }

    @ParameterizedTest(name = "{0}: {1} on {2}")
    @MethodSource("pairs")
    void 글자와_배경의_명암비가_4_5_이상이다(String mode, String fg, String bg, String fgValue, String bgValue) {
        assertThat(fgValue).as(mode + "." + fg).isNotNull();
        assertThat(bgValue).as(mode + "." + bg).isNotNull();
        assertThat(contrast(fgValue, bgValue))
                .as("%s: %s(%s) / %s(%s)", mode, fg, fgValue, bg, bgValue)
                .isGreaterThanOrEqualTo(MIN_RATIO);
    }

    static double contrast(String a, String b) {
        double la = luminance(a);
        double lb = luminance(b);
        return (Math.max(la, lb) + 0.05) / (Math.min(la, lb) + 0.05);
    }

    static double luminance(String hex) {
        String h = hex.replace("#", "");
        if (h.length() == 3) {
            h = "" + h.charAt(0) + h.charAt(0) + h.charAt(1) + h.charAt(1) + h.charAt(2) + h.charAt(2);
        }
        assertThat(h).as("6자리 색 코드: " + hex).matches("[0-9a-fA-F]{6}");
        double r = channel(Integer.parseInt(h.substring(0, 2), 16));
        double g = channel(Integer.parseInt(h.substring(2, 4), 16));
        double bl = channel(Integer.parseInt(h.substring(4, 6), 16));
        return 0.2126 * r + 0.7152 * g + 0.0722 * bl;
    }

    static double channel(int v) {
        double c = v / 255.0;
        return c <= 0.03928 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4);
    }
}
