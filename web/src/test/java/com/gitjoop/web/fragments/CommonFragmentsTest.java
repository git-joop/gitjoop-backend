package com.gitjoop.web.fragments;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.gitjoop.core.sample.DigestSamples;
import com.gitjoop.core.view.RankTrend;
import com.gitjoop.core.view.RepoCardView;
import com.gitjoop.core.view.SiteView;
import com.gitjoop.web.WebSliceTest;
import com.gitjoop.web.rules.RenderedCss;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;

/** FE-001·FE-005 공통 조각(head, header, footer, rank, subscribe-form)이 04-ui-design.md대로 나온다. */
@WebSliceTest
class CommonFragmentsTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    SiteView site;

    /** probe 페이지의 카드: DigestSamples digest full의 새로 들어온 레포 (FragmentProbeController). */
    static final List<RepoCardView> CARDS = FragmentProbeController.cards(new DigestSamples("https://gitjoop.test"));

    static List<String> changes(RankTrend trend) {
        return CARDS.stream()
                .filter(c -> c.trend() == trend)
                .map(RepoCardView::rankChange)
                .toList();
    }

    String page(String query) throws Exception {
        return mvc.perform(get(FragmentProbeController.PATH + query))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
    }

    /** 처음 나오는 <tag class="cls..."> ... </tag> 블록 (중첩 없는 조각용). */
    static String block(String html, String tag, String cls) {
        Matcher m = Pattern.compile(
                        "(?s)<" + tag + " class=\"" + Pattern.quote(cls) + "[^\"]*\"[^>]*>.*?</" + tag + ">")
                .matcher(html);
        assertThat(m.find()).as("<%s class=\"%s\">", tag, cls).isTrue();
        return m.group();
    }

    static List<String> texts(String html, String cls) {
        return Pattern.compile("<span class=\"" + Pattern.quote(cls) + "\">([^<]*)</span>")
                .matcher(html)
                .results()
                .map(r -> r.group(1))
                .toList();
    }

    @Test
    void head에_lang_ko와_title_description이_있고_noindex는_필요할_때만() throws Exception {
        String html = page("");
        assertThat(html)
                .contains(
                        "<html lang=\"ko\">",
                        "<title>테스트 제목</title>",
                        "<meta name=\"description\" content=\"테스트 설명\">",
                        "<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">",
                        "<link rel=\"stylesheet\" href=\"/site.css\">");
        assertThat(html).doesNotContain("name=\"robots\"");
        assertThat(page("?noindex=true")).contains("<meta name=\"robots\" content=\"noindex\">");
    }

    static List<String> shareTags(String html) {
        return Jsoup.parse(html)
                .select("head > link[rel=canonical], head > meta[property], head > meta[name=twitter:card],"
                        + " head > meta[name=naver-site-verification]")
                .stream()
                .map(e -> e.attr("rel") + e.attr("property") + e.attr("name") + " = " + e.attr("href")
                        + e.attr("content"))
                .toList();
    }

    /** FE-068 (02-architecture.md §6.8): 링크 미리 보기 태그가 정한 순서와 값으로 나온다. */
    @Test
    void head에_링크_미리_보기_태그가_정한_순서로_있다() throws Exception {
        assertThat(shareTags(page("?canonical=https://gitjoop.test/archive?page=2")))
                .containsExactly(
                        "canonical = https://gitjoop.test/archive?page=2",
                        "og:type = website",
                        "og:site_name = 깃줍",
                        "og:locale = ko_KR",
                        "og:title = 테스트 제목",
                        "og:description = 테스트 설명",
                        "og:url = https://gitjoop.test/archive?page=2",
                        "og:image = " + site.baseUrl() + "/brand/png/share-card.png",
                        "og:image:width = 1200",
                        "og:image:height = 630",
                        "og:image:alt = 응원하는 줍더지와 \"매일 아침 8시, GitHub 탑10을 주워 드려요\"",
                        "twitter:card = summary_large_image");
        assertThat(site.baseUrl()).startsWith("https://");
    }

    @Test
    void 기준_주소가_없으면_canonical과_og_url이_둘_다_없다() throws Exception {
        assertThat(shareTags(page(""))).hasSize(10).noneMatch(t -> t.startsWith("canonical") || t.startsWith("og:url"));
    }

    @Test
    void head가_theme_토큰을_CSS_변수로_만들고_글꼴을_앱_파일로_선언한다() throws Exception {
        String html = page("");
        String style = html.substring(html.indexOf("<style>"), html.indexOf("</style>"));
        assertThat(style).contains("--bg: ", "--text: ", "--accent: ", "--font-web: Pretendard,");
        assertThat(style)
                .contains(
                        "font-family: Pretendard;",
                        "url(\"/fonts/web-regular.woff2\")",
                        "url(\"/fonts/web-bold.woff2\")");
        assertThat(style).doesNotContain("[#", "[(");
    }

    @Test
    void 머리에_로고_아카이브_구독하기가_있다() throws Exception {
        String header = block(page(""), "header", "site-header");
        assertThat(header)
                .contains("<a class=\"logo\" href=\"/\"><picture>"
                        + "<source media=\"(prefers-color-scheme: dark)\" srcset=\"/brand/svg/logo-horizontal-dark.svg\" width=\"95\" height=\"40\">"
                        + "<img class=\"logo__img\" src=\"/brand/svg/logo-horizontal.svg\" alt=\"깃줍\" width=\"105\" height=\"40\">"
                        + "</picture></a>");
        assertThat(header).doesNotContain("logo__dot", "logo__text");
        assertThat(Jsoup.parse(header).select("nav a"))
                .extracting(a -> a.text() + " " + a.attr("href"))
                .containsExactly("날짜별 소개 /archive/dates", "저장소 아카이브 /archive", "구독하기 /subscribe");
    }

    @Test
    void FE_008_head에_글꼴_5개와_파비콘_manifest_링크가_있다() throws Exception {
        String html = page("");
        String style = html.substring(html.indexOf("<style>"), html.indexOf("</style>"));
        List<String> faces = Pattern.compile("@font-face\\s*\\{([^}]*)}")
                .matcher(style)
                .results()
                .map(r -> r.group(1).trim())
                .toList();
        assertThat(faces)
                .containsExactly(
                        "font-family: Jua; font-style: normal; font-weight: 400; font-display: swap;"
                                + " src: url(\"/fonts/display-regular.woff2\") format(\"woff2\");",
                        "font-family: Pretendard; font-style: normal; font-weight: 400; font-display: swap;"
                                + " src: url(\"/fonts/web-regular.woff2\") format(\"woff2\");",
                        "font-family: Pretendard; font-style: normal; font-weight: 700; font-display: swap;"
                                + " src: url(\"/fonts/web-bold.woff2\") format(\"woff2\");",
                        "font-family: 'JetBrains Mono'; font-style: normal; font-weight: 400; font-display: swap;"
                                + " src: url(\"/fonts/mono-regular.woff2\") format(\"woff2\");"
                                + " unicode-range: U+0000-00FF, U+2000-206F;",
                        "font-family: 'JetBrains Mono'; font-style: normal; font-weight: 700; font-display: swap;"
                                + " src: url(\"/fonts/mono-bold.woff2\") format(\"woff2\");"
                                + " unicode-range: U+0000-00FF, U+2000-206F;");
        assertThat(style)
                .contains(
                        "--font-display: Jua, Pretendard,",
                        "--font-web: Pretendard,",
                        "--font-mono: 'JetBrains Mono', ui-monospace,");
        assertThat(html)
                .contains(
                        "<link rel=\"icon\" type=\"image/png\" sizes=\"16x16\" href=\"/brand/png/favicon-16.png\">",
                        "<link rel=\"icon\" type=\"image/png\" sizes=\"32x32\" href=\"/brand/png/favicon-32.png\">",
                        "<link rel=\"icon\" type=\"image/png\" sizes=\"48x48\" href=\"/brand/png/favicon-48.png\">",
                        "<link rel=\"apple-touch-icon\" href=\"/brand/png/apple-touch-icon-180.png\">",
                        "<link rel=\"manifest\" href=\"/site.webmanifest\">");
        assertThat(count(html, "rel=\"icon\"")).isEqualTo(3);
    }

    static int count(String text, String part) {
        return text.split(Pattern.quote(part), -1).length - 1;
    }

    @Test
    void 꼬리에_구독하기_개인정보_처리방침_수신_거부_안내가_있다() throws Exception {
        String footer = block(page(""), "footer", "site-footer");
        assertThat(footer)
                .contains(
                        "<a href=\"/privacy\">개인정보 처리방침</a>",
                        "<a href=\"/subscribe\">구독하기</a>",
                        "수신 거부는 받으신 메일의 링크에서 할 수 있어요.");
    }

    @Test
    void 꼬리는_안내_한_문단과_가운뎃점_없는_링크_5개다() throws Exception {
        String footer = block(page(""), "footer", "site-footer");
        assertThat(footer)
                .contains(
                        "<p class=\"site-footer__about\">깃줍은 GitHub Trending에서 주운 저장소를 아침 8시에 한국어 메일로 보내 드려요. 수신 거부는 받으신 메일의 링크에서 할 수 있어요.</p>");
        assertThat(Jsoup.parse(footer).select("nav a").eachText())
                .containsExactly("저장소 아카이브", "날짜별 소개", "구독하기", "문의하기", "개인정보 처리방침");
        assertThat(footer).doesNotContain("·");
        assertThat(footer.indexOf("site-footer__about")).isLessThan(footer.indexOf("site-footer__links"));
    }

    @Test
    void 유형_배지_조각과_스타일이_없다() throws Exception {
        // FE-005: 유형 배지(탑10·신규·재등장)는 지웠다 (04-ui-design.md §4.2, §6)
        assertThat(WebAssets.FRAGMENTS.resolve("badge.html")).doesNotExist();
        assertThat(RenderedCss.withoutComments(RenderedCss.publicPage(mvc))).doesNotContain(".badge", "badge-");
        assertThat(page("")).doesNotContain("badge");
    }

    /**
     * 05-tickets.md §3에서 "git-joop/gitjoop-docs#41로 삭제"인 필드·값과 FE-027이 지운 옛 필드(top10·totalCount). 웹 조각이 다시 읽지 않아야 한다.
     * releaseLabel·newCount·newRepos는 DEC-6(gitjoop-docs#217)으로 다시 쓰는 칸이라 뺐다(06 §6-2).
     */
    static final Pattern DELETED_FIELDS =
            Pattern.compile("\\b(badges?|changeSummary|countSummary|top10Count|top10|totalCount"
                    + "|stayingCount|unanalyzed|staying|streakLabel|BadgeView|CHANGE|UNANALYZED|NEW|REENTRY)\\b");

    @Test
    void 웹_조각과_site_css에_삭제된_필드_이름이_없다() throws Exception {
        for (var path : WebAssets.templates()) {
            if (path.startsWith(WebAssets.FRAGMENTS)) {
                assertThat(WebAssets.read(path)).as(path.toString()).doesNotContainPattern(DELETED_FIELDS);
            }
        }
        assertThat(RenderedCss.publicPage(mvc))
                .doesNotContainPattern(DELETED_FIELDS)
                .doesNotContain("badge")
                .doesNotContain("rank-change--new")
                .doesNotContain("rank-change--reentry");
    }

    @Test
    void 순위_변화는_서버_문구를_쓰고_UP_DOWN_SAME_클래스만_붙는다() throws Exception {
        String html = page("");
        // 오름·내림·그대로가 모두 있는 카드 목록이어야 검사가 뜻이 있다
        assertThat(changes(RankTrend.UP)).isNotEmpty().allMatch(c -> c.startsWith("▲"));
        assertThat(changes(RankTrend.DOWN)).isNotEmpty().allMatch(c -> c.startsWith("▼"));
        assertThat(changes(RankTrend.SAME)).isNotEmpty().allMatch("–"::equals);
        assertThat(texts(html, "rank-change num rank-change--up")).containsExactlyElementsOf(changes(RankTrend.UP));
        assertThat(texts(html, "rank-change num rank-change--down")).containsExactlyElementsOf(changes(RankTrend.DOWN));
        assertThat(texts(html, "rank-change num rank-change--same")).containsExactlyElementsOf(changes(RankTrend.SAME));
        assertThat(html).doesNotContainPattern("rank-change--(?!up\"|down\"|same\")");
        assertThat(rankChips(html).stream().map(c -> c.text().replace(" ", "")).toList())
                .containsExactlyElementsOf(
                        CARDS.stream().map(RepoCardView::rankLabel).toList());
    }

    static List<Element> rankChips(String html) {
        return Jsoup.parse(html).select("span.rank-chip");
    }

    @Test
    void FE_008_순위_칩은_고정폭_숫자와_위이고_1위만_lead다() throws Exception {
        var chips = rankChips(page(""));
        assertThat(chips).hasSize(CARDS.size());
        for (int i = 0; i < CARDS.size(); i++) {
            RepoCardView card = CARDS.get(i);
            var chip = chips.get(i);
            assertThat(chip.select("span.rank-chip__num.num").text()).isEqualTo(String.valueOf(card.rank()));
            assertThat(chip.select("span.rank-chip__unit").text()).isEqualTo("위");
            assertThat(chip.hasClass("rank-chip--lead")).as(card.rankLabel()).isEqualTo(card.rank() == 1);
        }
        assertThat(chips).filteredOn(c -> c.hasClass("rank-chip--lead")).hasSize(1);
    }

    @Test
    void rankChange가_null이면_변화_표기가_없다() throws Exception {
        // 04-ui-design.md §5.2: 직전 순위가 없으면 표시하지 않음. 빈 span·괄호·기호도 없다.
        RepoCardView noChange =
                CARDS.stream().filter(c -> c.rankChange() == null).findFirst().orElseThrow();
        Matcher m = Pattern.compile(
                        "(?s)<article class=\"card\" id=\"" + Pattern.quote(noChange.anchorId()) + "\">(.*?)</article>")
                .matcher(page(""));
        assertThat(m.find()).isTrue();
        String card = m.group(1);
        assertThat(card)
                .contains("<span class=\"rank-chip__num num\">" + noChange.rank()
                        + "</span><span class=\"rank-chip__unit\">위</span>")
                .doesNotContain("rank-change", "▲", "▼", "–", "()");
    }

    @Test
    void 구독_폼은_POST_subscribe로_email과_consent를_보낸다() throws Exception {
        String form = block(page(""), "form", "subscribe-form");
        assertThat(form)
                .contains(
                        "method=\"post\"",
                        "action=\"/subscribe\"",
                        "type=\"email\" name=\"email\"",
                        "name=\"consent\" value=\"true\"",
                        "href=\"/privacy\"",
                        "<button class=\"button button--block\" " + "type=\"submit\">구독하기</button>",
                        "수집 항목",
                        "이용 목적",
                        "보관 기간");
        assertThat(form).doesNotContain("checked", "field__error", "aria-invalid");
    }

    @Test
    void W1용_compact에도_동의_안내_다섯_가지가_처리방침_링크_다음_한_문단으로_있다() throws Exception {
        String form = block(page("?compact=true"), "form", "subscribe-form");
        assertThat(form).contains("개인정보 수집·이용에 동의해요", "href=\"/privacy\"");
        Element parsed = Jsoup.parse(form);
        assertThat(parsed.select(".field--consent > .field__privacy + p.field__notice")
                        .eachText())
                .containsExactly("이메일 주소, 동의 일시, 구독·발송 기록을 메일 발송에만 쓰고, 구독하는 동안만 보관해요. "
                        + "동의하지 않을 수 있지만, 그러면 구독할 수 없어요. 만 14세 이상만 구독할 수 있어요.");
        assertThat(parsed.select(".field__summary, details, [hidden]")).isEmpty();
        assertThat(parsed.select("input[type=checkbox]")).hasSize(1);
    }

    /** 수용 기준: errors가 모델에 없을 때(W1)와 빈 Set일 때(W2 blank) 모두 오류 없이 렌더링되고 오류 문구가 없다. */
    @ParameterizedTest(name = "withErrors={0}, compact={1}")
    @CsvSource({"false,true", "false,false", "true,false", "true,true"})
    void errors가_없거나_빈_Set이면_오류_문구가_없다(boolean withErrors, boolean compact) throws Exception {
        var result = mvc.perform(get(FragmentProbeController.PATH)
                        .param("withErrors", String.valueOf(withErrors))
                        .param("compact", String.valueOf(compact)))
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
        assertThat(form)
                .contains(
                        "<p class=\"field__error\" id=\"subscribe-email-error\">이메일 주소 형식을 확인해 주세요.</p>",
                        "aria-invalid=\"true\" aria-describedby=\"subscribe-email-error\"");
        assertThat(form).containsPattern("name=\"email\"[^>]*value=\"[^\"]+\"");
        assertThat(form).doesNotContain("동의가 필요해요");
    }

    @Test
    void 동의_없음_오류는_동의가_필요해요를_보인다() throws Exception {
        String form = block(page("?form=consent-required"), "form", "subscribe-form");
        assertThat(form)
                .contains(
                        "<p class=\"field__error\" id=\"subscribe-consent-error\">동의가 필요해요.</p>",
                        "aria-describedby=\"subscribe-consent-error\"");
        assertThat(form).doesNotContain("형식을 확인해 주세요", "subscribe-email-error");
    }
}
