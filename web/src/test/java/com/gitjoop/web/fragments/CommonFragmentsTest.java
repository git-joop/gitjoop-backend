package com.gitjoop.web.fragments;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.gitjoop.web.WebSliceTest;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;

/** FE-001 공통 조각(head, header, footer, badge, rank, subscribe-form)이 04-ui-design.md대로 나온다. */
@WebSliceTest
class CommonFragmentsTest {

    @Autowired MockMvc mvc;

    String page(String query) throws Exception {
        return mvc.perform(get(FragmentProbeController.PATH + query)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
    }

    /** 처음 나오는 <tag class="cls..."> ... </tag> 블록 (중첩 없는 조각용). */
    static String block(String html, String tag, String cls) {
        Matcher m = Pattern.compile("(?s)<" + tag + " class=\"" + Pattern.quote(cls) + "[^\"]*\"[^>]*>.*?</" + tag + ">")
                .matcher(html);
        assertThat(m.find()).as("<%s class=\"%s\">", tag, cls).isTrue();
        return m.group();
    }

    static List<String> texts(String html, String cls) {
        return Pattern.compile("<span class=\"" + Pattern.quote(cls) + "\">([^<]*)</span>").matcher(html)
                .results().map(r -> r.group(1)).toList();
    }

    @Test
    void head에_lang_ko와_title_description이_있고_noindex는_필요할_때만() throws Exception {
        String html = page("");
        assertThat(html).contains("<html lang=\"ko\">", "<title>테스트 제목</title>",
                "<meta name=\"description\" content=\"테스트 설명\">",
                "<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">",
                "<link rel=\"stylesheet\" href=\"/site.css\">");
        assertThat(html).doesNotContain("name=\"robots\"");
        assertThat(page("?noindex=true")).contains("<meta name=\"robots\" content=\"noindex\">");
    }

    @Test
    void head가_theme_토큰을_CSS_변수로_만들고_글꼴을_앱_파일로_선언한다() throws Exception {
        String html = page("");
        String style = html.substring(html.indexOf("<style>"), html.indexOf("</style>"));
        assertThat(style).contains("--bg: ", "--text: ", "--accent: ", "--font-web: Pretendard,");
        assertThat(style).contains("font-family: Pretendard;", "url(\"/fonts/web-regular.woff2\")",
                "url(\"/fonts/web-bold.woff2\")");
        assertThat(style).doesNotContain("[#", "[(");
    }

    @Test
    void 머리에_로고_아카이브_구독하기가_있다() throws Exception {
        String header = block(page(""), "header", "site-header");
        assertThat(header).containsPattern("<a class=\"logo\" href=\"/\"><span class=\"logo__text\">깃줍</span>"
                + "<span class=\"logo__dot\" aria-hidden=\"true\"></span></a>");
        assertThat(header).contains("href=\"/archive\">아카이브</a>", "href=\"/subscribe\">구독하기</a>");
    }

    @Test
    void 꼬리에_구독하기_개인정보_처리방침_수신_거부_안내가_있다() throws Exception {
        String footer = block(page(""), "footer", "site-footer");
        assertThat(footer).contains("<a href=\"/privacy\">개인정보 처리방침</a>",
                "<a href=\"/subscribe\">구독하기</a>", "수신 거부는 받으신 메일의 링크에서 할 수 있어요.");
    }

    @Test
    void 배지는_서버_순서대로_글자와_code별_클래스로_나온다() throws Exception {
        String html = page("");
        // SampleViews full: 탑10+신규 배지 카드가 있다 (탑10 → 신규/재등장 순서)
        assertThat(html).containsPattern("<span class=\"badge badge--top10\">탑10</span>\\s*"
                + "<span class=\"badge badge--new\">신규</span></span>");
        assertThat(html).contains("<span class=\"badge badge--reentry\">재등장</span>");
        assertThat(html).doesNotContainPattern("class=\"badge badge--(?!top10\"|new\"|reentry\")");
    }

    @Test
    void 순위_변화는_서버_문구를_쓰고_trend별_클래스가_붙는다() throws Exception {
        String html = page("");
        List<String> up = texts(html, "rank-change num rank-change--up");
        List<String> down = texts(html, "rank-change num rank-change--down");
        List<String> neu = texts(html, "rank-change num rank-change--new");
        assertThat(up).isNotEmpty().allMatch(t -> t.startsWith("▲"));
        assertThat(down).allMatch(t -> t.startsWith("▼"));
        assertThat(neu).isNotEmpty().allMatch(t -> t.equals("첫 등장"));
        assertThat(texts(html, "rank__label num")).isNotEmpty().allMatch(t -> t.endsWith("위"));
    }

    @Test
    void 구독_폼은_POST_subscribe로_email과_consent를_보낸다() throws Exception {
        String form = block(page(""), "form", "subscribe-form");
        assertThat(form).contains("method=\"post\"", "action=\"/subscribe\"", "type=\"email\" name=\"email\"",
                "name=\"consent\" value=\"true\"", "href=\"/privacy\"", "<button class=\"button button--block\" "
                        + "type=\"submit\">구독하기</button>", "수집 항목", "이용 목적", "보관 기간");
        assertThat(form).doesNotContain("checked", "field__error", "aria-invalid");
    }

    @Test
    void W1용_compact는_동의_항목_요약을_빼고_처리방침_링크만_둔다() throws Exception {
        String form = block(page("?compact=true"), "form", "subscribe-form");
        assertThat(form).doesNotContain("수집 항목").contains("개인정보 수집·이용에 동의해요", "href=\"/privacy\"");
    }

    /** 수용 기준: errors가 모델에 없을 때(W1)와 빈 Set일 때(W2 blank) 모두 오류 없이 렌더링되고 오류 문구가 없다. */
    @ParameterizedTest(name = "withErrors={0}, compact={1}")
    @CsvSource({"false,true", "false,false", "true,false", "true,true"})
    void errors가_없거나_빈_Set이면_오류_문구가_없다(boolean withErrors, boolean compact) throws Exception {
        var result = mvc.perform(get(FragmentProbeController.PATH)
                        .param("withErrors", String.valueOf(withErrors)).param("compact", String.valueOf(compact)))
                .andExpect(status().isOk());
        if (!withErrors) {
            result.andExpect(model().attributeDoesNotExist("errors"));
        }
        String form = block(result.andReturn().getResponse().getContentAsString(), "form", "subscribe-form");
        assertThat(form).doesNotContain("field__error", "aria-invalid", "형식을 확인해 주세요", "동의가 필요해요");
    }

    @Test
    void 이메일_형식_오류는_문구를_보이고_입력값을_유지한다() throws Exception {
        String form = block(page("?form=invalid-email"), "form", "subscribe-form");
        assertThat(form).contains("<p class=\"field__error\" id=\"subscribe-email-error\">이메일 주소 형식을 확인해 주세요.</p>",
                "aria-invalid=\"true\" aria-describedby=\"subscribe-email-error\"");
        assertThat(form).containsPattern("name=\"email\"[^>]*value=\"[^\"]+\"");
        assertThat(form).doesNotContain("동의가 필요해요");
    }

    @Test
    void 동의_없음_오류는_동의가_필요해요를_보인다() throws Exception {
        String form = block(page("?form=consent-required"), "form", "subscribe-form");
        assertThat(form).contains("<p class=\"field__error\" id=\"subscribe-consent-error\">동의가 필요해요.</p>",
                "aria-describedby=\"subscribe-consent-error\"");
        assertThat(form).doesNotContain("형식을 확인해 주세요", "subscribe-email-error");
    }
}
