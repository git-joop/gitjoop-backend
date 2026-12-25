package com.gitjoop.web.pages;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.gitjoop.core.sample.RepoPageSamples;
import com.gitjoop.core.view.DescriptionChangeView;
import com.gitjoop.core.view.IntroArticleView;
import com.gitjoop.core.view.IntroLogView;
import com.gitjoop.core.view.RepoPageView;
import com.gitjoop.core.view.SimilarRepoView;
import com.gitjoop.web.WebSliceTest;
import com.gitjoop.web.rules.RenderedCss;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.stream.Stream;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;

/** FE-018·FE-036 수용 기준: W10 레포 상세(04 §7.7·§8.3, DESIGN.md §11.5)를 RepoPageSamples 시나리오로 그린다. */
@WebSliceTest
class RepoPageTest {

    @Autowired
    MockMvc mvc;

    final RepoPageSamples samples = new RepoPageSamples("https://gitjoop.test");

    String html(String scenario) throws Exception {
        return mvc.perform(get(ArchivePageProbeController.PATH + "repo").param("scenario", scenario))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
    }

    Element main(String scenario) throws Exception {
        Element main = Jsoup.parse(html(scenario)).selectFirst("main");
        assertThat(main).isNotNull();
        return main;
    }

    static Stream<String> scenarios() {
        return RepoPageSamples.SCENARIOS.stream();
    }

    static List<String> sectionTitles(Element main) {
        return main.select("h2").eachText();
    }

    @Test
    void 레포_설명이_있으면_구역이_04_7_7_순서와_문구다() throws Exception {
        RepoPageView repo = samples.repoPage("repo");
        Element main = main("repo");
        assertThat(sectionTitles(main))
                .containsExactly("쉽게 설명하면", "주요 기능", "어떤 레포인가요", "왜 주목받나요?", "레포 정보", "설명 변경 내역", "깃줍 소개 기록", "비슷한 레포");
        assertThat(main.select("section.repo-about > h3").eachText())
                .containsExactly("무엇을 하나요", "어떻게 동작하나요", "누구에게 맞나요");
        Element head = main.selectFirst("section.repo-head > .wrap");
        assertThat(head.children())
                .extracting(e -> e.classNames().iterator().next())
                .containsExactly(
                        "repo-head__back", "repo-image", "repo-head__name", "repo-head__title", "repo-head__actions");
        assertThat(head.child(0).text()).isEqualTo("레포 아카이브로");
        assertThat(head.selectFirst("a").attr("href")).isEqualTo("/archive");
        assertThat(head.selectFirst(".repo-head__name").text()).isEqualTo(repo.fullName());
        assertThat(head.select(".repo-head__name b").text()).isEqualTo(repo.name());
        assertThat(main.select("h1").eachText()).containsExactly(repo.headline());
        assertThat(repo.headline()).isEqualTo(repo.intro().card().hook());
        assertThat(head.select(".repo-head__meta > span").eachText())
                .containsExactly(
                        repo.language(),
                        "스타 " + repo.info().starsLabel(),
                        repo.categoryLabel(),
                        "#linter #javascript #typescript");
        assertThat(head.select(".lang-dot.lang-dot--" + repo.languageTone() + "[aria-hidden=true]"))
                .hasSize(1);
        Element github = head.selectFirst("a.button");
        assertThat(github.text()).isEqualTo("GitHub에서 보기");
        assertThat(github.attr("href")).isEqualTo(repo.githubUrl());
        assertThat(main.select("ul.repo-features > li").eachText())
                .containsExactlyElementsOf(repo.description().features());
        assertThat(main.select("section.repo-about figure.detail-flow li.detail-flow__step"))
                .hasSize(repo.description().flow().size());
        assertThat(main.select("section.repo-about code").eachText()).contains("npm i -D turbo-lint");
        assertThat(main.select("section.repo-about strong").eachText()).contains("turbo-lint");
    }

    @Test
    void 정보는_dl이고_설명이_있으면_설명_고친_날까지_보인다() throws Exception {
        RepoPageView repo = samples.repoPage("repo");
        Element dl = main("repo").selectFirst("dl.info-list");
        assertThat(dl.select("dt").eachText()).containsExactly("별", "언어", "라이선스", "처음 소개", "설명 고친 날");
        assertThat(dl.select("dd").eachText())
                .containsExactly(
                        repo.info().starsLabel() + " " + repo.info().starsAsOfLabel(),
                        repo.info().language(),
                        repo.info().licenseLabel(),
                        repo.info().firstIntroLabel(),
                        repo.info().descriptionDateLabel());
        assertThat(dl.selectFirst(".info-list__note").text())
                .isEqualTo(repo.info().starsAsOfLabel());
    }

