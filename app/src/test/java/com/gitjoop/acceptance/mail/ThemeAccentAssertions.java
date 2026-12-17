package com.gitjoop.acceptance.mail;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.gitjoop.acceptance.support.MailLinks;
import com.gitjoop.mail.send.OutgoingMail;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;
import org.springframework.test.web.servlet.MockMvc;

/**
 * DEC-19 확인 공용: 웹 첫 화면과 정기 메일에서 {@code accent}를 쓰는 요소가 기대한 색인지 본다
 * (03-frontend-stack.md §3 수용 기준).
 *
 * <ul>
 *   <li>웹: 공통 {@code <head>}의 {@code :root}(라이트)에 {@code --accent: 값}이 있고, {@code site.css}는 색 코드 없이
 *       {@code var(--accent)}로 로고 점·링크·주 버튼을 칠한다.</li>
 *   <li>메일: {@code accent} 자리는 인증 메일의 버튼 칸뿐이다(gitjoop-docs#168). 정기 메일은 새 역할(글자 링크 {@code ink-link}, 1위 표시
 *       {@code star}, 왜 주목받나요? {@code story} 상자, 로고 PNG)로 칠하고 바꾼 {@code accent} 값을 쓰지 않는다. 메일은 라이트
 *       색만 쓴다(03 §4 다크 보정 없음).</li>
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
        assertThat(home).contains("src=\"/brand/svg/logo-horizontal.svg\"");
        assertThat(Jsoup.parse(home).select("header source").eachAttr("srcset"))
                .as("머리 로고의 <source>는 어두운 로고 1개")
                .containsExactly("/brand/svg/logo-horizontal-dark.svg");

        String css = mvc.perform(get("/site.css"))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
        assertThat(css).doesNotContainPattern("#[0-9a-fA-F]{3,8}\\b");
        assertThat(cssRule(css, ".button")).contains("var(--accent)");
        assertThat(css).contains("var(--accent)");
    }

    /** {@code colors.light}의 {@code token} 값 (파일에서 처음 나오는 {@code token:} 줄 = light 블록). */
    static String lightToken(String yaml, String token) {
        Matcher m = Pattern.compile("(?m)^\\s+" + Pattern.quote(token) + ":\\s*\"(#[0-9a-fA-F]{6})\"")
                .matcher(yaml);
        assertThat(m.find()).as("theme.yml에 colors.light." + token + " 줄이 있다").isTrue();
        return m.group(1);
    }

    /**
     * 정기 메일이 새 역할로 칠해진다(DESIGN.md §8): 글자 링크 = {@code ink-link}(머리의 수신 거부는 {@code text-soft}), 1위 표시 = {@code star}·{@code on-star}, 왜
     * 주목받나요? = {@code story} 상자, 머리 = 로고 PNG. 정기 메일에는 {@code accent} 자리(버튼)가 없어 그 자리에
     * {@code accent}(새 값·원래 값)가 없다.
     */
    static void assertMailUsesAccent(OutgoingMail mail, String accent, String notAccent) {
        String yaml = realThemeYaml();
        String link = lightToken(yaml, "ink-link");
        String star = lightToken(yaml, "star");
        String onStar = lightToken(yaml, "on-star");
        String story = lightToken(yaml, "story");
        String soft = lightToken(yaml, "text-soft");
        Document doc = Jsoup.parse(mail.html());

        Elements links = doc.select("a");
        assertThat(links).as("글자 링크").isNotEmpty();
        assertThat(links.getFirst().text()).isEqualTo("수신 거부");
        assertThat(links.getFirst().attr("style")).as("머리의 수신 거부").contains("color:" + soft + ";");
        for (Element a : links.subList(1, links.size())) {
            assertThat(a.attr("style")).as("글자 링크 " + a.text()).contains("color:" + link + ";");
            for (String v : List.of(accent, notAccent)) {
                // 토큰끼리 값이 같을 수 있어(라이트 ink-link = accent) ink-link와 다른 값만 본다 (gitjoop-docs#147·#266)
                if (!v.equalsIgnoreCase(link)) {
                    assertThat(a.attr("style")).as("글자 링크 " + a.text()).doesNotContain("color:" + v + ";");
                }
            }
        }
        Element lead = doc.selectFirst("span:matchesOwn(^1위$)");
        assertThat(lead).as("1위 칩").isNotNull();
        assertThat(lead.attr("style")).contains("background-color:" + star + ";", "color:" + onStar + ";");
        Element why = doc.selectFirst("strong:matchesOwn(^왜 주목받나요\\?$)");
        assertThat(why).as("왜 주목받나요?").isNotNull();
        assertThat(why.closest("table").attr("bgcolor")).isEqualTo(story);
        assertThat(why.closest("table").outerHtml()).doesNotContain("border-left");
        Element logo = doc.selectFirst("img");
        assertThat(logo).as("머리 로고 그림").isNotNull();
        assertThat(logo.attr("src")).isEqualTo(MailLinks.BASE_URL + "/brand/png/logo-horizontal-2x.png");
        assertThat(mail.html()).as("로고 점 없음").doesNotContain("•</span>");
        assertThat(mail.html())
                .as("정기 메일에는 accent 자리가 없어 바꾼 accent 값이 없다")
                .doesNotContainIgnoringCase(ThemeAccentAcceptanceTest.CHANGED);
    }

    /** 인증 메일의 버튼 칸({@code td})이 {@code accent} 배경, 링크 글자가 {@code on-accent}이고 그 자리에 {@code notAccent}가 없다. */
    static void assertVerifyMailUsesAccent(OutgoingMail mail, String accent, String notAccent) {
        String onAccent = lightToken(realThemeYaml(), "on-accent");
        Element button = Jsoup.parse(mail.html()).selectFirst("a:matchesOwn(^구독 확인하러 가기$)");
        assertThat(button).as("인증 메일 버튼").isNotNull();
        Element cell = button.parent();
        assertThat(cell.tagName()).isEqualTo("td");
        assertThat(cell.attr("bgcolor")).as("버튼 칸 bgcolor").isEqualTo(accent);
        assertThat(cell.attr("style")).as("버튼 칸 배경").contains("background-color:" + accent + ";");
        assertThat(button.attr("style")).as("버튼 글자").contains("color:" + onAccent + ";");
        assertThat(cell.outerHtml()).as("버튼 칸·링크에 원래 값이 없다").doesNotContainIgnoringCase(notAccent);
    }

    private static String cssRule(String css, String selector) {
        int start = css.indexOf(selector + " {");
        assertThat(start).as(selector + " 규칙").isNotNegative();
        return css.substring(start, css.indexOf('}', start));
    }
}
