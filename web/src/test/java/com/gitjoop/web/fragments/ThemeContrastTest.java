package com.gitjoop.web.fragments;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.core.theme.ThemeLoader;
import com.gitjoop.core.view.ThemeView;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.core.io.ClassPathResource;

/**
 * 글자 명암비 4.5:1 이상(라이트·다크). DESIGN.md §2.2의 재는 쌍을 theme.yml 값으로 WCAG 2 상대 휘도 공식으로 잰다.
 */
class ThemeContrastTest {

    static final double MIN_RATIO = 4.5;

    static final List<String> SURFACES = List.of("bg", "surface", "paper");

    /** 글자 토큰 → 그 글자가 놓이는 배경 토큰들. */
    static final Map<String, List<String>> PAIRS = Map.ofEntries(
            Map.entry("text", List.of("bg", "surface", "paper", "mark")),
            Map.entry("text-muted", SURFACES),
            Map.entry("star-text", SURFACES),
            Map.entry("link", SURFACES),
            Map.entry("up", SURFACES),
            Map.entry("down", SURFACES),
            Map.entry("error", SURFACES),
            Map.entry("on-accent", List.of("accent")),
            Map.entry("on-star", List.of("star")),
            Map.entry("preview-text", List.of("preview-bg")),
            Map.entry("on-tile-1", List.of("tile-1")),
            Map.entry("on-tile-2", List.of("tile-2")),
            Map.entry("on-tile-3", List.of("tile-3")),
            Map.entry("on-tile-4", List.of("tile-4")));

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
