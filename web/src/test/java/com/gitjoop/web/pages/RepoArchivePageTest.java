package com.gitjoop.web.pages;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.gitjoop.core.archive.ArchiveQueryService;
import com.gitjoop.core.archive.RepoArchiveQuery;
import com.gitjoop.core.sample.ArchiveSamples;
import com.gitjoop.core.sample.RepoArchiveSamples;
import com.gitjoop.core.view.ChipView;
import com.gitjoop.core.view.HighlightSpan;
import com.gitjoop.core.view.HitView;
import com.gitjoop.core.view.OptionView;
import com.gitjoop.core.view.PageLinkView;
import com.gitjoop.core.view.PagerView;
import com.gitjoop.core.view.RepoArchiveView;
import com.gitjoop.core.view.RepoRowView;
import com.gitjoop.core.view.TileView;
import com.gitjoop.web.WebSliceTest;
import com.gitjoop.web.rules.RenderedCss;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.function.UnaryOperator;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;

/**
 * FE-017·FE-041·FE-061·FE-064 수용 기준: W13 레포 아카이브 화면(04 §7.9·§8.3, DESIGN §11.7), W8 날짜별 소개 상자(04 §7.5), 머리·꼬리의 두 갈래 링크(04 §7.0). JS 없는 길만 본다
 * (03 §2 ①). 칩·페이지 주소가 다른 매개변수를 유지하는 규칙 자체는 core {@code RepoArchiveQueryTest}가 본다.
 */