    /** BE-103 (F-013): 값이 없는 정보 줄은 그리지 않고 {@code —}도 쓰지 않는다. */
    @Test
    void 별_언어_라이선스를_모르면_정보에_그_줄이_없고_대시도_없다() throws Exception {
        Element main = main("no-meta");
        assertThat(main.select("dl.info-list dt").eachText()).containsExactly("처음 소개", "설명 고친 날");
        assertThat(main.text()).doesNotContain("—");
    }

    @Test
    void 설명_변경_내역은_최신순이고_맨_아래가_처음_쓴_줄이다() throws Exception {
        RepoPageView repo = samples.repoPage("repo-rewritten");
        Elements rows = main("repo-rewritten").select("ul.change-list > li");
        assertThat(rows.eachText())
                .containsExactlyElementsOf(repo.changes().stream()
                        .map(c -> c.dateLabel() + " " + c.text())
                        .toList());
        assertThat(rows.select(".change-list__date").eachText())
                .containsExactlyElementsOf(repo.changes().stream()
                        .map(DescriptionChangeView::dateLabel)
                        .toList());
        assertThat(rows.last().text()).endsWith("깃줍이 이 레포 설명을 처음 썼어요.");
        assertThat(main("repo").select("ul.change-list > li").eachText())
                .containsExactly("2026년 11월 20일 깃줍이 이 레포 설명을 처음 썼어요.");
    }

    @Test
    void 레포_설명이_없으면_주요_기능_어떤_레포인가요_변경_내역_분류_설명_고친_날이_없다() throws Exception {
        RepoPageView repo = samples.repoPage("repo-no-description");
        Element main = main("repo-no-description");
        assertThat(sectionTitles(main)).containsExactly("쉽게 설명하면", "왜 주목받나요?", "레포 정보", "깃줍 소개 기록", "비슷한 레포");
        assertThat(main.text()).doesNotContain("주요 기능", "어떤 레포인가요", "설명 변경 내역", "설명 고친 날", "개발 도구");
        assertThat(main.select(".repo-head__tag, ul.repo-features, section.repo-about, ul.change-list"))
                .isEmpty();
        assertThat(main.select("h1").text()).isEqualTo(repo.headline());
    }

    @Test
    void 전체_소개도_레포_설명도_없으면_이름이_h1_하나이고_설명_구역과_펼치기가_없다() throws Exception {
        RepoPageView repo = samples.repoPage("repo-short-only");
        Element main = main("repo-short-only");
        assertThat(sectionTitles(main)).containsExactly("레포 정보", "깃줍 소개 기록", "비슷한 레포");
        assertThat(main.text()).doesNotContain("가장 최근 자세한 분석", "그날 쓴 분석 펼치기", "자세한 분석 펼치기");
        assertThat(main.select("details, .repo-head__name, .repo-latest, .repo-body__about"))
                .isEmpty();
        assertThat(main.select("h1").eachText()).containsExactly(repo.fullName());
        assertThat(main.selectFirst("section.repo-head").text()).containsOnlyOnce(repo.fullName());
    }

    @Test
    void 전체_소개가_없고_레포_설명만_있으면_한_문장_설명이_h1이고_쉬운_설명이_없다() throws Exception {
        RepoPageView repo = samples.repoPage("repo");
        Element main = main("description-only");
        assertThat(main.select("h1").eachText()).containsExactly(repo.summary());
        assertThat(main.selectFirst(".repo-head__name").text()).isEqualTo(repo.fullName());
        assertThat(sectionTitles(main)).containsExactly("주요 기능", "어떤 레포인가요", "레포 정보", "설명 변경 내역", "깃줍 소개 기록", "비슷한 레포");
    }

    @Test
    void 쉬운_설명은_details_밖에_문단마다_p다() throws Exception {
        List<String> paragraphs = samples.repoPage("repo").intro().card().easyParagraphs();
        Element easy = main("repo").selectFirst("section.intro-easy");
        assertThat(paragraphs).hasSizeGreaterThan(1);
        assertThat(easy.select("> p").eachText()).containsExactlyElementsOf(paragraphs);
        assertThat(easy.closest("details")).isNull();
    }

