package com.gitjoop.web.pages;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.gitjoop.core.sample.HomeSamples;
import com.gitjoop.core.view.HomePreviewView;
import com.gitjoop.core.view.HomeRepoView;
import com.gitjoop.core.view.HomeSampleView;
import com.gitjoop.web.WebSliceTest;
import com.gitjoop.web.rules.CssColorRules;
import com.gitjoop.web.rules.RenderedCss;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Stream;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;

/**
 * FE-038 수용 기준: W1 첫 화면의 순서·문구(04 §7.2·§8.3, planning/02 §4.3), 두 구독 폼, 주운 레포 판과 소개 글, 첫 화면 CSS
 * (DESIGN.md §11.3·§11.4).
 */
@WebSliceTest
class HomePageTest {

    static final String H1 = "매일 아침 8시, GitHub 탑10을 깃줍이 주워 드려요";
    static final String LEAD = "탑10에 새로 올라온 저장소가 뭘 하는 건지, 왜 뜨는지 한국어로 풀어 드려요. 구독하면 가장 최근 메일부터 바로 보내 드려요.";
    static final String BUTTON = "무료로 구독하기";
    static final List<String> FAQ = List.of(
            "무료인가요?",
            "네, 무료예요.",
            "언제 오나요?",
            "매일 아침 8시(KST)에 와요. Trending 수집에 실패한 날은 오지 않아요.",
            "어떤 저장소를 소개하나요?",
            "그날 GitHub Trending(전체 언어, 일간) 1~10위 중 새로 들어온 저장소를 자세히 소개해요. 7일 넘게 빠졌다가 돌아온 저장소도 새로 들어온 것으로 봐요. "
                    + "계속 있는 저장소는 며칠째인지와 순위 변화를 한 줄로 알려 드려요.",
            "글은 누가 쓰나요?",
            "README와 저장소 문서, 릴리스 노트를 바탕으로 AI가 써요. 순위와 스타 수는 GitHub에서 그대로 가져와요. AI 글에는 틀린 내용이 있을 수 있어요.",
            "그만 받고 싶으면요?",
            "매일 받는 메일과 환영 메일의 맨 위와 맨 아래에 있는 \"수신 거부\"를 누르면 돼요.",
            "지난 메일은 어디서 보나요?",
            "웹 아카이브의 날짜별 소개에서 볼 수 있어요. 저장소 아카이브에서는 이름이나 하는 일로 찾을 수 있어요.");

    @Autowired
    MockMvc mvc;

    final HomeSamples homes = new HomeSamples("https://gitjoop.test");

