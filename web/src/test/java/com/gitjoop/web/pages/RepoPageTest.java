package com.gitjoop.web.pages;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.gitjoop.core.sample.RepoPageSamples;
import com.gitjoop.core.view.IntroArticleView;
import com.gitjoop.core.view.IntroDayView;
import com.gitjoop.core.view.IntroLogView;
import com.gitjoop.core.view.RepoCardView;
import com.gitjoop.core.view.RepoPageView;
import com.gitjoop.core.view.SimilarRepoView;
import com.gitjoop.web.WebSliceTest;
import com.gitjoop.web.rules.RenderedCss;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;

/** FE-018·FE-036·FE-047·FE-051·FE-054·FE-055·FE-059 수용 기준: W10 레포 상세(04 §7.7·§8.3, DESIGN.md §11.5)를 RepoPageSamples 시나리오로 그린다. */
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
                .containsExactly("쉽게 설명하면", "왜 주목받나요?", "깃줍 소개 기록", "저장소 정보", "소개한 날", "비슷한 저장소");
        Element head = main.selectFirst("section.repo-head > .wrap");
        assertThat(head.children())
                .extracting(e -> e.classNames().iterator().next())
                .containsExactly(
                        "repo-head__back", "repo-head__name", "repo-head__title", "repo-image", "repo-head__actions");
        assertThat(head.child(0).text()).isEqualTo("저장소 아카이브로");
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
    }

    static Stream<String> scenariosWithOldAndMissingArticles() {
        return Stream.concat(scenarios(), Stream.of("prose-detail", "no-body", "description-only"));
    }

    /** FE-054 (F-013, DEC-52): 소개 글이 옛 형식이거나 줄글이거나 없어도 레포 설명 구역을 그리지 않는다. */
    @ParameterizedTest(name = "{0}")
    @MethodSource("scenariosWithOldAndMissingArticles")
    void 어느_레포에도_레포_설명_구역이_없다(String scenario) throws Exception {
        Element main = main(scenario);
        assertThat(main.select("h1, h2, h3, h4").eachText()).doesNotContain("주요 기능", "어떤 저장소인가요", "무엇을 하나요");
        assertThat(main.text()).as("FE-055").doesNotContain("설명 변경 내역", "설명 고친 날", "처음 썼어요");
        assertThat(main.select("[class*=change-list]")).isEmpty();
        assertThat(main.select(".repo-body__about > *")).allMatch(e -> e.is("section.repo-intro"));
    }

    /** FE-054 (DESIGN.md §11.5 "W10 배치"): 소개 글이 없으면 소개 기록이 본문의 첫 구역이다. */
    @Test
    void 레포_설명만_있으면_설명_덩어리가_없고_소개_기록이_본문의_첫_구역이다() throws Exception {
        Element main = main("description-only");
        assertThat(main.select(".repo-body__about")).isEmpty();
        Element first = main.selectFirst(".repo-body").child(0);
        assertThat(first.className()).isEqualTo("repo-body__main");
        assertThat(first.children()).hasSize(1);
        assertThat(first.child(0).selectFirst("h2").text()).isEqualTo("깃줍 소개 기록");
        assertThat(main.select(".repo-head__tag").text()).as("레포 설명이 있는 레포").isEqualTo("개발 도구");
    }

    @Test
    void 정보는_dl이고_별_언어_라이선스_처음_소개만_있다() throws Exception {
        RepoPageView repo = samples.repoPage("repo");
        Element dl = main("repo").selectFirst("dl.info-list");
        assertThat(dl.select("dt").eachText()).containsExactly("별", "언어", "라이선스", "처음 소개");
        assertThat(dl.select("dd").eachText())
                .containsExactly(
                        repo.info().starsLabel() + " " + repo.info().starsAsOfLabel(),
                        repo.info().language(),
                        repo.info().licenseLabel(),
                        repo.info().firstIntroLabel());
        assertThat(dl.selectFirst(".info-list__note").text())
                .isEqualTo(repo.info().starsAsOfLabel());
    }

    /** BE-103 (F-013): 값이 없는 정보 줄은 그리지 않고 {@code —}도 쓰지 않는다. */
    @Test
    void 별_언어_라이선스를_모르면_정보에_그_줄이_없고_대시도_없다() throws Exception {
        Element main = main("no-meta");
        assertThat(main.select("dl.info-list dt").eachText()).containsExactly("처음 소개");
        assertThat(main.text()).doesNotContain("—");
    }

    @Test
    void 레포_설명이_없으면_분류가_없다() throws Exception {
        RepoPageView repo = samples.repoPage("repo-no-description");
        Element main = main("repo-no-description");
        assertThat(sectionTitles(main))
                .containsExactly("쉽게 설명하면", "왜 주목받나요?", "깃줍 소개 기록", "저장소 정보", "소개한 날", "비슷한 저장소");
        assertThat(main.text()).doesNotContain("개발 도구");
        assertThat(main.select(".repo-head__tag")).isEmpty();
        assertThat(main.select("h1").text()).isEqualTo(repo.headline());
    }

    @Test
    void 전체_소개도_레포_설명도_없으면_이름이_h1_하나이고_설명_구역과_소개_글이_없다() throws Exception {
        RepoPageView repo = samples.repoPage("repo-short-only");
        Element main = main("repo-short-only");
        assertThat(sectionTitles(main)).containsExactly("깃줍 소개 기록", "저장소 정보", "비슷한 저장소");
        assertThat(main.text()).doesNotContain("가장 최근 자세한 분석", "펼치기", "접기");
        assertThat(main.select("details, .repo-head__name, .repo-intro, .repo-body__about"))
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
        assertThat(sectionTitles(main)).containsExactly("깃줍 소개 기록", "저장소 정보", "비슷한 저장소");
    }

    /** 04 §7.7: 화면은 {@code intro.easyParagraphs}를 쓴다. version 2 글은 첫 문단뿐이고 그 전 글은 전부다. */
    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"repo", "repo-dated"})
    void 쉬운_설명은_소개_글의_첫_요소이고_문단마다_p다(String scenario) throws Exception {
        IntroArticleView intro = samples.repoPage(scenario).intro();
        Element easy = main(scenario).selectFirst("section.repo-intro").child(0);
        assertThat(easy.is("div.intro-easy")).isTrue();
        assertThat(easy.select("> h2").text()).isEqualTo("쉽게 설명하면");
        assertThat(intro.card().easyParagraphs()).hasSizeGreaterThan(1);
        assertThat(easy.select("> p").eachText())
                .containsExactlyElementsOf(intro.easyParagraphs())
                .hasSize(
                        scenario.equals("repo")
                                ? 1
                                : intro.card().easyParagraphs().size());
    }

    @Test
    void 소개_글은_쉬운_설명_이유_상자_자세한_분석_안내와_링크_순서이고_접히지_않는다() throws Exception {
        IntroArticleView latest = samples.repoPage("repo").intro();
        Element main = main("repo");
        Element section = main.selectFirst("section.repo-intro[aria-label=소개 글]");
        assertThat(section.children())
                .extracting(e -> e.classNames().iterator().next())
                .containsExactly("intro-easy", "intro-reason", "detail-body", "repo-intro__note", "repo-intro__days");
        Element reason = section.child(1);
        assertThat(reason.select("> h2").text()).isEqualTo("왜 주목받나요?");
        assertThat(reason.select("> p").eachText())
                .containsExactly(latest.card().reason(), "근거: " + latest.card().evidenceText());
        Element note = section.child(3);
        assertThat(note.text()).isEqualTo(latest.dayNote() + " 그날 소개 보기");
        assertThat(note.select("a").attr("href"))
                .isEqualTo(latest.dayUrl())
                .matches("/archive/\\d{4}-\\d{2}-\\d{2}#.+");
        assertThat(section.closest("details")).isNull();
        assertThat(section.select("details")).isEmpty();
        assertThat(section.select("> .detail-body > section.detail-section"))
                .hasSize(latest.card().detailView().sections().size());
        assertThat(main.text()).doesNotContain("날짜별 소개에서", "가장 최근 자세한 분석");
        assertThat(section.text())
                .doesNotContain(latest.card().hook(), latest.card().oneLiner());
    }

    /** F-041 (DEC-51): 근거는 다시 돌아온 소개와 DEC-51 전 글에만 있다. */
    @Test
    void 근거가_없는_이유는_상자만_있고_근거_줄이_없다() throws Exception {
        Element reason = main("no-evidence").selectFirst("section.repo-intro > .intro-reason");
        assertThat(reason).isNotNull();
        assertThat(reason.select("> h2").text()).isEqualTo("왜 주목받나요?");
        assertThat(reason.select("> p").eachText())
                .containsExactly(samples.repoPage("repo").intro().card().reason());
        assertThat(reason.text()).doesNotContain("근거");
    }

    @Test
    void 이유가_없는_줄글_분석이면_상자_없이_줄글과_안내만_있다() throws Exception {
        IntroArticleView latest = ArchivePageProbeController.proseDetailRepo(samples.repoPage("repo"))
                .intro();
        Element section = main("prose-detail").selectFirst("section.repo-intro");
        assertThat(latest.card().reason()).isNull();
        assertThat(section.children())
                .extracting(e -> e.classNames().iterator().next())
                .containsExactly("detail-body", "repo-intro__note", "repo-intro__days");
        assertThat(latest.card().detailView()).isNull();
        Element body = section.child(0);
        assertThat(body.children()).hasSize(1);
        assertThat(body.selectFirst("> p.pre-line").wholeText())
                .isEqualTo(latest.card().detail());
        assertThat(section.select("nav, section.detail-section, figure.detail-flow"))
                .isEmpty();
        assertThat(section.select(".repo-intro__note a").attr("href")).isEqualTo(latest.dayUrl());
    }

    @Test
    void 이유도_자세한_분석도_없으면_쓴_날_안내와_링크만_있다() throws Exception {
        Element main = main("no-body");
        Element section = main.selectFirst("section.repo-intro");
        assertThat(section.children())
                .extracting(e -> e.classNames().iterator().next())
                .containsExactly("repo-intro__note", "repo-intro__days");
        assertThat(section.text()).isEqualTo("안내 그날 소개 보기 다른 날 소개 보기");
        assertThat(section.select("a").eachAttr("href"))
                .containsExactly("/archive/2026-11-25#no--detail", "#intro-days");
        assertThat(main.select(".detail-body")).isEmpty();
        assertThat(main.text()).doesNotContain("자세한 분석", "왜 주목받나요?");
    }

    @Test
    void 비슷한_레포가_0개면_그_카드만_없다() throws Exception {
        Element main = main("no-similar");
        assertThat(main.select(".similar-list")).isEmpty();
        assertThat(main.select(".repo-body__side > section.repo-card > h2").eachText())
                .containsExactly("저장소 정보", "소개한 날");
        assertThat(sectionTitles(main)).contains("저장소 정보", "깃줍 소개 기록").doesNotContain("비슷한 저장소");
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
        assertThat(img.attr("alt")).isEqualTo("acme/turbo-lint 저장소 이미지");
        assertThat(main.select("section.repo-head .tile")).isEmpty();
    }

    @Test
    void 이미지가_없으면_머리에_아무_그림도_타일도_없다() throws Exception {
        assertThat(main("repo-no-image").select("section.repo-head img, section.repo-head .tile"))
                .isEmpty();
    }

    /** FE-059 (F-013, DEC-58): 이미지가 없으면 큰 제목 바로 다음이 버튼 줄이고 빈 요소가 없다. */
    @Test
    void 이미지가_없으면_큰_제목_바로_다음이_버튼_줄이다() throws Exception {
        Element head = main("repo-no-image").selectFirst("section.repo-head > .wrap");
        assertThat(head.children())
                .extracting(e -> e.classNames().iterator().next())
                .containsExactly("repo-head__back", "repo-head__name", "repo-head__title", "repo-head__actions");
        assertThat(head.children()).allMatch(Element::hasText);
    }

    /** FE-059 (DESIGN.md §11.5 "W10 머리"): 이미지 아래 간격은 24px이다. */
    @Test
    void 이미지_아래_간격은_24px이다() throws Exception {
        String css = RenderedCss.publicPage(mvc);
        String margin = RenderedCss.declaration(css, ".repo-image", "margin");
        assertThat(RenderedCss.resolve(margin, RenderedCss.rootVariables(css))).isEqualTo("0 0 24px");
    }

    /** FE-059 (DESIGN.md §11.5 "W10 배치"): 선은 소개 글 바로 다음 구역에만 걸리고, 소개 글이 없으면 걸리는 구역이 없다. */
    @ParameterizedTest(name = "{0}")
    @MethodSource("scenariosWithOldAndMissingArticles")
    void 소개_글이_있을_때만_소개_기록_위에_구분선이_하나_있다(String scenario) throws Exception {
        Elements ruled = main(scenario).select(".repo-body__about + .section");
        if (hasArticle(scenario)) {
            assertThat(ruled).hasSize(1);
            assertThat(ruled.select("> h2").text()).isEqualTo("깃줍 소개 기록");
        } else {
            assertThat(ruled).isEmpty();
        }
    }

    private boolean hasArticle(String scenario) {
        return switch (scenario) {
            case "description-only" -> false;
            case "prose-detail", "no-body" -> true;
            default -> samples.repoPage(scenario).hasAbout();
        };
    }

    @Test
    void 소개_기록_위_구분선은_1px이고_선_아래_간격은_48px이다() throws Exception {
        String css = RenderedCss.publicPage(mvc);
        String target = ".repo-body__about + .section";
        assertThat(RenderedCss.declaration(css, target, "border-top"))
                .isEqualTo("var(--border-thin) solid var(--card-line)");
        String padding = RenderedCss.declaration(css, target, "padding-top");
        assertThat(RenderedCss.resolve(padding, RenderedCss.rootVariables(css))).isEqualTo("48px");
        assertThat(RenderedCss.rule(css, ".repo-body .section")).doesNotContain("border", "padding");
    }

    /** FE-059 (DEC-58): 카드 사이는 폭과 상관없이 40px이라 미디어 쿼리에서 다시 정하지 않는다. */
    @Test
    void 카드_사이는_미디어_쿼리에서_바뀌지_않는다() throws Exception {
        String css = RenderedCss.withoutComments(RenderedCss.publicPage(mvc));
        assertThat(Pattern.compile("\\.repo-body__side(?![\\w-])").matcher(css).results())
                .hasSize(1);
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

    static Stream<String> withIntroDays() {
        return scenarios()
                .filter(s ->
                        new RepoPageSamples("https://gitjoop.test").repoPage(s).hasIntroDays());
    }

    /** FE-051 (F-013, DEC-50): 전체 소개가 2번 이상이면 레포 정보 바로 다음이 소개한 날 카드다. */
    @ParameterizedTest(name = "{0}")
    @MethodSource("withIntroDays")
    void 소개한_날_카드는_레포_정보_다음이고_비슷한_레포_앞이다(String scenario) throws Exception {
        Element main = main(scenario);
        Elements cards = main.select(".repo-body__side > section.repo-card");
        assertThat(cards.select("> h2").eachText()).containsExactly("저장소 정보", "소개한 날", "비슷한 저장소");
        assertThat(cards.get(1).id()).isEqualTo("intro-days");
        assertThat(cards.get(1).classNames()).containsExactly("repo-card", "intro-days");
        assertThat(main.select("section.intro-days")).hasSize(1);
    }

    /** FE-051: 날짜 줄은 최신순 전부이고, 보고 있는 날만 링크가 아닌 글자다. */
    @ParameterizedTest(name = "{0}")
    @MethodSource("withIntroDays")
    void 소개한_날_줄은_보고_있는_날만_글자이고_다른_날은_줄_전체가_링크다(String scenario) throws Exception {
        List<IntroDayView> days = samples.repoPage(scenario).introDays();
        Element card = main(scenario).selectFirst("#intro-days");
        Elements items = card.select("ul.intro-days__list > li");
        assertThat(items).hasSameSizeAs(days);
        for (int i = 0; i < days.size(); i++) {
            IntroDayView day = days.get(i);
            assertThat(items.get(i).children()).hasSize(1);
            Element row = items.get(i).child(0);
            assertThat(row.select("> .intro-days__date").text()).isEqualTo(day.label());
            if (day.current()) {
                assertThat(row.is("span.intro-days__row.intro-days__row--current[aria-current=true]"))
                        .isTrue();
                assertThat(row.text()).isEqualTo(day.label() + " 보는 중");
                assertThat(items.get(i).select("a, [href], svg")).isEmpty();
            } else {
                assertThat(row.is("a.intro-days__row")).isTrue();
                assertThat(row.attr("href")).isEqualTo(day.url()).doesNotContain("#");
                assertThat(row.text()).isEqualTo(day.label());
                assertThat(row.select("> svg.icon--chevron[aria-hidden=true]")).hasSize(1);
                assertThat(row.hasClass("intro-days__row--current")).isFalse();
            }
        }
        assertThat(card.select("[aria-current]").eachText())
                .containsExactlyElementsOf(days.stream()
                        .filter(IntroDayView::current)
                        .map(d -> d.label() + " 보는 중")
                        .toList())
                .hasSize(1);
        assertThat(card.text()).containsOnlyOnce("보는 중");
    }

    @Test
    void 보고_있는_날은_주소의_날짜를_따른다() throws Exception {
        assertThat(main("repo")
                        .select("#intro-days [aria-current] .intro-days__date")
                        .text())
                .isEqualTo("2026년 11월 25일");
        assertThat(main("repo-dated")
                        .select("#intro-days [aria-current] .intro-days__date")
                        .text())
                .isEqualTo("2026년 11월 20일");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"repo", "repo-dated", "repo-no-description"})
    void 소개한_날이_5개_이하면_더_보기가_없다(String scenario) throws Exception {
        assertThat(samples.repoPage(scenario).introDays()).hasSizeBetween(2, 5);
        Element main = main(scenario);
        assertThat(main.select("details, summary")).isEmpty();
        assertThat(main.text()).doesNotContain("더 보기");
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({"repo-many-days, false", "repo-many-days-dated, true"})
    void 소개한_날이_7개면_5개는_밖에_2개는_더_보기_안에_있다(String scenario, boolean open) throws Exception {
        RepoPageView repo = samples.repoPage(scenario);
        assertThat(repo.introDays()).hasSize(7);
        Element card = main(scenario).selectFirst("#intro-days");
        assertThat(card.children()).extracting(Element::tagName).containsExactly("h2", "ul", "details");
        assertThat(card.select("> ul .intro-days__date").eachText())
                .containsExactlyElementsOf(repo.introDays().subList(0, 5).stream()
                        .map(IntroDayView::label)
                        .toList());
        Element more = card.child(2);
        assertThat(more.classNames()).containsExactly("intro-days__more");
        assertThat(more.hasAttr("open")).isEqualTo(open);
        assertThat(more.children()).extracting(Element::tagName).containsExactly("summary", "ul");
        assertThat(more.select(".intro-days__date").eachText())
                .containsExactlyElementsOf(repo.introDays().subList(5, 7).stream()
                        .map(IntroDayView::label)
                        .toList());
        assertThat(more.select("[aria-current]")).hasSize(open ? 1 : 0);
        assertThat(more.text().contains("보는 중")).isEqualTo(open);
        Element summary = more.child(0);
        assertThat(summary.text()).isEqualTo("소개한 날 더 보기");
        assertThat(summary.select(".visually-hidden").text()).isEqualTo("소개한 날");
        assertThat(summary.select("svg.icon--chevron[aria-hidden=true]")).hasSize(1);
    }

    /** FE-051 (DEC-51): 본문 위에는 날짜도 날짜 선택도 없다. */
    @ParameterizedTest(name = "{0}")
    @MethodSource("scenarios")
    void 설명_덩어리의_첫_요소는_소개_글이고_그_앞에_날짜가_없다(String scenario) throws Exception {
        Element main = main(scenario);
        assertThat(main.text()).doesNotContain("소개한 날 고르기");
        Element about = main.selectFirst(".repo-body__about");
        if (about == null) {
            assertThat(scenario).isEqualTo("repo-short-only");
            return;
        }
        assertThat(about.child(0).is("section.repo-intro")).isTrue();
        assertThat(about.ownText()).isEmpty();
        assertThat(about.select("details, [aria-current]")).isEmpty();
        assertThat(about.child(0).child(0).is("div.intro-easy")).isTrue();
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("withIntroDays")
    void 다른_날_소개_보기는_안내_다음_문단에서_소개한_날_카드로_간다(String scenario) throws Exception {
        Element main = main(scenario);
        Element note = main.selectFirst("section.repo-intro > p.repo-intro__note");
        assertThat(note.select("a").eachText()).containsExactly("그날 소개 보기");
        Element days = note.nextElementSibling();
        assertThat(days.is("p.repo-intro__days.small")).isTrue();
        assertThat(days.nextElementSibling()).isNull();
        assertThat(days.text()).isEqualTo("다른 날 소개 보기");
        assertThat(days.select("> a").eachAttr("href")).containsExactly("#intro-days");
        assertThat(main.select("a[href^=#]")).hasSize(1);
        assertThat(main.select("[id]").eachAttr("id")).containsExactly("intro-days");
    }

    @Test
    void 전체_소개가_1번이면_소개_글의_끝은_안내와_그날_소개_보기뿐이다() throws Exception {
        IntroArticleView intro = samples.repoPage("repo-no-image").intro();
        Element section = main("repo-no-image").selectFirst("section.repo-intro");
        assertThat(section.children())
                .extracting(e -> e.classNames().iterator().next())
                .containsExactly("intro-easy", "intro-reason", "detail-body", "repo-intro__note");
        assertThat(section.lastElementChild().text()).isEqualTo(intro.dayNote() + " 그날 소개 보기");
    }

    @Test
    void 날짜를_담은_주소면_글이_모두_그날_것이고_접히지_않는다() throws Exception {
        RepoCardView shown = samples.repoPage("repo-dated").intro().card();
        RepoCardView newest = samples.repoPage("repo").intro().card();
        Element main = main("repo-dated");
        Element detail = main.selectFirst("section.repo-intro > .detail-body");
        assertThat(detail.closest("details")).isNull();
        assertThat(main.select("h1").text()).isEqualTo(shown.hook()).isNotEqualTo(newest.hook());
        assertThat(main.select(".repo-intro > .intro-easy > p").eachText())
                .containsExactlyElementsOf(shown.easyParagraphs())
                .isNotEqualTo(newest.easyParagraphs());
        assertThat(main.select(".repo-intro .intro-reason > p").first().text())
                .isEqualTo(shown.reason())
                .isNotEqualTo(newest.reason());
        assertThat(detail.select("section.detail-section > h3").eachText())
                .containsExactlyElementsOf(shown.detailView().sections().stream()
                        .map(s -> s.heading())
                        .toList());
        assertThat(detail.text()).contains("한 줄로 쓰는 린터예요.");
        assertThat(main.select(".repo-intro__note").text()).isEqualTo("11월 20일에 쓴 글이에요. 그날 소개 보기");
        assertThat(main.select(".repo-intro__note").first().closest("details")).isNull();
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"repo-no-image", "repo-short-only", "description-only"})
    void 전체_소개가_1번_이하면_소개한_날_카드와_다른_날_소개_보기가_없다(String scenario) throws Exception {
        Element main = main(scenario);
        assertThat(main.select("[class*=intro-days], .repo-intro__days, details, [id]"))
                .isEmpty();
        assertThat(sectionTitles(main)).doesNotContain("소개한 날");
        assertThat(main.text()).doesNotContain("소개한 날 고르기", "다른 날 소개 보기", "보는 중", "더 보기");
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("scenarios")
    void 소개_글과_자세한_분석에_앵커와_펼치기가_없고_빈_요소가_없다(String scenario) throws Exception {
        RepoPageView repo = samples.repoPage(scenario);
        Element main = main(scenario);
        assertThat(main.select(".repo-body__about [id], .repo-body__about[id], [id*=:]"))
                .isEmpty();
        assertThat(main.select("[id]").eachAttr("id"))
                .isEqualTo(repo.hasIntroDays() ? List.of("intro-days") : List.of());
        assertThat(main.select("details"))
                .hasSize(repo.olderIntroDays().isEmpty() ? 0 : 1)
                .allMatch(e -> e.hasClass("intro-days__more"));
        assertThat(main.text()).doesNotContain("펼치기", "접기", "목차");
        assertThat(main.select(
                        "div, section, details, ul, ol, li, figure, figcaption, pre, p, a, span:not([aria-hidden])"))
                .filteredOn(e -> e.closest(".scene, svg") == null)
                .allSatisfy(e -> assertThat(e.hasText() || !e.select("img, svg").isEmpty())
                        .as(e.outerHtml())
                        .isTrue());
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("scenarios")
    void 소개_기록은_전체_소개한_날만_날짜가_링크이고_링크_안에_링크가_없다(String scenario) throws Exception {
        String html = html(scenario);
        Elements rows = Jsoup.parse(html).select("ul.intro-log > li");
        List<IntroLogView> log = samples.repoPage(scenario).log();
        assertThat(rows).hasSameSizeAs(log);
        for (int i = 0; i < rows.size(); i++) {
            Elements date = rows.get(i).select(".intro-log__date");
            assertThat(date).hasSize(1);
            assertThat(date.first().tagName()).isEqualTo(log.get(i).introUrl() == null ? "span" : "a");
            if (log.get(i).introUrl() != null) {
                assertThat(date.attr("href")).isEqualTo(log.get(i).introUrl()).doesNotContain("#");
            }
            assertThat(rows.get(i).select("a.intro-log__day").eachText()).containsExactly("그날 소개 보기");
        }
        assertThat(nestedLinks(html)).isFalse();
    }

    @Test
    void 링크_안의_링크_검사는_겹친_링크를_잡는다() {
        assertThat(nestedLinks("<a href=\"/a\">날짜 <a href=\"/b\">그날</a></a>")).isTrue();
        assertThat(nestedLinks("<a href=\"/a\">날짜</a> <a href=\"/b\">그날</a>")).isFalse();
    }

    /** HTML 파서는 겹친 {@code <a>}를 풀어 버리므로 받은 글자에서 태그 순서로 본다. */
    static boolean nestedLinks(String html) {
        Matcher tag = Pattern.compile("<(/?)a(?=[\\s>])").matcher(html);
        boolean open = false;
        while (tag.find()) {
            boolean opening = tag.group(1).isEmpty();
            if (opening && open) {
                return true;
            }
            open = opening;
        }
        return false;
    }

    @Test
    void 줄_전체로_넓힌_날짜_링크_위에_그날_소개_보기가_있고_앵커_여백은_W9와_소개한_날_카드에만_있다() throws Exception {
        String css = RenderedCss.publicPage(mvc);
        assertThat(RenderedCss.declaration(css, ".intro-log__row", "position")).isEqualTo("relative");
        assertThat(RenderedCss.rule(css, "a.intro-log__date::after"))
                .contains("position: absolute;", "inset: 0;", "content: \"\";");
        assertThat(RenderedCss.rule(css, ".intro-log__day")).contains("position: relative;", "z-index: 1;");
        assertThat(RenderedCss.declaration(css, ".rank-item", "scroll-margin-top"))
                .isEqualTo("var(--space-5)");
        assertThat(RenderedCss.declaration(css, ".intro-days", "scroll-margin-top"))
                .isEqualTo("var(--space-5)");
        assertThat(css.split("scroll-margin-top", -1)).hasSize(3);
    }

    @Test
    void 소개한_날_줄은_seat_바탕과_ink_link_밑줄이고_누르는_높이가_2_75rem이다() throws Exception {
        String css = RenderedCss.publicPage(mvc);
        for (String target : List.of(".intro-days__row", ".intro-days__more > summary", ".repo-intro__days a")) {
            assertThat(RenderedCss.declaration(css, target, "min-height"))
                    .as(target)
                    .isEqualTo("2.75rem");
        }
        assertThat(RenderedCss.declaration(css, ".repo-intro__days a", "display"))
                .isEqualTo("inline-flex");
        assertThat(RenderedCss.rule(css, ".intro-days__row"))
                .contains("color: var(--ink-link);", "text-decoration: underline;")
                .doesNotContain("background", "font-weight");
        assertThat(RenderedCss.rule(css, ".intro-days__row--current"))
                .contains(
                        "background: var(--seat);",
                        "color: var(--on-paper);",
                        "font-weight: 700;",
                        "text-decoration: none;");
    }

    @Test
    void 옛_날짜_선택의_CSS가_남아_있지_않다() throws Exception {
        String css = RenderedCss.publicPage(mvc);
        assertThat(css).doesNotContain(".intro-days__link", ".intro-days > summary", ".intro-days[open]");
        assertThat(RenderedCss.rule(css, ".intro-days__list")).doesNotContain("width", "background", "border-radius");
        assertThat(css.split("(?m)^\\.intro-days__list \\{", -1)).hasSize(2);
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
        assertThat(Jsoup.parse(html).select("script")).isEmpty();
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
                .containsExactly("repo-body__main", "repo-body__side");
        assertThat(doc.select(".repo-body__main > *"))
                .extracting(Element::className)
                .containsExactlyElementsOf(
                        samples.repoPage(scenario).hasAbout()
                                ? List.of("repo-body__about", "section")
                                : List.of("section"));
        assertThat(doc.select(".repo-body__side > *")).allMatch(e -> e.is("section.repo-card"));
    }

    @Test
    void 큰_제목은_40em부터_최대_48rem이다() throws Exception {
        String wide = RenderedCss.minWidth(RenderedCss.publicPage(mvc), "40em");
        assertThat(RenderedCss.declaration(wide, ".burrow-head .repo-head__title", "max-width"))
                .isEqualTo("48rem");
    }

    @Test
    void 넓은_화면_두_칸은_60em부터이고_두_덩어리가_각자_위에서부터_쌓인다() throws Exception {
        String css = RenderedCss.publicPage(mvc);
        assertThat(RenderedCss.declaration(css, ".repo-body", "padding-bottom")).isEqualTo("var(--space-7)");
        assertThat(css)
                .as("땅 띠 아래 간격은 공통 규칙(.burrow-head + .scene--strip)만 쓴다")
                .doesNotContainPattern("\\.repo-body \\{[^}]*padding(-block|-top)?:");
        for (String block : List.of(".repo-body,\n.repo-body__main", ".repo-body__side")) {
            assertThat(RenderedCss.declaration(css, block, "display")).isEqualTo("grid");
            assertThat(RenderedCss.declaration(css, block, "grid-template-columns"))
                    .isEqualTo("minmax(0, 1fr)");
        }
        assertThat(RenderedCss.declaration(css, ".repo-body,\n.repo-body__main", "gap"))
                .isEqualTo("var(--space-7)");
        assertThat(RenderedCss.declaration(RenderedCss.minWidth(css, "40em"), ".repo-body,\n.repo-body__main", "gap"))
                .isEqualTo("3.5rem");
        assertThat(RenderedCss.declaration(css, ".repo-body__side", "gap")).isEqualTo("2.5rem");
        assertThat(RenderedCss.declaration(css, ".repo-body__side", "align-content"))
                .isEqualTo("start");
        assertThat(RenderedCss.rule(RenderedCss.minWidth(css, "60em"), ".repo-body")
                        .strip()
                        .split("\\s*;\\s*"))
                .containsExactly(
                        "grid-template-columns: minmax(0, 1fr) 21.25rem", "column-gap: 72px", "align-items: start");
        assertThat(RenderedCss.declaration(css, ".info-list__row", "grid-template-columns"))
                .isEqualTo("6rem minmax(0, 1fr)");
        assertThat(RenderedCss.rule(css, ".info-list dd")).doesNotContain("font-weight", "text-align");
        assertThat(css)
                .as("지운 구역의 CSS")
                .doesNotContain(
                        ".repo-about",
                        ".repo-features",
                        ".change-list",
                        ".repo-body__info",
                        ".repo-body__log",
                        ".repo-body__similar");
    }

    /** FE-055 (DESIGN.md §11.5 "W10 배치"): 보이는 순서가 문서 순서와 같도록 순서를 바꾸는 CSS가 없다. */
    @Test
    void 본문의_순서를_바꾸는_CSS가_없다() throws Exception {
        String css = RenderedCss.withoutComments(RenderedCss.publicPage(mvc));
        assertThat(reordering(css)).isEmpty();
        assertThat(reordering(".repo-body__main { order: 1; }")).hasSize(1);
        assertThat(reordering("@media (min-width: 60em) { .repo-body > .section { gap: 0; grid-row: 1 / span 2; } }"))
                .hasSize(1);
        assertThat(reordering(".repo-card { border: 0; } .home-board { order: 1; }"))
                .isEmpty();
    }

    /** 본문의 덩어리·구역·카드 규칙 중 {@code order}·{@code grid-row}·{@code grid-column}·{@code grid-area}를 쓰는 것. */
    private static List<String> reordering(String css) {
        return Pattern.compile("([^{}]+)\\{([^{}]*)}")
                .matcher(css)
                .results()
                .filter(r -> r.group(1).matches("(?s).*\\.(repo-body\\w*|repo-card|intro-days|section)(?![\\w-]).*"))
                .filter(r -> r.group(2).matches("(?s)(.*[;\\s])?(order|grid-(row|column|area)[a-z-]*)\\s*:.*"))
                .map(r -> r.group().strip())
                .toList();
    }
}
