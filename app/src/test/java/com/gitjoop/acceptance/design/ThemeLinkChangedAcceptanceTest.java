package com.gitjoop.acceptance.design;

import static com.gitjoop.acceptance.design.ThemeChangeAssertions.buttons;
import static com.gitjoop.acceptance.design.ThemeChangeAssertions.changedThemeFile;
import static com.gitjoop.acceptance.design.ThemeChangeAssertions.cssRule;
import static com.gitjoop.acceptance.design.ThemeChangeAssertions.originalLight;
import static com.gitjoop.acceptance.design.ThemeChangeAssertions.textLinks;
import static com.gitjoop.acceptance.design.ThemeChangeAssertions.verifyButtonCell;
import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.time.LocalDate;
import java.util.Map;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * TE-014 기준 5 ({@code link}): 실제 {@code theme.yml}에서 {@code colors.light.link} 값 하나만 바꾼 파일로 앱을 새로 띄우면, 웹
 * {@code :root}의 {@code --link}와 정기·인증 메일의 글자 링크 색이 새 값이고, 버튼 배경은 {@code accent} 그대로다
 * (03-frontend-stack.md §3 수용 기준, DESIGN.md §2.1).
 *
 * <p>테마는 앱 시작 때 한 번 읽으므로 설정({@code gitjoop.theme.location})이 다른 앱 컨텍스트를 하나 더 띄운다(TE-008
 * {@code ThemeAccentChangedAcceptanceTest}와 같은 방법).
 */
class ThemeLinkChangedAcceptanceTest extends DesignAcceptanceSupport {

    /** 바꿀 값. 실제 테마의 어떤 색과도 겹치지 않는 값. */
    static final String CHANGED = "#1d5fa8";

    static final String ORIGINAL = originalLight("link");
    static final String ACCENT = originalLight("accent");

    private static final Path THEME = changedThemeFile("link", CHANGED);

    @DynamicPropertySource
    static void changedTheme(DynamicPropertyRegistry registry) {
        registry.add("gitjoop.theme.location", () -> THEME.toUri().toString());
    }

    @Test
    void 기준5_link만_바꾸면_웹_link_변수와_메일_글자_링크가_새_값이고_버튼_배경은_accent_그대로다() throws Exception {
        data.activeSubscriber(SUBSCRIBER);
        LocalDate today = clock.today();
        runDay(today, normalDay());
        String daily = dailyMailOn(today).html();
        String verify = verificationMail("link-verify@example.com").html();

        // 웹
        Page home = open("/");
        Map<String, String> root = lightRootVariables(home.html());
        assertThat(root).as("[기준5] 웹 :root --link").containsEntry("link", CHANGED);
        assertThat(root).as("[기준5] 웹 :root --accent 그대로").containsEntry("accent", ACCENT);
        assertThat(cssRule(open("/base.css").html(), "a"))
                .as("[기준5] 글자 링크는 var(--link)")
                .contains("var(--link)");
        String button = cssRule(open("/site.css").html(), ".button");
        assertThat(button)
                .as("[기준5] 웹 버튼 배경은 var(--accent)")
                .contains("var(--accent)")
                .doesNotContain("var(--link)");

        // 메일 버튼(DESIGN.md §8 "버튼" 모양)과 나머지 글자 링크
        assertThat(buttons(daily, ACCENT)).as("[기준5] 정기 메일 버튼").isEmpty();
        assertThat(buttons(verify, ACCENT))
                .as("[기준5] 인증 메일 버튼")
                .singleElement()
                .satisfies(a -> assertThat(a.text()).isEqualTo("구독 확인하러 가기"));
        for (Element a : textLinks(daily, ACCENT)) {
            assertThat(a.attr("style"))
                    .as("[기준5] 정기 메일 글자 링크 %s", a.text())
                    .contains("color:" + CHANGED + ";")
                    .doesNotContain("color:" + ORIGINAL + ";");
        }
        for (Element a : textLinks(verify, ACCENT)) {
            assertThat(a.attr("style"))
                    .as("[기준5] 인증 메일 글자 링크 %s", a.text())
                    .contains("color:" + CHANGED + ";")
                    .doesNotContain("color:" + ORIGINAL + ";");
        }

        // 메일 버튼
        Element cell = verifyButtonCell(verify);
        assertThat(cell.attr("bgcolor")).as("[기준5] 인증 메일 버튼 칸 bgcolor = accent").isEqualTo(ACCENT);
        assertThat(cell.attr("style"))
                .as("[기준5] 인증 메일 버튼 칸 배경 = accent")
                .contains("background-color:" + ACCENT + ";")
                .doesNotContainIgnoringCase(CHANGED);
    }

    @Test
    void 기준5_글자_링크_고르기는_색_칸_바로_안의_글자_링크를_남기고_accent_버튼만_뺀다() {
        String html = "<table><tr><td bgcolor=\"#fff1dc\"><a href=\"/archive\" style=\"color:" + CHANGED
                + ";\">지난 메일 모아 보기</a></td></tr>"
                + "<tr><td bgcolor=\"" + ACCENT
                + "\"><a href=\"/verify\" style=\"display:inline-block;padding:12px 24px;\">"
                + "구독 확인하러 가기</a></td></tr></table>";

        assertThat(textLinks(html, ACCENT))
                .singleElement()
                .satisfies(a -> assertThat(a.text()).isEqualTo("지난 메일 모아 보기"));
        assertThat(buttons(html, ACCENT))
                .singleElement()
                .satisfies(a -> assertThat(a.text()).isEqualTo("구독 확인하러 가기"));
    }
}
