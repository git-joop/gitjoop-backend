package com.gitjoop.acceptance.mail;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.gitjoop.mail.send.OutgoingMail;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.test.web.servlet.MockMvc;

/**
 * DEC-19 확인 공용: 웹 첫 화면과 정기 메일에서 {@code accent}를 쓰는 요소가 기대한 색인지 본다
 * (03-frontend-stack.md §3 수용 기준).
 *
 * <ul>
 *   <li>웹: 공통 {@code <head>}의 {@code :root}(라이트)에 {@code --accent: 값}이 있고, {@code site.css}는 색 코드 없이
 *       {@code var(--accent)}로 로고 점·링크·주 버튼을 칠한다.</li>
 *   <li>메일: 로고 점·GitHub 이름 링크·"자세히 보기"·"왜 주목받나요?" 테두리·"지난 메일 모아 보기"가 인라인 style에 그 값을
 *       쓴다. 메일은 라이트 색만 쓴다(03 §4 다크 보정 없음).</li>
 * </ul>
 */
final class ThemeAccentAssertions {

    private static final Pattern LIGHT_ROOT = Pattern.compile(":root\\s*\\{([^}]*)}");

    private ThemeAccentAssertions() {}

    /** 클래스패스 {@code theme/theme.yml}(실제 테마 파일)의 내용. */
    static String realThemeYaml() {
        try (InputStream in = ThemeAccentAssertions.class.getClassLoader().getResourceAsStream("theme/theme.yml")) {
            assertThat(in).as("theme/theme.yml").isNotNull();
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    /** {@code colors.light.accent} 값 (파일에서 처음 나오는 {@code accent:} 줄 = light 블록). */
    static String lightAccent(String yaml) {
        Matcher m = accentLine().matcher(yaml);
        assertThat(m.find()).as("theme.yml에 colors.light.accent 줄이 있다").isTrue();
        return m.group(2);
    }

    /** {@code colors.light.accent} 값 하나만 바꾼 theme.yml 내용. */
    static String withLightAccent(String yaml, String accent) {
        Matcher m = accentLine().matcher(yaml);
        assertThat(m.find()).isTrue();
        return yaml.substring(0, m.start(2)) + accent + yaml.substring(m.end(2));
    }

    private static Pattern accentLine() {
        return Pattern.compile("(?m)^(\\s+accent:\\s*\")(#[0-9a-fA-F]{3,8})\"");
    }

    /** 웹 첫 화면의 라이트 {@code :root}에 {@code --accent: accent}가 있고, site.css가 그 변수로 칠한다. */
    static void assertWebUsesAccent(MockMvc mvc, String accent, String notAccent) throws Exception {
        String home = mvc.perform(get("/"))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
        Matcher root = LIGHT_ROOT.matcher(home);
        assertThat(root.find()).as("공통 <head>의 :root 블록").isTrue();
        assertThat(root.group(1)).contains("--accent: " + accent + ";").doesNotContain("--accent: " + notAccent + ";");
        assertThat(home).contains("<picture>").contains("src=\"/brand/svg/logo-horizontal.svg\"");

        String css = mvc.perform(get("/site.css"))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
        assertThat(css).doesNotContainPattern("#[0-9a-fA-F]{3,8}\\b");
        assertThat(cssRule(css, ".button")).contains("var(--accent)");
        assertThat(css).contains("var(--accent)");
    }

    /** 정기 메일의 accent 요소가 {@code accent}로 칠해지고, 그 요소에 {@code notAccent}는 없다. */
    static void assertMailUsesAccent(OutgoingMail mail, String accent, String notAccent) {
        String html = mail.html();
        assertThat(html).as("로고 점").containsPattern("<span style=\"color:" + Pattern.quote(accent) + ";\">•</span>");
        assertThat(html)
                .as("GitHub 이름 링크")
                .contains("style=\"color:" + accent + ";text-decoration:none;\">owner1/repo1 ↗</a>");
        assertThat(html)
                .as("자세히 보기·지난 메일 모아 보기·짧은 소개 이름 링크")
                .contains("color:" + accent + ";text-decoration:none;font-weight:bold;");
        assertThat(html).as("왜 주목받나요? 테두리").contains("border-left:3px solid " + accent + ";");
        assertThat(html)
                .as("accent 자리에 원래 값이 없다")
                .doesNotContain(
                        "<span style=\"color:" + notAccent + ";\">•</span>",
                        "style=\"color:" + notAccent + ";text-decoration:none;\">owner1/repo1 ↗</a>",
                        "color:" + notAccent + ";text-decoration:none;font-weight:bold;",
                        "border-left:3px solid " + notAccent + ";");
    }

    private static String cssRule(String css, String selector) {
        int start = css.indexOf(selector + " {");
        assertThat(start).as(selector + " 규칙").isNotNegative();
        return css.substring(start, css.indexOf('}', start));
    }
}
