package com.gitjoop.acceptance.design;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * TE-014 도우미 {@link DesignAcceptanceSupport#themeColors}가 {@code theme.yml}을 SnakeYAML로 읽는지 (FE-017, gitjoop-docs#179). 줄 정규식으로
 * 읽던 때 조용히 건너뛰던 줄(끝에 주석을 단 줄, 작은따옴표·따옴표 없는 값)의 토큰도 모두 읽고, 값이 글자가 아니면 실패한다.
 */
class ThemeColorsReaderTest {

    @Test
    void 끝에_주석을_단_줄과_작은따옴표_값_줄도_파일_순서대로_모두_읽는다() {
        String yaml = """
                colors:
                  light:
                    bg: "#fff8ec"            # 페이지 배경
                    surface: '#fff1dc'
                    text: '#16181d'          # 본문
                    mark: "#fce3a6"
                  dark:
                    bg: "#2a211c"
                font:
                  web: "Pretendard"
                """;

        assertThat(DesignAcceptanceSupport.themeColors(yaml, "light"))
                .containsExactly(
                        Map.entry("bg", "#fff8ec"),
                        Map.entry("surface", "#fff1dc"),
                        Map.entry("text", "#16181d"),
                        Map.entry("mark", "#fce3a6"));
        assertThat(DesignAcceptanceSupport.themeColors(yaml, "dark")).containsExactly(Map.entry("bg", "#2a211c"));
    }

    @Test
    void 토큰_값이_맵이면_실패한다() {
        String yaml = """
                colors:
                  light:
                    bg: "#fff8ec"
                    tile-1:
                      bg: "#8a6a55"
                """;

        assertThatThrownBy(() -> DesignAcceptanceSupport.themeColors(yaml, "light"))
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining("colors.light.tile-1");
    }
}
