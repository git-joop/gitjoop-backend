package com.gitjoop.web.fragments;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.gitjoop.core.theme.ThemeLoader;
import com.gitjoop.web.WebSliceTest;
import com.gitjoop.web.rules.RenderedCss;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jsoup.Jsoup;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ClassPathResource;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

/**
 * FE-001·FE-008 수용 기준: theme.yml의 색 값을 바꾸고 다시 시작하면 그 토큰을 쓰는 웹 요소의 색이 바뀐다
 * (DESIGN.md §2.1 역할: 주 버튼 = accent, 글자 링크 = link, 1위 칩 = star).
 *
 * <p>① 그 요소의 색은 공개 페이지가 부르는 CSS에서 var(--토큰)으로만 정해지고, ② 공통 head가 theme.yml의 accent 값으로
 * :root의 --accent를 만든다. accent만 다른 테마 파일로 각각 컨텍스트를 띄워(= 다시 시작) ②의 값을 비교한다.
 */
class AccentChangeTest {

    static final Pattern ROOT_LIGHT = Pattern.compile("(?s):root\\s*\\{(.*?)}");

    /** 렌더링된 페이지의 라이트 :root 블록에서 --accent 값. */
    static String renderedAccent(MockMvc mvc) throws Exception {
        String html = mvc.perform(get(FragmentProbeController.PATH))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertThat(html).contains("src=\"/brand/svg/logo-horizontal.svg\"").contains("class=\"button");
        Matcher root = ROOT_LIGHT.matcher(html);
        assertThat(root.find()).isTrue();
        Matcher accent = Pattern.compile("--accent:\\s*([^;]+);").matcher(root.group(1));
        assertThat(accent.find()).isTrue();
        return accent.group(1).trim();
    }

    /** 공개 페이지가 부르는 CSS(§6-2)에서 선택자 규칙의 선언 블록. */
    static String rule(String css, String selector) {
        return RenderedCss.rule(css, selector);
    }

    @Nested
    @WebSliceTest
    class 기본_theme_yml {
        @Autowired
        MockMvc mvc;

        @Test
        void 주_버튼은_accent_글자_링크는_link_1위_칩은_star를_쓴다() throws Exception {
            String css = RenderedCss.publicPage(mvc);
            assertThat(rule(css, ".button")).containsPattern("(?m)^\\s*background:\\s*var\\(--accent\\);");
            assertThat(rule(css, ".button")).containsPattern("(?m)^\\s*color:\\s*var\\(--on-accent\\);");
            assertThat(rule(css, "a")).containsPattern("(?m)^\\s*color:\\s*var\\(--link\\);");
            assertThat(rule(css, ".rank-chip--lead")).containsPattern("(?m)^\\s*background:\\s*var\\(--star\\);");
            assertThat(rule(css, ".rank-chip--lead")).containsPattern("(?m)^\\s*color:\\s*var\\(--on-star\\);");
            assertThat(RenderedCss.withoutComments(css)).doesNotContain("logo__dot");
        }

        @Test
        void 로고는_어두운_화면에서만_어두운_그림이다() throws Exception {
            String html = mvc.perform(get(FragmentProbeController.PATH))
                    .andReturn()
                    .getResponse()
                    .getContentAsString();
            var logo = Jsoup.parse(html).select("header.site-header a.logo img");
            assertThat(logo).hasSize(1);
            var dark = Jsoup.parse(html).select("header.site-header a.logo picture > source");
            assertThat(dark).hasSize(1);
            assertThat(dark.attr("media")).isEqualTo("(prefers-color-scheme: dark)");
            assertThat(dark.attr("srcset")).isEqualTo("/brand/svg/logo-horizontal-dark.svg");
            assertThat(logo.attr("src")).isEqualTo("/brand/svg/logo-horizontal.svg");
            assertThat(html).doesNotContain("logo__dot");
        }

        @Test
        void head의_accent는_theme_yml_값이다() throws Exception {
            String fileAccent = ThemeLoader.load(new ClassPathResource("theme/theme.yml"))
                    .light()
                    .get("accent");
            assertThat(renderedAccent(mvc)).isEqualTo(fileAccent);
        }

        @Test
        void 다크_값은_prefers_color_scheme_안에_있다() throws Exception {
            String darkAccent = ThemeLoader.load(new ClassPathResource("theme/theme.yml"))
                    .dark()
                    .get("accent");
            String html = mvc.perform(get(FragmentProbeController.PATH))
                    .andReturn()
                    .getResponse()
                    .getContentAsString();
            assertThat(html)
                    .containsPattern("(?s)@media \\(prefers-color-scheme: dark\\)\\s*\\{\\s*:root\\s*\\{[^}]*--accent: "
                            + Pattern.quote(darkAccent) + ";");
        }
    }

    @Nested
    @WebSliceTest
    @TestPropertySource(properties = "gitjoop.theme.location=classpath:theme/theme-a.yml")
    class accent_A로_시작 {
        @Autowired
        MockMvc mvc;

        @Test
        void head의_accent가_A다() throws Exception {
            assertThat(renderedAccent(mvc)).isEqualTo("#111111");
        }
    }

    @Nested
    @WebSliceTest
    @TestPropertySource(properties = "gitjoop.theme.location=classpath:theme/theme-b.yml")
    class accent를_B로_바꾸고_다시_시작 {
        @Autowired
        MockMvc mvc;

        @Test
        void head의_accent가_B로_바뀐다() throws Exception {
            assertThat(renderedAccent(mvc)).isEqualTo("#ee5500");
        }
    }
}