@WebSliceTest
class RepoArchivePageTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    RepoArchiveQuery repoArchive;

    @Autowired
    ArchiveQueryService archive;

    final RepoArchiveSamples samples = new RepoArchiveSamples();

    Document render(RepoArchiveView view) throws Exception {
        given(repoArchive.archive(any(), any(), any(), any(), any())).willReturn(view);
        return open("/archive");
    }

    Document open(String path) throws Exception {
        return Jsoup.parse(mvc.perform(get(path))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8));
    }

    /** {@code /archive?q=pdf&cat=docs&lang=Go&sort=stars&page=2}에 서버가 주는 모양의 모델. */
    static RepoArchiveView chosen() {
        String base = "q=pdf&cat=docs&lang=Go&sort=stars";
        return new RepoArchiveView(
                "저장소 31개",
                "pdf",
                "Go",
                "stars",
                "docs",
                List.of(
                        new ChipView("전체", "42", "/archive?q=pdf&lang=Go&sort=stars", false),
                        new ChipView("문서·글", "31", "/archive?" + base, true)),
                List.of(new OptionView("", "모든 언어", false), new OptionView("Go", "Go", true)),
                List.of(
                        new OptionView("recent", "최근 소개순", false),
                        new OptionView("stars", "별 많은 순", true),
                        new OptionView("name", "이름순", false)),
                List.of(new RepoRowView(
                        "/repos/pdfmaker/paperkit",
                        new TileView("docs"),
                        List.of(new HighlightSpan("pdf", true), new HighlightSpan("maker", false)),
                        List.of(new HighlightSpan("paperkit", false)),
                        List.of(
                                new HighlightSpan("마크다운을 ", false),
                                new HighlightSpan("PDF", true),
                                new HighlightSpan("로", false)),
                        "Go",
                        "go",
                        "문서·글",
                        "5,678",
                        "마지막 소개 2026년 11월 24일",
                        new HitView("저장소 설명", List.of(new HighlightSpan("<b>PDF</b>", true))))),
                new PagerView(
                        "/archive?" + base,
                        "/archive?" + base + "&page=3",
                        List.of(
                                new PageLinkView("1", "/archive?" + base, false),
                                new PageLinkView("2", "/archive?" + base + "&page=2", true),
                                new PageLinkView("3", "/archive?" + base + "&page=3", false))),
                false,
                false,
                "/archive/dates");
    }

    @Test
    void JS_없이_고른_검색어_분류_언어_정렬_페이지가_화면에_그대로다() throws Exception {
        RepoArchiveView view = chosen();
        Document doc = render(view);

        Element form = doc.selectFirst("form[data-archive-form]");
        assertThat(form).isNotNull();
        assertThat(form.attr("method")).isEqualTo("get");
        assertThat(form.attr("action")).isEqualTo("/archive");
        assertThat(form.select("input[name=q]").attr("value")).isEqualTo("pdf");
        assertThat(form.select("input[name=q]").attr("type")).isEqualTo("search");
        assertThat(form.select("input[name=q]").attr("aria-label")).isEqualTo("저장소 찾기");
        assertThat(form.select("input[type=hidden][name=cat]").attr("value")).isEqualTo("docs");
        assertThat(form.select("select[name=lang] option[selected]").eachAttr("value"))
                .containsExactly("Go");
        assertThat(form.select("select[name=sort] option[selected]").eachAttr("value"))
                .containsExactly("stars");
        assertThat(form.select("button[type=submit]").text()).isEqualTo("찾기");

        Element results = doc.selectFirst("[data-archive-results]");
        assertThat(results).isNotNull();
        assertThat(results.select("[aria-live=polite]").text()).isEqualTo("저장소 31개");
        assertThat(results.select(".chips a").eachAttr("href"))
                .containsExactlyElementsOf(
                        view.categories().stream().map(ChipView::url).toList());
        assertThat(results.select(".chips a[aria-current=true]").text()).isEqualTo("문서·글 31");
        assertThat(results.select(".pager a").eachAttr("href"))
                .containsExactly(
                        view.pager().prevUrl(),
                        view.pager().pages().get(0).url(),
                        view.pager().pages().get(1).url(),
                        view.pager().pages().get(2).url(),
                        view.pager().nextUrl());
        assertThat(results.select(".pager a[aria-current=page]").text()).isEqualTo("2");
    }

    /** FE-064: JS 없이 찾기를 누르면 {@code find=1}이 함께 가고, 서버가 그린 링크에는 없다. */
    @Test
    void 찾기_버튼만_find를_보내고_분류와_쪽_링크에는_find가_없다() throws Exception {
        Document doc = render(chosen());

        assertThat(doc.select("[name=find]")).hasSize(1);
        Element button = doc.selectFirst("form[data-archive-form] button[type=submit]");
        assertThat(button).isNotNull();
        assertThat(button.attr("name")).isEqualTo("find");
        assertThat(button.attr("value")).isEqualTo("1");
        assertThat(doc.select(".chips a, .pager a").eachAttr("href"))
                .isNotEmpty()
                .allSatisfy(href -> assertThat(href).doesNotContain("find"));
    }

    /** FE-064: {@code archive.js}가 결과가 0개인지 보는 표시. */
    @Test
    void 결과가_0개일_때만_결과_영역에_없음_표시가_있다() throws Exception {
        assertThat(render(samples.repoArchive("empty-result")).select("[data-archive-results] [data-archive-none]"))
                .hasSize(1);
        assertThat(render(chosen()).select("[data-archive-none]")).isEmpty();
    }

    @Test
    void 카테고리가_없으면_숨은_cat은_빈_값이다() throws Exception {
        Document doc = render(samples.repoArchive("repos"));

        assertThat(doc.select("form[data-archive-form] input[type=hidden][name=cat]")
                        .attr("value"))
                .isEmpty();
        Element off = doc.selectFirst(".pager .pager__item--off");
        assertThat(off.tagName()).isEqualTo("span");
        assertThat(off.attr("aria-hidden")).isEqualTo("true");
        assertThat(off.hasClass("pager__item--prev")).isTrue();
        assertThat(doc.select(".pager a[aria-label=다음 페이지]").attr("href")).isEqualTo("/archive?page=2");
    }

    @Test
    void 검색어_부분은_mark이고_글자는_그대로_나간다() throws Exception {
        Document doc = render(chosen());

        Element row = doc.selectFirst(".repo-row");
        assertThat(row).isNotNull();
        assertThat(row.selectFirst("a").attr("href")).isEqualTo("/repos/pdfmaker/paperkit");
        assertThat(row.select(".repo-row__owner mark").eachText()).containsExactly("pdf");
        assertThat(row.select(".repo-row__owner").text()).isEqualTo("pdfmaker/");
        assertThat(row.select(".repo-row__summary mark").eachText()).containsExactly("PDF");
        assertThat(row.select(".repo-row__summary").text()).isEqualTo("마크다운을 PDF로");
        assertThat(row.select(".repo-row__hit-label").text()).isEqualTo("저장소 설명");
        assertThat(row.select(".repo-row__hit mark").eachText()).containsExactly("<b>PDF</b>");
        assertThat(row.select(".repo-row__hit b")).isEmpty();
        CategoryTiles.assertTile(row.selectFirst(".tile"), "docs");
        assertThat(row.select(".repo-row__stars").text()).isEqualTo("5,678");
        assertThat(row.select(".repo-row__meta > span").eachText())
                .containsExactly("5,678", "Go", "문서·글", "마지막 소개 2026년 11월 24일");
    }

    @Test
    void 결과가_없으면_04_8_3_문구와_빈손_얼굴이다() throws Exception {
        Document doc = render(samples.repoArchive("empty-result"));

        Element results = doc.selectFirst("[data-archive-results]");
        assertThat(results).isNotNull();
        assertThat(results.select(".repo-row")).isEmpty();
        assertThat(results.select(".empty-state").text()).isEqualTo("맞는 저장소가 없어요 다른 말로 찾거나 분류를 ‘전체’로 바꿔 보세요.");
        assertThat(results.select(".empty-state img").attr("src")).isEqualTo("/brand/svg/mole-12-empty.svg");
        assertThat(doc.select("form[data-archive-form]")).hasSize(1);
    }

    @Test
    void 아카이브가_비면_W8_빈_상태와_같고_검색_폼은_없다() throws Exception {
        Document doc = render(samples.repoArchive("empty-archive"));

        assertThat(doc.select("form[data-archive-form]")).isEmpty();
        assertThat(doc.select("[data-archive-results]")).isEmpty();
        Element empty = doc.selectFirst("main .empty-state");
        assertThat(empty).isNotNull();
        assertThat(empty.select("p").text()).isEqualTo("아직 주운 저장소가 없어요. 첫 메일을 보내면 여기에 모아 둘게요.");
        assertThat(empty.select("a.button").attr("href")).isEqualTo("/subscribe");
        assertThat(empty.select("a.button").text()).isEqualTo("구독하기");
        assertThat(empty.select("img").attr("src")).isEqualTo("/brand/svg/mole-04-sleepy.svg");
    }

    @ParameterizedTest
    @ValueSource(strings = {"repos", "search", "empty-result", "empty-archive", "no-description", "categories"})
    void W13_제목_설명과_날짜별_소개_상자가_있고_archive_js만_defer로_부른다(String scenario) throws Exception {
        Document doc = render(samples.repoArchive(scenario));

        assertThat(doc.select("main h1").text()).isEqualTo("깃줍이 주운 저장소");
        assertThat(doc.select("main h1 + p").text()).isEqualTo("지금까지 주운 저장소가 다 있어요. 이름이나 하는 일로 찾아보세요.");
        Element box = doc.selectFirst("main .archive-box");
        assertThat(box).isNotNull();
        assertThat(box.text()).isEqualTo("그날 메일에서 소개한 내용을 다시 보고 싶다면 날짜별 소개 보기");
        assertThat(box.select("a").attr("href")).isEqualTo("/archive/dates");
        assertThat(doc.select("script")).hasSize(1);
        assertThat(doc.select("script").attr("src")).isEqualTo("/js/archive.js");
        assertThat(doc.select("script").hasAttr("defer")).isTrue();
        assertThat(doc.select("header a[aria-current=page]").eachAttr("href")).containsExactly("/archive");
    }

    @Test
    void W8에는_제목_설명과_레포_아카이브_상자가_있고_날짜별_소개가_지금_갈래다() throws Exception {
        given(archive.archive(null)).willReturn(new ArchiveSamples("https://gitjoop.test").archiveList());
        Document doc = open("/archive/dates");

        assertThat(doc.select("main h1").text()).isEqualTo("날짜별 소개");
        assertThat(doc.select("main h1 + p").text()).isEqualTo("아침마다 주워서 메일로 보낸 저장소를 날짜별로 모아 뒀어요.");
        Element box = doc.selectFirst("main .archive-box");
        assertThat(box).isNotNull();
        assertThat(box.text()).isEqualTo("이름이나 하는 일로 찾고 싶다면 저장소 아카이브");
        assertThat(box.select("a").attr("href")).isEqualTo("/archive");
        assertThat(doc.select("header a[aria-current=page]").eachAttr("href")).containsExactly("/archive/dates");
        assertThat(doc.select("script")).isEmpty();
    }

    @Test
    void 머리와_꼬리에_레포_아카이브와_날짜별_소개_링크가_있다() throws Exception {
        Document doc = render(samples.repoArchive("repos"));

        for (String part : List.of("header", "footer")) {
            assertThat(doc.select(part + " a[href=/archive]").eachText())
                    .as(part)
                    .containsExactly("저장소 아카이브");
            assertThat(doc.select(part + " a[href=/archive/dates]").eachText())
                    .as(part)
                    .containsExactly("날짜별 소개");
        }
        assertThat(doc.select("footer a[aria-current]")).isEmpty();
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({
        "home?scenario=latest, ''",
        "archive-list?scenario=list, /archive/dates",
        "archive-detail?scenario=full, /archive/dates",
        "repo?scenario=repo, /archive"
    })
    void 공개_화면의_머리_꼬리에_두_링크가_있고_지금_갈래만_aria_current다(String page, String current) throws Exception {
        Document doc = open(ArchivePageProbeController.PATH + page);

        for (String part : List.of("header", "footer")) {
            assertThat(doc.select(part + " a[href=/archive]").eachText())
                    .as(part)
                    .containsExactly("저장소 아카이브");
            assertThat(doc.select(part + " a[href=/archive/dates]").eachText())
                    .as(part)
                    .containsExactly("날짜별 소개");
        }
        List<String> expected = current.isEmpty() ? List.of() : List.of(current);
        assertThat(doc.select("[aria-current=page]").eachAttr("href")).containsExactlyElementsOf(expected);
        assertThat(doc.select("script")).isEmpty();
    }

    @Test
    void 결과_수는_포커스를_받고_select에_기본값이_적혀_있다() throws Exception {
        Document doc = render(chosen());

        assertThat(doc.select("[data-archive-results] [data-archive-count]").attr("tabindex"))
                .isEqualTo("-1");
        Element lang = doc.selectFirst("form[data-archive-form] select[name=lang]");
        Element sort = doc.selectFirst("form[data-archive-form] select[name=sort]");
        assertThat(lang).isNotNull();
        assertThat(sort).isNotNull();
        assertThat(lang.hasAttr("data-archive-default")).isTrue();
        assertThat(lang.attr("data-archive-default")).isEmpty();
        assertThat(sort.attr("data-archive-default")).isEqualTo("recent");
    }

    @Test
    void 작은_글자_줄은_칸_사이를_띄우고_가운뎃점이_없으며_칸은_끊지_않는다() throws Exception {
        String css = RenderedCss.publicPage(mvc);

        assertThat(RenderedCss.rule(css, ".repo-meta"))
                .contains("flex-wrap: wrap;", "gap: 0 var(--space-4);", "color: var(--text-soft);");
        assertThat(RenderedCss.declaration(css, ".repo-meta__item", "white-space"))
                .isEqualTo("nowrap");
        assertThat(render(chosen()).select(".repo-row__meta > span"))
                .hasSize(4)
                .allSatisfy(item -> assertThat(item.hasClass("repo-meta__item")).isTrue());
        assertThat(css).doesNotContainPattern("\\.repo-(row__)?meta[^{]*::(before|after)");
    }

    @Test
    void 레포_상세_머리_줄은_언어와_분류를_끊지_않고_토픽은_사이에서_접으며_줄보다_긴_토픽만_안에서_끊는다() throws Exception {
        String html = mvc.perform(get("/_test/pages/repo?scenario=repo"))
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
        String css = RenderedCss.withoutComments(RenderedCss.linked(mvc, html, UnaryOperator.identity()));

        assertThat(RenderedCss.declaration(css, ".repo-meta__item", "white-space"))
                .isEqualTo("nowrap");
        assertThat(Jsoup.parse(html).select(".repo-head__meta > :not(.repo-head__topics)"))
                .as("별·언어·분류 칸")
                .hasSize(3)
                .allSatisfy(item -> assertThat(item.hasClass("repo-meta__item")).isTrue());
        assertThat(css).as("칸 사이 가운뎃점 없음").doesNotContainPattern("\\.repo-head__meta[^{]*::after");
        assertThat(RenderedCss.rule(css, ".repo-head__topic")).doesNotContain("white-space");
        assertThat(RenderedCss.declaration(css, ".repo-head__topic", "display")).isEqualTo("inline-block");
        assertThat(RenderedCss.declaration(css, ".repo-head__topic", "max-width"))
                .isEqualTo("100%");
        assertThat(RenderedCss.declaration(css, ".repo-head__topic", "overflow-wrap"))
                .isEqualTo("anywhere");
        assertThat(css).doesNotContainPattern("\\.repo-head__topic[^{]*\\{[^}]*white-space:\\s*nowrap");
        assertThat(css).doesNotContainPattern("\\.repo-head__meta > \\*[^{]*\\{[^}]*white-space");
        assertThat(css).doesNotContain(":has(");
    }

    @Test
    void 분류_칩은_md_강조는_mark_모서리이고_값은_DESIGN_md_rounded와_같다() throws Exception {
        String css = RenderedCss.publicPage(mvc);

        assertThat(RenderedCss.rootVariables(css))
                .containsEntry("--radius-md", "12px")
                .containsEntry("--radius-mark", "2px");
        assertThat(RenderedCss.declaration(css, ".chip", "border-radius")).isEqualTo("var(--radius-md)");
        assertThat(RenderedCss.declaration(css, "mark", "border-radius")).isEqualTo("var(--radius-mark)");
        assertThat(RenderedCss.declaration(css, "mark", "background")).isEqualTo("var(--mark)");
    }

    @ParameterizedTest
    @ValueSource(strings = {"repos", "search", "empty-result", "empty-archive", "no-description", "categories"})
    void FE_041_땅굴_머리_띠에_폼이_있고_땅_띠_뒤에_본문이_오며_링크_글에_화살표가_없다(String scenario) throws Exception {
        Document doc = render(samples.repoArchive(scenario));

        assertThat(doc.body().classNames()).containsExactly("burrow", "burrow--read");
        assertThat(doc.select("main form")).hasSize(scenario.equals("empty-archive") ? 0 : 1);
        assertThat(doc.select("main form"))
                .allSatisfy(form -> assertThat(form.closest(".burrow-head")).isNotNull());
        assertThat(doc.select("main > .burrow-head + .scene--strip + .wrap > .archive-body:only-child"))
                .hasSize(1);
        assertThat(doc.select(".list-column")).isEmpty();
        assertThat(doc.select("a").eachText())
                .allSatisfy(text -> assertThat(text).doesNotContain("→", "←", "↗"));
        assertThat(doc.select("main").text()).doesNotContain("★", "null");
    }

    @Test
    void 폼은_검색칸_언어_정렬_찾기_순서이고_좁은_화면의_두_줄은_그리드_자리로만_만든다() throws Exception {
        assertThat(render(chosen()).select("form[data-archive-form] > :not([type=hidden])").stream()
                        .map(e -> e.tagName() + e.attr("name")))
                .containsExactly("inputq", "selectlang", "selectsort", "buttonfind");
        Element input = render(chosen()).selectFirst(".archive-search__input");
        assertThat(input.attr("placeholder")).isEqualTo("이름이나 하는 일로 찾기 (예: PDF, 사진 백업)");
        assertThat(input.attr("aria-label")).isEqualTo("저장소 찾기");
        String css = RenderedCss.publicPage(mvc);
        assertThat(RenderedCss.declaration(css, ".archive-search", "grid-template-columns"))
                .isEqualTo("calc(50% - var(--space-1)) minmax(0, 1fr) 4rem");
        assertThat(RenderedCss.declaration(css, ".archive-search__input", "grid-area"))
                .isEqualTo("1 / 1 / auto / span 2");
        assertThat(RenderedCss.declaration(css, ".archive-search .button", "grid-area"))
                .isEqualTo("1 / 3");
        assertThat(RenderedCss.declaration(css, ".archive-search__input", "text-overflow"))
                .isEqualTo("ellipsis");
        String wide = RenderedCss.minWidth(css, "40em");
        assertThat(RenderedCss.declaration(wide, ".archive-search", "grid-template-columns"))
                .isEqualTo("minmax(0, 1fr) 10rem 10rem 5rem");
        assertThat(RenderedCss.declaration(wide, """
                        .archive-search__input,
                        .archive-search__select,
                        .archive-search__select + .archive-search__select,
                        .archive-search .button""", "grid-area"))
                .as("40em 이상은 태그 순서대로 한 줄")
                .isEqualTo("auto");
        assertThat(css).doesNotContainPattern("\\.archive-search[^{]*\\{[^}]*\\border:\\s*-?\\d+;");
    }

    @Test
    void 레포_줄의_없는_값은_칸과_점이_없다() throws Exception {
        RepoRowView row = chosen().rows().getFirst();
        RepoRowView bare = new RepoRowView(
                row.pageUrl(),
                row.tile(),
                row.owner(),
                row.name(),
                List.of(),
                null,
                null,
                null,
                null,
                row.lastIntroLabel(),
                null);
        RepoArchiveView view = chosen();
        Document doc = render(new RepoArchiveView(
                view.countLabel(),
                view.query(),
                view.language(),
                view.sort(),
                view.category(),
                view.categories(),
                view.languages(),
                view.sorts(),
                List.of(row, bare),
                null,
                false,
                false,
                view.datesUrl()));

        Element full = doc.select(".repo-row").get(0);
        assertThat(full.select(".repo-row__stars > svg.icon--star[aria-hidden=true]"))
                .hasSize(1);
        assertThat(full.select(".lang-dot").attr("class")).isEqualTo("lang-dot lang-dot--go");
        Element empty = doc.select(".repo-row").get(1);
        assertThat(empty.select(".repo-row__meta > span").eachText()).containsExactly("마지막 소개 2026년 11월 24일");
        assertThat(empty.select(".repo-row__body svg, .lang-dot, .repo-row__summary, .repo-row__hit"))
                .isEmpty();
        assertThat(doc.select(".pager")).isEmpty();
    }

    @Test
    void categories의_9줄은_분류마다_아이콘과_바탕이_다르고_분류_없는_줄은_기타와_같은_타일이다() throws Exception {
        Document doc = render(samples.repoArchive("categories"));

        List<String> categories =
                List.of("ai-llm", "docs", "media", "dev-tools", "automation", "security", "collab", "other", "other");
        List<Element> tiles = doc.select(".repo-row .tile");
        assertThat(tiles).hasSameSizeAs(doc.select(".repo-row")).hasSize(9);
        for (int i = 0; i < categories.size(); i++) {
            CategoryTiles.assertTile(tiles.get(i), categories.get(i));
        }
        assertThat(tiles.get(8).outerHtml()).isEqualTo(tiles.get(7).outerHtml());
        assertThat(doc.select(".repo-row .repo-row__tag").eachText())
                .containsExactly("AI·LLM", "문서·글", "사진·미디어", "개발 도구", "자동화", "보안·암호", "협업", "기타");
        assertThat(doc.select(".repo-row").last().select(".repo-row__tag")).isEmpty();
        assertThat(doc.select(".repo-row__link"))
                .allSatisfy(link -> assertThat(link.text())
                        .startsWith(link.select(".repo-row__name").text()));
    }

    @Test
    void 분류_타일의_바탕은_분류마다_정한_토큰이고_아이콘은_칸의_절반이며_색은_on_paper다() throws Exception {
        String css = RenderedCss.publicPage(mvc);
        for (String category : CategoryTiles.ICON_PATHS.keySet()) {
            if (category.equals("other")) {
                assertThat(css).doesNotContain(".tile--other");
            } else {
                assertThat(RenderedCss.rule(css, ".tile--" + category).strip())
                        .isEqualTo("background: var(--cat-" + category + ");");
            }
        }
        assertThat(RenderedCss.rule(css, ".tile"))
                .contains(
                        "width: 2.75rem;",
                        "height: 2.75rem;",
                        "background: var(--seat);",
                        "color: var(--on-paper);",
                        "border-radius: var(--radius-seat);")
                .doesNotContain("font-");
        assertThat(RenderedCss.rule(css, ".tile__icon").strip().split("\\s*\\n\\s*"))
                .containsExactly("width: 50%;", "height: 50%;");
        assertThat(RenderedCss.rule(RenderedCss.minWidth(css, "40em"), ".repo-row .tile")
                        .strip()
                        .split("\\s*\\n\\s*"))
                .containsExactly("width: 3.25rem;", "height: 3.25rem;");
        assertThat(RenderedCss.rule(css, ".similar-list .tile").strip().split("\\s*\\n\\s*"))
                .containsExactly("flex: none;", "width: 2.125rem;", "height: 2.125rem;");
        assertThat(css).doesNotContain(".tile--small");
    }

    @Test
    void 고른_분류와_지금_쪽만_짙다() throws Exception {
        String css = RenderedCss.publicPage(mvc);
        assertThat(css).doesNotContain("var(--tile-", "var(--on-tile-");
        assertThat(RenderedCss.declaration(css, ".chip", "background")).isEqualTo("var(--story)");
        assertThat(RenderedCss.rule(css, ".pager__item")).doesNotContain("background");
        for (String current : List.of(".chip[aria-current=\"true\"]", ".pager__item[aria-current=\"page\"]")) {
            assertThat(RenderedCss.rule(css, current)).contains("background: var(--ink);", "color: var(--page);");
        }
    }

    @Test
    void 페이지_이동의_앞뒤는_20px_꺾쇠이고_낭독_이름이_있다() throws Exception {
        Document doc = render(chosen());
        assertThat(doc.select(".pager a:has(> svg.icon--chevron[aria-hidden=true])")
                        .eachAttr("aria-label"))
                .containsExactly("이전 페이지", "다음 페이지");
        String css = RenderedCss.publicPage(mvc);
        assertThat(RenderedCss.rule(css, ".pager .icon"))
                .contains("width: 20px;", "height: 20px;", "stroke-width: 2.4;");
        assertThat(RenderedCss.declaration(css, ".pager__item--prev .icon", "transform"))
                .isEqualTo("rotate(90deg)");
        assertThat(RenderedCss.declaration(css, ".pager__item--next .icon", "transform"))
                .isEqualTo("rotate(-90deg)");
        assertThat(RenderedCss.declaration(css, ".pager__item--off", "color"))
                .isEqualTo("color-mix(in srgb, var(--text-soft) 45%, transparent)");
    }

    @ParameterizedTest
    @CsvSource({"empty-result, mole-12-empty", "empty-archive, mole-04-sleepy"})
    void 빈_상태는_넓은_줍더지_칸_위의_꾸밈_그림이다(String scenario, String mole) throws Exception {
        Document doc = render(samples.repoArchive(scenario));
        Element img = doc.selectFirst("main .empty-state > .seat.seat--wide:first-child > img");
        assertThat(img).isNotNull();
        assertThat(img.attr("src")).isEqualTo("/brand/svg/" + mole + ".svg");
        assertThat(img.hasAttr("alt")).isTrue();
        assertThat(img.attr("alt")).isEmpty();
        assertThat(doc.select("main .empty-state a.button")).hasSize(scenario.equals("empty-archive") ? 1 : 0);
        assertThat(RenderedCss.rule(RenderedCss.publicPage(mvc), ".archive-results .seat--wide .seat__img"))
                .as("결과 없음의 빈손 그림은 아래 16:9만 보인다")
                .contains("aspect-ratio: 16 / 9;", "object-fit: cover;", "object-position: bottom;");
    }
}