    @Test
    void 가장_최근_소개는_이유_상자_안내와_링크_접힌_자세한_분석_순서다() throws Exception {
        IntroArticleView latest = samples.repoPage("repo").intro();
        Element section = main("repo").selectFirst("section.repo-latest[aria-label=가장 최근 소개]");
        assertThat(section.children())
                .extracting(e -> e.classNames().iterator().next())
                .containsExactly("intro-reason", "repo-latest__note", "intro-detail");
        Element reason = section.child(0);
        assertThat(reason.select("> h2").text()).isEqualTo("왜 주목받나요?");
        assertThat(reason.select("> p").eachText())
                .containsExactly(latest.card().reason(), "근거: " + latest.card().evidenceText());
        Element note = section.child(1);
        assertThat(note.text()).isEqualTo(latest.dayNote() + " 그날 소개 보기");
        assertThat(note.closest("details")).isNull();
        assertThat(note.select("a").attr("href"))
                .isEqualTo(latest.dayUrl())
                .matches("/archive/\\d{4}-\\d{2}-\\d{2}#.+");
        Element details = section.child(2);
        assertThat(details.hasAttr("open")).isFalse();
        assertThat(details.select("> summary .intro-detail__open").text()).isEqualTo("자세한 분석 펼치기");
        assertThat(details.select("> summary .intro-detail__close").text()).isEqualTo("자세한 분석 접기");
        assertThat(details.select("> p.detail-end > a[data-detail-close]").text())
                .isEqualTo("접기");
        assertThat(details.select("nav.detail-toc")).hasSize(1);
        assertThat(details.select("section.detail-section"))
                .hasSize(latest.card().detailView().sections().size());
        assertThat(main("repo").text()).doesNotContain("날짜별 소개에서", "가장 최근 자세한 분석", "그날 쓴 분석 펼치기");
        assertThat(section.text())
                .doesNotContain("쉽게 설명하면", latest.card().hook(), latest.card().oneLiner());
        assertThat(latest.card().easyParagraphs())
                .isNotEmpty()
                .allSatisfy(p -> assertThat(section.text()).doesNotContain(p));
    }

    @Test
    void 이유가_없는_줄글_분석이면_상자_없이_안내와_줄글_펼치기만_있다() throws Exception {
        IntroArticleView latest = ArchivePageProbeController.proseDetailRepo(samples.repoPage("repo"))
                .intro();
        Element section = main("prose-detail").selectFirst("section.repo-latest");
        assertThat(latest.card().reason()).isNull();
        assertThat(section.children())
                .extracting(e -> e.classNames().iterator().next())
                .containsExactly("repo-latest__note", "intro-detail");
        assertThat(latest.card().detailView()).isNull();
        Element body = section.selectFirst("details .detail-body");
        assertThat(body.select("p.pre-line")).hasSize(1);
        assertThat(body.selectFirst("p.pre-line").wholeText())
                .isEqualTo(latest.card().detail());
        assertThat(section.select("nav.detail-toc, section.detail-section, figure.detail-flow"))
                .isEmpty();
        assertThat(section.select(".repo-latest__note a").attr("href")).isEqualTo(latest.dayUrl());
    }

    @Test
    void 이유도_자세한_분석도_없으면_쓴_날_안내와_링크만_있다() throws Exception {
        Element main = main("no-body");
        Element section = main.selectFirst("section.repo-latest");
        assertThat(section.children())
                .extracting(e -> e.classNames().iterator().next())
                .containsExactly("repo-latest__note");
        assertThat(section.text()).isEqualTo("안내 그날 소개 보기");
        assertThat(section.select("a").attr("href")).isEqualTo("/archive/2026-11-25#no--detail");
        assertThat(main.select("details")).isEmpty();
        assertThat(main.text()).doesNotContain("자세한 분석", "왜 주목받나요?");
    }

    @Test
    void 비슷한_레포가_0개면_그_카드만_없다() throws Exception {
        Element main = main("no-similar");
        assertThat(main.select(".repo-body__similar, .similar-list")).isEmpty();
        assertThat(sectionTitles(main)).contains("레포 정보", "깃줍 소개 기록").doesNotContain("비슷한 레포");
    }

    @Test
    void 별_언어_분류_토픽이_모두_없으면_머리_작은_글자_줄이_없다() throws Exception {
        assertThat(main("no-meta").select("section.repo-head p.repo-head__meta"))
                .isEmpty();
    }

