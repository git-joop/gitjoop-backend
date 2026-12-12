package com.gitjoop.acceptance.design;

import static com.gitjoop.acceptance.design.ThemeChangeAssertions.changedThemeFile;
import static com.gitjoop.acceptance.design.ThemeChangeAssertions.cssRule;
import static com.gitjoop.acceptance.design.ThemeChangeAssertions.leadChip;
import static com.gitjoop.acceptance.design.ThemeChangeAssertions.originalLight;
import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.time.LocalDate;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * TE-014 기준 5 ({@code star}): 실제 {@code theme.yml}에서 {@code colors.light.star} 값 하나만 바꾼 파일로 앱을 새로 띄우면, 웹
 * {@code :root}의 {@code --star}와 정기 메일 1위 칩 배경이 새 값이다 (03-frontend-stack.md §3 수용 기준, DESIGN.md §2.1).
 *
 * <p>테마는 앱 시작 때 한 번 읽으므로 설정({@code gitjoop.theme.location})이 다른 앱 컨텍스트를 하나 더 띄운다.
 */
class ThemeStarChangedAcceptanceTest extends DesignAcceptanceSupport {

    /** 바꿀 값. 실제 테마의 어떤 색과도 겹치지 않는 값. */
    static final String CHANGED = "#c0398a";

    static final String ORIGINAL = originalLight("star");

    private static final Path THEME = changedThemeFile("star", CHANGED);

    @DynamicPropertySource
    static void changedTheme(DynamicPropertyRegistry registry) {
        registry.add("gitjoop.theme.location", () -> THEME.toUri().toString());
    }

    @Test
    void 기준5_star만_바꾸면_웹_star_변수와_메일_1위_칩_배경이_새_값이다() throws Exception {
        data.activeSubscriber(SUBSCRIBER);
        LocalDate today = clock.today();
        runDay(today, normalDay());
        String daily = dailyMailOn(today).html();

        Page home = open("/");
        assertThat(lightRootVariables(home.html())).as("[기준5] 웹 :root --star").containsEntry("star", CHANGED);
        assertThat(cssRule(open("/site.css").html(), ".rank-chip--lead"))
                .as("[기준5] 웹 1위 칩 배경은 var(--star)")
                .contains("var(--star)");

        Element chip = leadChip(daily);
        assertThat(chip.attr("style"))
                .as("[기준5] 정기 메일 1위 칩 배경")
                .contains("background-color:" + CHANGED + ";")
                .doesNotContain("background-color:" + ORIGINAL + ";");
    }
}