    Document render(String scenario) throws Exception {
        return Jsoup.parse(
                mvc.perform(get(ArchivePageProbeController.PATH + "home").param("scenario", scenario))
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse()
                        .getContentAsString(StandardCharsets.UTF_8));
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"latest", "no-sample", "none"})
    void 위에서_아래로_첫머리_다른_레포_소개_글_자주_묻는_질문_맨_아래_구독_순서다(String scenario) throws Exception {
        Document doc = render(scenario);
        assertThat(doc.body().classNames()).containsExactly("burrow", "burrow--home");
        Element main = one(doc, "main");
        HomePreviewView latest = homes.home(scenario);
        List<String> sections = new ArrayList<>(List.of("home-hero"));
        if (latest != null) {
            sections.add("home-more");
        }
        if (scenario.equals("latest")) {
            sections.add("home-story");
        }
        sections.addAll(List.of("home-faq", "home-close"));
        assertThat(main.select("> section"))
                .extracting(section -> section.className().replace("home-section ", ""))
                .containsExactlyElementsOf(sections);

        Element hero = one(main, ".home-hero");
        assertThat(one(hero, "h1").text()).isEqualTo(H1);
        assertThat(one(hero, "h1").select("em")).isEmpty();
        assertThat(one(hero, ".home-hero__lead").text()).isEqualTo(LEAD);
        Element scene = one(hero, ".scene--burrow");
        assertThat(scene.attr("aria-hidden")).isEqualTo("true");
        assertThat(scene.select("img")).hasSize(2).allSatisfy(img -> {
            assertThat(img.hasAttr("alt")).isTrue();
            assertThat(img.attr("alt")).isEmpty();
        });
        assertThat(one(scene, "img.mole").attr("src")).isEqualTo("/brand/svg/mole-01-basic.svg");
        assertThat(hero.select("form")).hasSize(1);
        assertThat(hero.select(".home-board")).hasSize(latest == null ? 0 : 1);

        Elements forms = main.select("form[action=/subscribe]");
        assertThat(forms).hasSize(2);
        for (Element form : forms) {
            assertThat(form.select("button[type=submit]").text()).isEqualTo(BUTTON);
        }
        List<String> pairs = new ArrayList<>();
        for (Element e : one(main, ".home-faq dl").select("dt, dd")) {
            pairs.add(e.tagName() + ":" + e.text());
        }
        List<String> expected = new ArrayList<>();
        for (int i = 0; i < FAQ.size(); i++) {
            expected.add((i % 2 == 0 ? "dt:" : "dd:") + FAQ.get(i));
        }
        assertThat(pairs).containsExactlyElementsOf(expected);
        Element close = one(main, ".home-close");
        assertThat(one(close, "h2").text()).isEqualTo("내일 아침 8시에 만나요");
        assertThat(one(close, "img").attr("src")).isEqualTo("/brand/svg/mole-09-cheering.svg");
        assertThat(one(close, "img").attr("alt")).isEmpty();
        assertThat(close.text()).doesNotContain("환영 메일", "가장 최근 메일");
        assertThat(main.text()).doesNotContain("구독자", "후기", "이렇게 받아요", "최근 메일 미리보기", "→", "null");
    }

    @Test
    void 두_폼은_POST_subscribe이고_id가_겹치지_않으며_label이_자기_입력_칸을_가리킨다() throws Exception {
        Document doc = render("latest");
        Elements forms = doc.select("main form[action=/subscribe]");
        assertThat(forms).hasSize(2);
        for (Element form : forms) {
            assertThat(form.attr("method")).isEqualTo("post");
            assertThat(form.select("input[name=email][type=email]")).hasSize(1);
            assertThat(form.select("input[name=consent][type=checkbox]")).hasSize(1);
            assertThat(form.select("a[href=/privacy]")).hasSize(1);
            for (Element label : form.select("label[for]")) {
                Element target = doc.getElementById(label.attr("for"));
                assertThat(target).as(label.attr("for")).isNotNull();
                assertThat(form.select("[id=" + label.attr("for") + "]"))
                        .as("자기 폼 안")
                        .hasSize(1);
                assertThat(target.tagName()).isEqualTo("input");
            }
            assertThat(form.select("label[for]")).isNotEmpty();
        }
        Set<String> ids = new HashSet<>();
        for (Element e : doc.select("[id]")) {
            assertThat(ids.add(e.id())).as("같은 id: " + e.id()).isTrue();
        }
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"latest", "none"})
    void 두_폼_모두_처리방침_링크_아래에_동의_안내_문단이_보인다(String scenario) throws Exception {
        Document doc = render(scenario);
        for (String place : List.of(".home-hero", ".home-close")) {
            Element form = one(doc, place + " form[action=/subscribe]");
            assertThat(form.select(".field--consent > .field__privacy + p.field__notice")
                            .eachText())
                    .as(place)
                    .containsExactly("이메일 주소, 동의 일시, 구독·발송 기록을 메일 발송에만 쓰고, 구독하는 동안만 보관해요. "
                            + "동의하지 않을 수 있지만, 그러면 구독할 수 없어요. 만 14세 이상만 구독할 수 있어요.");
            assertThat(form.select("input[type=checkbox]")).as(place).hasSize(1);
            assertThat(form.select("details, [hidden]")).as(place).isEmpty();
        }
        assertThat(doc.select("[id]").eachAttr("id")).doesNotHaveDuplicates();
        String css = RenderedCss.publicPage(mvc);
        assertThat(RenderedCss.declaration(css, ".burrow--home .field__notice", "flex-basis"))
                .isEqualTo("100%");
    }

    @Test
    void 판에는_1_3위가_다음_구역에는_4_10위가_순위순으로_있고_줍더지와_순위가_있다() throws Exception {
        Document doc = render("latest");
        HomePreviewView latest = Objects.requireNonNull(homes.home("latest"));
        Element board = one(doc, ".home-board");
        assertThat(one(board, "h2").text()).isEqualTo("오늘 주운 저장소");
        assertThat(one(board, ".home-board__date").text()).isEqualTo(latest.dateLabel());
        Element more = one(doc, ".home-more");
        assertThat(doc.select(".home-board__list, .home-more__list"))
                .hasSize(2)
                .allSatisfy(list -> assertThat(list.attr("role")).isEqualTo("list"));
        assertThat(one(more, "h2").text()).isEqualTo("이런 저장소도 주웠어요");

        List<Element> items = new ArrayList<>(board.select("ol > li"));
        items.addAll(more.select("ol > li"));
        List<HomeRepoView> repos =
                Stream.concat(latest.board().stream(), latest.more().stream()).toList();
        assertThat(board.select("ol > li")).hasSize(3);
        assertThat(items).hasSize(10);
        for (int i = 0; i < repos.size(); i++) {
            HomeRepoView repo = repos.get(i);
            Element item = items.get(i);
            assertThat(one(item, ".seat__rank").text()).isEqualTo(repo.rankLabel());
            assertThat(one(item, ".seat__rank > span:first-child").text()).isEqualTo(String.valueOf(repo.rank()));
            Element mole = one(item, "img");
            assertThat(mole.attr("src")).isEqualTo("/brand/svg/" + repo.mole() + ".svg");
            assertThat(mole.hasAttr("alt")).isTrue();
            assertThat(mole.attr("alt")).isEqualTo(i == 0 ? "오늘의 1위" : "");
            assertThat(one(item, ".seat").hasClass("seat--lead")).isEqualTo(i == 0);
            Element title = one(item, "h3 a");
            assertThat(title.attr("href")).isEqualTo(repo.detailUrl());
            assertThat(title.text()).isEqualTo(repo.title());
            Element name = one(item, ".home-repo__name");
            assertThat(name.text()).isEqualTo(repo.owner() + "/" + repo.name());
            if (i < 3) {
                assertThat(name.select("a")).as("판의 이름은 글자").isEmpty();
                assertThat(item.select(".repo-meta")).isEmpty();
            } else {
                assertThat(one(name, "a").attr("href")).isEqualTo(repo.githubUrl());
                assertThat(one(name, "b").text()).isEqualTo(repo.name());
            }
        }
        Element end = one(more, ".home-more__end");
        assertThat(end.text()).isEqualTo("내일 아침에 또 주워 올게요 지난 날짜 보기");
        assertThat(one(end, "a").attr("href")).isEqualTo("/archive/dates");
        assertThat(one(end, "img").attr("src")).isEqualTo("/brand/svg/mole-04-sleepy.svg");
        assertThat(end.select(".seat__rank")).isEmpty();
    }

    @Test
    void 작은_글자_줄은_언어_점과_언어_빈_별과_총_스타_오늘이고_없는_칸은_숨긴다() throws Exception {
        HomePreviewView latest = Objects.requireNonNull(homes.home("latest"));
        Elements items = render("latest").select(".home-more ol > li");
        for (int i = 0; i < items.size(); i++) {
            HomeRepoView repo = latest.more().get(i);
            Element meta = one(items.get(i), ".repo-meta");
            List<String> cells = new ArrayList<>();
            if (repo.language() != null) {
                cells.add(repo.language());
                Element dot = one(meta, ".lang-dot");
                assertThat(dot.hasClass("lang-dot--" + repo.languageTone())).isTrue();
                assertThat(dot.attr("aria-hidden")).isEqualTo("true");
            } else {
                assertThat(meta.select(".lang-dot")).isEmpty();
            }
            cells.add("스타 " + repo.totalStars());
            cells.add("오늘 " + repo.todayStars());
            assertThat(meta.select(".repo-meta__item").eachText()).containsExactlyElementsOf(cells);
            assertThat(meta.select("svg.icon--star[aria-hidden=true]")).hasSize(1);
        }

        Document partial = render("no-values");
        Elements rows = partial.select(".home-more ol > li");
        assertThat(rows).hasSize(4);
        assertThat(rows.get(0).select(".repo-meta__item").eachText()).containsExactly("Rust");
        assertThat(rows.get(0).select("svg")).isEmpty();
        assertThat(rows.get(1).select(".repo-meta__item").eachText()).containsExactly("스타 71.2k");
        assertThat(rows.get(1).select(".lang-dot")).isEmpty();
        assertThat(rows.get(2).select(".repo-meta__item").eachText()).containsExactly("오늘 +753");
        assertThat(rows.get(2).select("svg")).isEmpty();
        assertThat(rows.get(3).select(".repo-meta")).isEmpty();
        assertThat(partial.select("main").text()).doesNotContain("null");
    }

    @Test
    void 소개_글은_제목_레포_이름_한_줄_소개_왜_주목받나요만_있고_없는_값은_자리도_없다() throws Exception {
        HomeSampleView sample = Objects.requireNonNull(
                Objects.requireNonNull(homes.home("latest")).sample());
        Element story = one(render("latest"), ".home-story");
        assertThat(one(story, "h2").text()).isEqualTo("메일에서는 이렇게 전달해요");
        assertThat(story.select(".home-story__lead").text()).isEqualTo("11월 25일 아침에 주운 저장소예요.");
        assertThat(one(story, "h3 a").attr("href")).isEqualTo(sample.repo().detailUrl());
        assertThat(one(story, ".home-story__repo a").attr("href"))
                .isEqualTo(sample.repo().githubUrl());
        assertThat(one(story, "p.home-story__line").text())
                .isEqualTo(sample.card().oneLiner());
        assertThat(one(story, ".home-story__why h4").text()).isEqualTo("왜 주목받나요?");
        assertThat(one(story, ".home-story__why p").text())
                .isEqualTo(sample.card().reason());
        assertThat(one(story, ".seat").hasClass("seat--lead")).isTrue();
        assertThat(one(story, ".home-story__sheet").children())
                .extracting(Element::className)
                .containsExactly(
                        "home-story__head", "home-story__repo", "home-story__line pre-line", "home-story__why");
        assertThat(sample.card().easyParagraphs())
                .hasSizeGreaterThan(1)
                .allSatisfy(easy -> assertThat(story.text()).doesNotContain(easy));

        Element noReason = one(render("no-reason"), ".home-story");
        assertThat(one(noReason, ".home-story__sheet").children())
                .extracting(Element::className)
                .containsExactly("home-story__head", "home-story__repo", "home-story__line pre-line");
        assertThat(one(noReason, "p.home-story__line").text()).isEqualTo("한 줄 소개예요.");
        assertThat(noReason.text()).doesNotContain("첫 문단이에요.", "둘째 문단이에요.", "null");
        assertThat(one(noReason, ".seat__rank").text()).isEqualTo("3위");
        assertThat(one(noReason, ".seat").hasClass("seat--lead")).isFalse();

        Element noLine = one(render("no-line"), ".home-story");
        assertThat(one(noLine, ".home-story__sheet").children())
                .extracting(Element::className)
                .containsExactly("home-story__head", "home-story__repo", "home-story__why");
        assertThat(noLine.text()).doesNotContain("null");
    }

    @Test
    void 로고는_어두운_화면에서_어두운_로고이고_로고_판이_없다() throws Exception {
        Element logo = one(render("latest"), "header a.logo");
        Element source = one(logo, "picture > source");
        assertThat(source.attr("media")).isEqualTo("(prefers-color-scheme: dark)");
        assertThat(source.attr("srcset")).isEqualTo("/brand/svg/logo-horizontal-dark.svg");
        Element img = one(logo, "picture > img");
        assertThat(img.attr("src")).isEqualTo("/brand/svg/logo-horizontal.svg");
        assertThat(img.attr("alt")).isEqualTo("깃줍");
        assertThat(img.attr("width") + "x" + img.attr("height")).isEqualTo("105x40");
        assertThat(logo.select(".logo-plate")).isEmpty();
    }

    @Test
    void 템플릿은_utext와_face_값_비교를_쓰지_않는다() throws Exception {
        String source = Files.readString(Path.of("src/main/resources/templates/pages/home.html"));
        assertThat(source).doesNotContain("th:utext", "face ==", "face.name", "toLowerCase", "${digest");
    }

    @Test
    void 첫_화면_CSS는_DESIGN_11_3과_11_4_값이다() throws Exception {
        String css = RenderedCss.withoutComments(RenderedCss.publicPage(mvc));
        assertThat(RenderedCss.rootVariables(css)).doesNotContainKey("--hero-min-height");
        assertThat(RenderedCss.declaration(css, ".intro-reason", "padding")).isEqualTo("var(--space-4) 1.25rem");
        assertThat(RenderedCss.declaration(css, ".checkbox__input", "margin")).isEqualTo("var(--space-1) 0 0");
        assertThat(RenderedCss.declaration(css, ".home-hero::before", "background"))
                .isEqualTo("linear-gradient(var(--sky-top), var(--sky-mid) 45%, var(--sky-low) 72%)");
        assertThat(RenderedCss.rule(css, ".burrow .site-nav .button--small,\n.burrow .subscribe-form .button"))
                .contains("background: var(--star);", "color: var(--on-star);");
        assertThat(RenderedCss.rule(css, ".burrow .subscribe-form .button"))
                .contains(
                        "min-height: 3.125rem;",
                        "border-radius: var(--radius-md);",
                        "box-shadow: 0 4px 12px color-mix(in srgb, var(--accent) 28%, transparent);");
        assertThat(RenderedCss.rule(css, ".burrow .site-nav .button--small"))
                .contains("min-height: 2.5rem;", "border-radius: var(--radius-head-button);")
                .doesNotContain("box-shadow");
        assertThat(RenderedCss.rule(css, ".seat--lead .seat__rank"))
                .contains("background: var(--star);", "color: var(--on-star);");
        assertThat(RenderedCss.rule(css, ".seat__rank")).contains("background: var(--ink);", "color: var(--page);");
        assertThat(RenderedCss.rule(css, ".home-story__sheet"))
                .as("상자 안 2위부터의 순위 번호")
                .contains("--ink: var(--on-paper);", "--page: var(--sheet-inner);");
        assertThat(css)
                .contains(
                        "repeat(auto-fill, minmax(min(100%, 28rem), 1fr))",
                        "repeat(auto-fit, minmax(min(100%, 26rem), 1fr))");
        assertThat(CssColorRules.misplacedDecorations(css)).isEmpty();
        String dark = css.substring(css.lastIndexOf("@media (prefers-color-scheme: dark)"))
                .replaceAll("(?m)^ {4}", "");
        String night = RenderedCss.declaration(dark, ".home-hero::before", "background");
        assertThat(night.split("radial-gradient\\(", -1)).as("밤하늘 별 6개").hasSize(7);
        assertThat(night).endsWith("linear-gradient(var(--sky-top), var(--sky-mid) 45%, var(--sky-low) 72%)");
        assertThat(dark)
                .as("판은 그림자 대신 테두리")
                .containsPattern("\\n\\.home-board \\{\\s*border: var\\(--border-thin\\) solid var\\(--card-line\\);");
        assertThat(css).doesNotContain(".mail-frame", ".home-steps", ".home-cta", ".hero ", "--grid");
    }

    @Test
    void 언어_점은_서버가_주는_색_이름마다_같은_이름의_토큰을_쓴다() throws Exception {
        String css = RenderedCss.publicPage(mvc);
        for (String tone : List.of(
                "js", "rust", "ts", "html", "shell", "python", "csharp", "go", "java", "cpp", "c", "kotlin", "swift",
                "other")) {
            assertThat(RenderedCss.declaration(css, ".lang-dot--" + tone, "background"))
                    .isEqualTo("var(--lang-" + tone + ")");
        }
    }

    private static Element one(Element root, String css) {
        Elements found = root.select(css);
        assertThat(found).as(css).hasSize(1);
        return found.first();
    }
}
