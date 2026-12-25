package com.gitjoop.web.pages;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.gitjoop.core.sample.DigestSamples;
import com.gitjoop.core.view.CardKind;
import com.gitjoop.core.view.DigestView;
import com.gitjoop.core.view.RepoCardView;
import com.gitjoop.core.view.RepoLinkView;
import com.gitjoop.core.view.StayLineView;
import com.gitjoop.web.WebSliceTest;
import com.gitjoop.web.rules.RenderedCss;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;

/** FE-035 수용 기준: W9 날짜별 상세의 땅굴 모양과 새 배치 (04 §7.6, DESIGN §11.5). */
@WebSliceTest
class DayPageTest {

    private static final String SHORT_NOTE = "오늘은 소개 글을 준비하지 못해 순위만 알려 드려요.";

    @Autowired
    MockMvc mvc;

    final DigestSamples samples = new DigestSamples("https://gitjoop.test");

    Document render(String scenario) throws Exception {
        return Jsoup.parse(mvc.perform(
                        get(ArchivePageProbeController.PATH + "archive-detail").param("scenario", scenario))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8));
    }

    static Element item(Document doc, RepoCardView card) {
        Element li = doc.getElementById(card.anchorId());
        assertThat(li).as(card.anchorId()).isNotNull();
        return li;
    }

    @Test
    void 땅굴_바탕에_하늘_머리_띠와_땅_띠가_있다() throws Exception {
        Document doc = render("full");
        assertThat(doc.body().classNames()).containsExactly("burrow", "burrow--read");
        assertThat(doc.select("main h1").eachText())
                .containsExactly(samples.digestFull().dateLabel());
        Element head = doc.selectFirst(".digest > .burrow-head");
        assertThat(head).isNotNull();
        assertThat(head.select("h1")).hasSize(1);
        assertThat(head.nextElementSibling().select("img")).isNotEmpty();
        assertThat(RenderedCss.declaration(RenderedCss.publicPage(mvc), ".burrow-head + .scene--strip", "background"))
                .as("땅 띠 그림의 투명한 위쪽이 하늘과 이어진다")
                .isEqualTo("var(--sky-read)");
    }

    @Test
    void 땅_띠_아래_간격은_60em_미만_32px_이상_56px이다() throws Exception {
        String css = RenderedCss.publicPage(mvc);
        String strip = ".burrow-head + .scene--strip";
        assertThat(RenderedCss.resolve(
                        RenderedCss.declaration(css, strip, "margin-bottom"), RenderedCss.rootVariables(css)))
                .isEqualTo("32px");
        assertThat(RenderedCss.declaration(RenderedCss.minWidth(css, "60em"), strip, "margin-bottom"))
                .isEqualTo("3.5rem");
        assertThat(RenderedCss.minWidth(css, "40em")).as("40em에서는 바뀌지 않는다").doesNotContain(strip);
        assertThat(RenderedCss.rule(css, ".digest__body")).doesNotContain("padding:", "padding-block", "padding-top");
        assertThat(RenderedCss.rule(RenderedCss.minWidth(css, "40em"), ".digest__body"))
                .doesNotContain("padding:", "padding-block", "padding-top");
    }

    @Test
    void 빈손_안내와_소개_행이_없는_날_안내는_40em부터_왼쪽_정렬이다() throws Exception {
        String css = RenderedCss.publicPage(mvc);
        String wide = RenderedCss.minWidth(css, "40em");
        assertThat(RenderedCss.declaration(css, ".empty-handed", "text-align")).isEqualTo("center");
        assertThat(RenderedCss.declaration(css, ".empty-handed .seat", "margin"))
                .isEqualTo("0 auto var(--space-4)");
        assertThat(RenderedCss.declaration(wide, ".empty-handed", "text-align")).isEqualTo("left");
        assertThat(RenderedCss.declaration(wide, ".empty-handed .seat", "margin-inline"))
                .isEqualTo("0");
        for (String scenario : List.of("empty-handed", "no-rows")) {
            assertThat(render(scenario).select(".digest__list > .empty-handed > .seat--large"))
                    .as(scenario)
                    .hasSize(1);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"full", "small"})
    void 새로_들어온_레포가_2개_이상이면_목차의_줄이_레포와_짝이_맞는다(String scenario) throws Exception {
        Document doc = render(scenario);
        List<RepoCardView> cards = samples.digest(scenario).newRepos();
        assertThat(doc.select("nav.digest-contents[aria-label=한눈에 보기] > h2").text())
                .isEqualTo("한눈에 보기");
        List<Element> links = doc.select("nav.digest-contents li > a");
        assertThat(links).hasSameSizeAs(cards);
        for (int i = 0; i < cards.size(); i++) {
            RepoCardView card = cards.get(i);
            assertThat(links.get(i).attr("href"))
                    .isEqualTo("#" + item(doc, card).id());
            assertThat(links.get(i).text()).isEqualTo(card.rank() + " " + card.contentsLabel());
        }
        assertThat(doc.select(".digest__body--split")).hasSize(1);
    }

    @ParameterizedTest
    @ValueSource(strings = {"one", "empty-handed", "no-rows"})
    void 새로_들어온_레포가_1개_이하면_목차와_두_칸이_없다(String scenario) throws Exception {
        Document doc = render(scenario);
        assertThat(doc.select(".digest-contents, .digest__body--split")).isEmpty();
        assertThat(doc.text()).doesNotContain("한눈에 보기");
    }

    @Test
    void 전체_소개는_순위_제목_이름_스타_쉬운_설명_이유_레포_상세_링크_순서다() throws Exception {
        RepoCardView card = samples.digestFull().newRepos().getFirst();
        Element article = item(render("full"), card).selectFirst("article");
        assertThat(article).isNotNull();
        assertThat(article.children())
                .extracting(e -> e.classNames().iterator().next())
                .containsExactly(
                        "rank-line",
                        "card__hook",
                        "card__repo",
                        "repo-meta",
                        "intro-easy",
                        "intro-reason",
                        "card__more");
        assertThat(article.select(".repo-meta > svg, .repo-meta__item > svg")).hasSize(1);
        assertThat(article.select(".repo-meta").text()).doesNotContain("·", "★");
        assertThat(article.select(".intro-easy h4").hasClass("visually-hidden")).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"full", "small"})
    void 쉬운_설명은_문단마다_p이고_있으면_한_문장_설명이_없다(String scenario) throws Exception {
        Document doc = render(scenario);
        for (RepoCardView card : samples.digest(scenario).newRepos()) {
            Element li = item(doc, card);
            assertThat(li.select(".intro-easy p").eachText()).containsExactlyElementsOf(card.easyParagraphs());
            assertThat(li.select("details .intro-easy")).isEmpty();
            if (card.oneLiner() != null) {
                assertThat(li.text().contains(card.oneLiner()))
                        .as(card.fullName())
                        .isEqualTo(card.easyExplanation() == null);
            }
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"full", "small"})
    void 새_레포의_이름은_name만_굵고_짧은_소개에만_안내가_있다(String scenario) throws Exception {
        Document doc = render(scenario);
        for (RepoCardView card : samples.digest(scenario).newRepos()) {
            Element li = item(doc, card);
            Element link = li.selectFirst("a.repo-link");
            assertThat(link).as(card.fullName()).isNotNull();
            assertThat(link.text()).isEqualTo(card.fullName());
            assertThat(link.attr("href")).isEqualTo(card.githubUrl());
            assertThat(link.select("b").eachText()).containsExactly(card.name());
            assertThat(li.text().contains(SHORT_NOTE)).as(card.fullName()).isEqualTo(card.kind() == CardKind.SHORT);
        }
        assertThat(samples.digestSmall().newRepos()).anyMatch(c -> c.kind() == CardKind.SHORT);
    }

    @ParameterizedTest
    @ValueSource(strings = {"full", "small", "empty-handed", "detail", "xss"})
    void 자세한_분석_펼치기와_스크립트와_다른_날로_가는_링크가_없다(String scenario) throws Exception {
        Document doc = render(scenario);
        assertThat(doc.select("details, script")).isEmpty();
        assertThat(doc.text()).doesNotContain("자세한 분석 펼치기", "자세한 분석 접기");
        assertThat(doc.select("main a[href*=/archive/]")).isEmpty();
    }

    /** 링크가 {@code link}의 글자·주소 그대로 하나이고 항목의 마지막 요소다. {@code link}가 null이면 없다. */
    static void assertMoreLink(Element li, String fullName, @Nullable RepoLinkView link) {
        if (link == null) {
            assertThat(li.select(".card__more")).as(fullName).isEmpty();
            return;
        }
        assertThat(li.select("p.card__more > a")).as(fullName).singleElement().satisfies(a -> {
            assertThat(a.text()).isEqualTo(link.label());
            assertThat(a.attr("href")).isEqualTo(link.url());
            assertThat(a.attr("aria-label")).isEqualTo(fullName + " " + link.label());
            assertThat(a.parent().nextElementSibling()).isNull();
        });
    }

    @ParameterizedTest
    @ValueSource(strings = {"full", "small", "empty-handed"})
    void 레포마다_레포_상세_링크가_서버_값_그대로_끝에_하나_있고_없으면_그리지_않는다(String scenario) throws Exception {
        Document doc = render(scenario);
        DigestView digest = samples.digest(scenario);
        for (RepoCardView card : digest.newRepos()) {
            assertThat(card.repoLink()).as(card.fullName()).isNotNull();
            assertMoreLink(item(doc, card), card.fullName(), card.repoLink());
        }
        for (StayLineView line : digest.stayRepos()) {
            assertMoreLink(doc.getElementById(line.anchorId()), line.fullName(), line.repoLink());
        }
        assertThat(samples.digestSmall().stayRepos()).anyMatch(l -> l.repoLink() == null);
        assertThat(render("detail").select("li.rank-item--full")).hasSize(3);
        assertThat(render("detail").select(".card__more"))
                .as("카드의 repoLink가 null")
                .isEmpty();
    }

    @Test
    void 짧은_소개의_링크는_안내_문장_바로_아래다() throws Exception {
        Document doc = render("small");
        List<RepoCardView> shorts = samples.digestSmall().newRepos().stream()
                .filter(c -> c.kind() == CardKind.SHORT)
                .toList();
        assertThat(shorts)
                .isNotEmpty()
                .allSatisfy(c -> assertThat(item(doc, c)
                                .selectFirst(".card__more")
                                .previousElementSibling()
                                .text())
                        .isEqualTo(SHORT_NOTE));
    }

    @ParameterizedTest
    @ValueSource(strings = {"full", "small", "empty-handed"})
    void 계속_있는_레포는_값_줄_아래에_제목이_있고_없으면_빈_요소가_없다(String scenario) throws Exception {
        Document doc = render(scenario);
        for (StayLineView line : samples.digest(scenario).stayRepos()) {
            Element li = doc.getElementById(line.anchorId());
            assertThat(li).as(line.fullName()).isNotNull();
            assertThat(li.select(".stay-row__title").eachText())
                    .containsExactlyElementsOf(line.title() == null ? List.of() : List.of(line.title()));
            assertThat(li.select("> p")).allSatisfy(p -> assertThat(p.text()).isNotBlank());
            if (line.title() != null) {
                assertThat(li.select(".stay-row__meta + .stay-row__title")).hasSize(1);
                assertThat(li.select(".stay-row__title a")).isEmpty();
            }
        }
        assertThat(samples.digestFull().stayRepos()).anyMatch(l -> l.title() == null);
    }

    @Test
    void 레포_상세_링크는_누르는_높이가_2_75rem이고_계속_있는_레포의_제목과_링크는_한_줄씩_차지한다() throws Exception {
        String css = RenderedCss.publicPage(mvc);
        assertThat(RenderedCss.rule(css, ".card__more a"))
                .contains("display: inline-flex;", "min-height: 2.75rem;", "font-weight: 700;")
                .doesNotContain("color", "text-decoration", "outline");
        assertThat(RenderedCss.declaration(css, ".card__more", "margin")).isEqualTo("var(--space-4) 0 0");
        assertThat(RenderedCss.rule(css, ".stay-row__title,\n.rank-item--stay .card__more"))
                .contains("flex: 0 0 100%;");
    }

    @Test
    void 계속_있는_레포의_이름은_굵은_글자가_없다() throws Exception {
        assertThat(render("full").select(".digest__stay li a.card__name"))
                .hasSize(6)
                .allSatisfy(a -> assertThat(a.select("b")).isEmpty());
        assertThat(RenderedCss.rule(RenderedCss.publicPage(mvc), ".card__name")).doesNotContain("font-weight");
    }

    @Test
    void 새로_들어온_1위가_없는_날은_레포_항목에_그림이_없다() throws Exception {
        assertThat(render("no-lead").select("li.rank-item img")).isEmpty();
    }

    @Test
    void 소개_행이_하나도_없는_날은_졸린_줍더지와_안내만_있다() throws Exception {
        Element main = render("no-rows").selectFirst("main");
        assertThat(main).isNotNull();
        assertThat(main.select(".empty-handed").text()).isEqualTo("오늘은 주울 게 없었어요");
        assertThat(main.select(".empty-handed .seat--large > img[alt=\"\"]").attr("src"))
                .isEqualTo("/brand/svg/mole-04-sleepy.svg");
        assertThat(main.select(".digest__new, .digest__stay, li.rank-item")).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"full", "small", "detail", "empty-handed", "no-rows"})
    void 링크에_화살표가_없고_페이지_안_링크는_있는_id로_간다(String scenario) throws Exception {
        Document doc = render(scenario);
        assertThat(doc.select("main a").text()).doesNotContain("→", "↗");
        assertThat(doc.text()).doesNotContain("이 레포의 지난 소개");
        List<String> ids = new ArrayList<>(doc.select("[id]").eachAttr("id"));
        assertThat(ids).doesNotHaveDuplicates();
        for (String href : doc.select("main a[href^=#]").eachAttr("href")) {
            assertThat(ids).contains(href.substring(1));
        }
    }

    @Test
    void 목차_이름과_쉬운_설명의_HTML은_글자_그대로다() throws Exception {
        Document doc = render("xss");
        assertThat(doc.select(".digest-contents__label").first().text())
                .startsWith("label ")
                .contains("<");
        assertThat(doc.select(".intro-easy p").text()).startsWith("easy ").contains("<");
        assertThat(doc.select(".digest-contents__label > *, .intro-easy p > *")).isEmpty();
    }

    @Test
    void 목차는_60em부터_왼쪽에_따라오고_펼침_문구는_하나만_보인다() throws Exception {
        String css = RenderedCss.publicPage(mvc);
        assertThat(css)
                .containsPattern("(?s)@media \\(min-width: 60em\\) \\{\\s*\\.digest__body \\{.*?"
                        + "\\.digest__body--split \\{\\s*grid-template-columns: 18\\.75rem minmax\\(0, 1fr\\);.*?"
                        + "\\.digest-contents \\{\\s*position: sticky;");
        assertThat(RenderedCss.withoutMedia(css)).doesNotContain("position: sticky");
        assertThat(RenderedCss.rule(css, ".digest__body")).contains("grid-template-columns: minmax(0, 1fr);");
        assertThat(RenderedCss.rule(
                        css,
                        ".intro-detail:not([open]) .intro-detail__close,\n.intro-detail[open] .intro-detail__open"))
                .contains("display: none;");
    }
}