    @Test
    void 언어_분류_토픽_중_하나라도_있으면_머리_작은_글자_줄이_있다() throws Exception {
        assertThat(main("topics-only").select("section.repo-head p.repo-head__meta"))
                .hasSize(1);
        assertThat(main("repo-no-description").select("section.repo-head p.repo-head__meta"))
                .as("언어·토픽만")
                .hasSize(1);
    }

    @Test
    void 언어가_없으면_언어_점도_없다() throws Exception {
        assertThat(main("topics-only").select(".lang-dot")).isEmpty();
    }

    @Test
    void 이미지가_있으면_2대1_그대로_그리고_머리_타일이_없다() throws Exception {
        RepoPageView repo = samples.repoPage("repo");
        Element main = main("repo");
        Elements images = main.select("img.repo-image");
        assertThat(images).hasSize(1);
        Element img = images.first();
        assertThat(img.attr("src"))
                .startsWith("/repo-images/")
                .isEqualTo(repo.image().url());
        assertThat(img.attr("width")).isEqualTo(String.valueOf(repo.image().width()));
        assertThat(img.attr("height")).isEqualTo(String.valueOf(repo.image().height()));
        assertThat(img.attr("alt")).isEqualTo("acme/turbo-lint 레포 이미지");
        assertThat(main.select("section.repo-head .tile")).isEmpty();
    }

    @Test
    void 이미지가_없으면_머리에_아무_그림도_타일도_없다() throws Exception {
        assertThat(main("repo-no-image").select("section.repo-head img, section.repo-head .tile"))
                .isEmpty();
    }

    @Test
    void 이미지_CSS는_폭만_묶고_높이를_묶거나_자르지_않는다() throws Exception {
        String css = RenderedCss.publicPage(mvc);
        String rule = RenderedCss.rule(css, ".repo-image");
        assertThat(RenderedCss.declaration(css, ".repo-image", "width")).isEqualTo("100%");
        assertThat(RenderedCss.declaration(css, ".repo-image", "max-width")).isEqualTo("640px");
        assertThat(RenderedCss.declaration(css, ".repo-image", "height")).isEqualTo("auto");
        assertThat(RenderedCss.declaration(css, ".repo-image", "aspect-ratio")).isEqualTo("2 / 1");
        assertThat(rule).doesNotContain("object-fit", "max-height", "min-height", "overflow");
        assertThat(css).doesNotContainPattern("\\.repo-image[^{]*\\{[^}]*(object-fit|max-height)");
    }

    @Test
    void 소개_기록은_최신순으로_표정_날짜_순위_한_줄_그날_소개_링크다() throws Exception {
        RepoPageView repo = samples.repoPage("repo");
        Elements rows = main("repo").select("ul.intro-log > li");
        assertThat(rows).hasSize(repo.log().size());
        for (int i = 0; i < rows.size(); i++) {
            IntroLogView entry = repo.log().get(i);
            Element row = rows.get(i);
            Element face = row.selectFirst("> .seat > img");
            assertThat(face.attr("src")).isEqualTo("/brand/svg/" + entry.face().file() + ".svg");
            assertThat(face.attr("alt")).isEqualTo(entry.face().alt());
            assertThat(face.parent().hasClass("seat--lead"))
                    .isEqualTo(entry.rankLabel().equals("1위"));
            assertThat(row.selectFirst(".rank-chip").hasClass("rank-chip--lead"))
                    .isEqualTo(entry.rankLabel().equals("1위"));
            assertThat(face.attr("width")).isEqualTo("60");
            assertThat(row.selectFirst(".intro-log__date").text()).isEqualTo(entry.dateLabel());
            assertThat(row.selectFirst(".intro-log__rank").text()).isEqualTo(entry.rankLabel());
            String line = entry.shortOnly() ? "짧은 소개만 보낸 날" : entry.line();
            assertThat(row.selectFirst(".intro-log__line").text()).isEqualTo(line);
            Element day = row.selectFirst("a.intro-log__day");
            assertThat(day.text()).isEqualTo("그날 소개 보기");
            assertThat(day.attr("href")).isEqualTo(entry.dayUrl());
        }
        assertThat(rows.select(".intro-log__line.muted").eachText()).containsOnly("짧은 소개만 보낸 날");
    }

