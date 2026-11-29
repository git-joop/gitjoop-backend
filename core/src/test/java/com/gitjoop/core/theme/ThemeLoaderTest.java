package com.gitjoop.core.theme;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.gitjoop.core.view.ThemeView;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.ClassPathResource;

class ThemeLoaderTest {

    /** 04-ui-design.md §6 토큰 이름. */
    private static final String[] TOKENS = {
            "bg", "surface", "text", "text-muted", "border", "accent", "up", "down"};

    @Test
    void 기본_theme_yml을_읽는다() {
        ThemeView theme = ThemeLoader.load(new ClassPathResource("theme/theme.yml"));

        assertThat(theme.light()).containsKeys(TOKENS);
        assertThat(theme.dark()).containsKeys(TOKENS);
        // FE-005: 유형 배지 토큰은 지웠다 (04-ui-design.md §6)
        assertThat(theme.light().keySet()).noneMatch(k -> k.startsWith("badge-"));
        assertThat(theme.dark().keySet()).noneMatch(k -> k.startsWith("badge-"));
        assertThat(theme.fontWeb()).isNotBlank();
        assertThat(theme.fontMail()).isNotBlank();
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

    @Test
    void 파일이_없으면_실패한다() {
        assertThatThrownBy(() -> ThemeLoader.load(new ClassPathResource("theme/none.yml")))
                .hasMessageContaining("테마 파일이 없습니다");
    }
}
