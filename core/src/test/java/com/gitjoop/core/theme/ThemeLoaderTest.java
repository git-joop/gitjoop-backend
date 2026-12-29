package com.gitjoop.core.theme;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.gitjoop.core.view.ThemeView;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.ClassPathResource;

class ThemeLoaderTest {

    /** DESIGN.md YAML colors 토큰 이름. */
    private static final String[] TOKENS = {
        "bg",
        "surface",
        "paper",
        "text",
        "text-muted",
        "border",
        "divider",
        "accent",
        "on-accent",
        "star",
        "on-star",
        "link",
        "up",
        "down",
        "error",
        "preview-text",
        "preview-bg",
        "tag",
        "on-tag",
        "mark",
        "page",
        "ink",
        "text-soft",
        "ink-link",
        "card",
        "card-line",
        "story",
        "sky-top",
        "sky-mid",
        "sky-low",
        "sky-read",
        "field",
        "field-line",
        "on-paper",
        "on-paper-soft",
        "on-paper-link",
        "seat",
        "seat-lead",
        "sheet",
        "sheet-inner",
        "close",
        "close-disc",
        "shadow",
        "mail-page",
        "lang-js",
        "lang-rust",
        "lang-ts",
        "lang-html",
        "lang-shell",
        "lang-python",
        "lang-csharp",
        "lang-go",
        "lang-java",
        "lang-cpp",
        "lang-c",
        "lang-kotlin",
        "lang-swift",
        "lang-other",
        "cat-ai-llm",
        "cat-docs",
        "cat-media",
        "cat-dev-tools",
        "cat-automation",
        "cat-security",
        "cat-collab"
    };

    private static final String FONTS = "  display: d\n  web: w\n  mono: m\n  mail: ml\n  mailMono: mm\n";

    @Test
    void 기본_theme_yml을_읽는다() {
        ThemeView theme = ThemeLoader.load(new ClassPathResource("theme/theme.yml"));

        assertThat(theme.light()).containsOnlyKeys(TOKENS);
        assertThat(theme.dark()).containsOnlyKeys(TOKENS);
        assertThat(theme.light().values()).allMatch(v -> v.matches("#[0-9a-f]{6}"));
        assertThat(theme.dark().values()).allMatch(v -> v.matches("#[0-9a-f]{6}"));
        // FE-005: 유형 배지 토큰은 지웠다 (04-ui-design.md §6)
        assertThat(theme.light().keySet()).noneMatch(k -> k.startsWith("badge-"));
        assertThat(theme.dark().keySet()).noneMatch(k -> k.startsWith("badge-"));
        assertThat(theme.fontWeb()).isNotBlank();
        assertThat(theme.fontMail()).isNotBlank();
        assertThat(theme.fontDisplay()).startsWith("Jua, ");
        assertThat(theme.fontMono()).startsWith("'JetBrains Mono', ");
        assertThat(theme.fontMailMono()).startsWith("ui-monospace, ");
        assertThat(theme.logoText()).isEqualTo("깃줍");
    }

    /** FE-061 (DEC-60, DESIGN.md §11.3): 분류 타일 바탕 7개는 lang-other 다음에 이 순서로 있고 밝은·어두운 화면의 값이 같다. */
    @Test
    void 분류_타일_바탕_7개는_맨_끝에_표의_순서와_값으로_있다() {
        ThemeView theme = ThemeLoader.load(new ClassPathResource("theme/theme.yml"));

        for (Map<String, String> colors : List.of(theme.light(), theme.dark())) {
            List<Map.Entry<String, String>> entries = List.copyOf(colors.entrySet());
            assertThat(entries.subList(entries.size() - 8, entries.size()))
                    .containsExactly(
                            Map.entry("lang-other", "#8b8079"),
                            Map.entry("cat-ai-llm", "#e3d8fb"),
                            Map.entry("cat-docs", "#c9defc"),
                            Map.entry("cat-media", "#ffd8d2"),
                            Map.entry("cat-dev-tools", "#d9dbdd"),
                            Map.entry("cat-automation", "#ffe2a6"),
                            Map.entry("cat-security", "#cdebd3"),
                            Map.entry("cat-collab", "#bfecee"));
        }
    }

    @Test
    void 파일의_accent_값이_그대로_읽힌다() {
        ThemeView changed = ThemeLoader.load(new ClassPathResource("theme/theme-changed-accent.yml"));

        assertThat(changed.light()).containsEntry("accent", "#ff0066");
        assertThat(changed.dark()).containsEntry("accent", "#ff66aa");
    }

    @Test
    void 필수_항목이_없으면_시작할_때_실패한다() {
        var broken = new ByteArrayResource("colors: { light: {}, dark: {} }\n".getBytes(StandardCharsets.UTF_8));
        assertThatThrownBy(() -> ThemeLoader.load(broken)).hasMessageContaining("font");
    }

    @ParameterizedTest
    @ValueSource(strings = {"display", "mono", "mailMono"})
    void 글꼴_키가_없으면_실패한다(String key) {
        String fonts = FONTS.replace("  " + key + ":", "  _" + key + ":");
        assertThat(fonts).isNotEqualTo(FONTS);
        var broken = new ByteArrayResource(("colors: { light: {}, dark: {} }\nfont:\n" + fonts + "logo: { text: 깃줍 }\n")
                .getBytes(StandardCharsets.UTF_8));
        assertThatThrownBy(() -> ThemeLoader.load(broken)).hasMessageContaining("'font." + key + "'");
    }

    @Test
    void 글꼴_키가_모두_있으면_읽는다() {
        var ok = new ByteArrayResource(("colors: { light: {}, dark: {} }\nfont:\n" + FONTS + "logo: { text: 깃줍 }\n")
                .getBytes(StandardCharsets.UTF_8));
        ThemeView theme = ThemeLoader.load(ok);
        assertThat(theme.fontDisplay()).isEqualTo("d");
        assertThat(theme.fontMono()).isEqualTo("m");
        assertThat(theme.fontMailMono()).isEqualTo("mm");
    }

    @Test
    void BE_073_light_dark는_theme_yml에_적힌_순서로_돈다() {
        ThemeView theme = ThemeLoader.load(new ClassPathResource("theme/theme-unordered.yml"));

        assertThat(theme.light().keySet())
                .containsExactly(
                        "zeta", "accent", "mango", "bg", "yarn", "kiwi", "delta", "omega", "corn", "text", "lime",
                        "fig");
        assertThat(theme.dark().keySet())
                .containsExactly(
                        "lime", "fig", "omega", "zeta", "bg", "yarn", "accent", "text", "corn", "kiwi", "mango",
                        "delta");
        assertThat(theme.light().values())
                .containsExactly(
                        "#000001", "#000002", "#000003", "#000004", "#000005", "#000006", "#000007", "#000008",
                        "#000009", "#00000a", "#00000b", "#00000c");
    }

    @Test
    void BE_073_돌려준_맵은_수정할_수_없다() {
        ThemeView theme = ThemeLoader.load(new ClassPathResource("theme/theme-unordered.yml"));

        assertThatThrownBy(() -> theme.light().put("new", "#ffffff")).isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> theme.dark().put("new", "#ffffff")).isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> theme.light().remove("zeta")).isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void 파일이_없으면_실패한다() {
        assertThatThrownBy(() -> ThemeLoader.load(new ClassPathResource("theme/none.yml")))
                .hasMessageContaining("테마 파일이 없습니다");
    }
}