    @Test
    void 비슷한_레포는_타일과_이름_링크다() throws Exception {
        RepoPageView repo = samples.repoPage("repo");
        Elements links = main("repo").select("ul.similar-list > li > a");
        assertThat(links.eachText())
                .containsExactlyElementsOf(repo.similar().stream()
                        .map(s -> s.tile().letter() + s.fullName())
                        .toList());
        assertThat(links.eachAttr("href"))
                .containsExactlyElementsOf(
                        repo.similar().stream().map(SimilarRepoView::pageUrl).toList());
        for (Element a : links) {
            assertThat(a.selectFirst(".tile.tile--small").attr("aria-hidden")).isEqualTo("true");
            assertThat(a.selectFirst(".tile").classNames()).containsExactly("tile", "tile--small");
            assertThat(a.attr("href")).endsWith("/" + a.select("b").text());
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("scenarios")
    void 레포_나이와_소개_횟수와_script가_없다(String scenario) throws Exception {
        String html = html(scenario);
        Element main = Jsoup.parse(html).selectFirst("main");
        assertThat(main.text()).doesNotContain("생긴 지", "소개 횟수", "번 소개", "회 소개");
        // BE-081: 다시 돌아온 소개 날의 기록 한 줄(돌아온 안내 "N번째로 탑10에 돌아왔어요.")만 빼고 횟수 글자가 없다
        assertThat(main.text()).doesNotContainPattern("[0-9]+번(?!째로 탑10에 돌아왔어요)");
        assertThat(Jsoup.parse(html).select("script").eachAttr("src")).containsExactly("/js/detail.js");
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("scenarios")
    void 땅굴_머리_띠와_땅_띠가_있고_h1은_하나이며_링크_글에_화살표가_없다(String scenario) throws Exception {
        Document doc = Jsoup.parse(html(scenario));
        assertThat(doc.body().classNames()).containsExactly("burrow", "burrow--read");
        assertThat(doc.select("main h1")).hasSize(1);
        assertThat(doc.selectFirst("main > .burrow-head").nextElementSibling().hasClass("scene--strip"))
                .isTrue();
        assertThat(doc.select("a").eachText())
                .allSatisfy(text -> assertThat(text).doesNotContain("→", "←", "↗"));
        assertThat(doc.select(".repo-body > *"))
                .extracting(e -> e.className().replaceAll(".*(repo-body__\\w+).*", "$1"))
                .containsExactlyElementsOf(
                        samples.repoPage(scenario).hasAbout()
                                ? List.of("repo-body__about", "repo-body__info", "repo-body__log", "repo-body__similar")
                                : List.of("repo-body__info", "repo-body__log", "repo-body__similar"));
    }

    @Test
    void 큰_제목은_40em부터_최대_48rem이다() throws Exception {
        String wide = RenderedCss.minWidth(RenderedCss.publicPage(mvc), "40em");
        assertThat(RenderedCss.declaration(wide, ".burrow-head .repo-head__title", "max-width"))
                .isEqualTo("48rem");
    }

    @Test
    void 넓은_화면_두_칸은_60em부터이고_가운데_줄이_1fr이다() throws Exception {
        String css = RenderedCss.publicPage(mvc);
        assertThat(RenderedCss.declaration(css, ".repo-body", "padding-bottom")).isEqualTo("var(--space-7)");
        assertThat(css)
                .as("땅 띠 아래 간격은 공통 규칙(.burrow-head + .scene--strip)만 쓴다")
                .doesNotContainPattern("\\.repo-body \\{[^}]*padding(-block|-top)?:");
        String wide = css.substring(css.lastIndexOf("@media (min-width: 60em)"));
        assertThat(wide)
                .containsPattern("\\.repo-body \\{\\s*grid-template-columns: minmax\\(0, 1fr\\) 21\\.25rem;\\s*"
                        + "grid-template-rows: auto 1fr auto;[^}]*gap: 2\\.5rem 72px;")
                .containsPattern(
                        "\\.repo-body__similar \\{\\s*grid-column: 2;\\s*grid-row: 2 / span 2;\\s*align-self: start;");
        assertThat(wide)
                .as("설명 덩어리가 없으면 소개 기록이 왼쪽 칸 맨 위")
                .containsPattern("\\.repo-body__info:first-child ~ \\.repo-body__log \\{\\s*grid-row: 1 / span 3;");
        assertThat(RenderedCss.declaration(css, ".info-list__row", "grid-template-columns"))
                .isEqualTo("6rem minmax(0, 1fr)");
        assertThat(RenderedCss.rule(css, ".info-list dd")).doesNotContain("font-weight", "text-align");
        assertThat(RenderedCss.declaration(css, ".repo-about h3", "font-size")).isEqualTo("1.1875rem");
    }
}
