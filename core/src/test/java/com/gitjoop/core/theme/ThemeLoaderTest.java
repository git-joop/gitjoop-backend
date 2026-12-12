package com.gitjoop.core.theme;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.gitjoop.core.view.ThemeView;
import java.nio.charset.StandardCharsets;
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
        "grid",
        "accent",
        "on-accent",
        "star",
        "on-star",
        "star-text",
        "link",
        "up",
        "down",
        "error",
        "preview-text",
        "preview-bg",
        "mascot-bg"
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
    void 파일이_없으면_실패한다() {
        assertThatThrownBy(() -> ThemeLoader.load(new ClassPathResource("theme/none.yml")))
                .hasMessageContaining("테마 파일이 없습니다");
    }
}
