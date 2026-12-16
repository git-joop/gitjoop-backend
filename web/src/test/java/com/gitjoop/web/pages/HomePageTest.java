package com.gitjoop.web.pages;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.gitjoop.core.sample.DigestSamples;
import com.gitjoop.core.view.DigestView;
import com.gitjoop.core.view.RepoCardView;
import com.gitjoop.web.WebSliceTest;
import com.gitjoop.web.rules.RenderedCss;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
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
 * FE-011 수용 기준: W1 첫 화면의 순서·문구(04 §7.2·§8.3, planning/02 §4.3), 두 구독 폼, 메일 모양 틀, 첫 화면 CSS
 * (DESIGN.md §5.3, gitjoop-docs#164·#171).
 */
@WebSliceTest
class HomePageTest {

    static final String H1_LINE_1 = "매일 아침 8시, GitHub 탑10을";
    static final String LEAD = "무슨 레포인지, 왜 지금 주목받는지 쉬운 한국어로 풀어 보내 드려요.";
    static final String NOTE = "구독하면 가장 최근 메일을 바로 보내 드려요.";
    static final String BUTTON = "무료로 구독하기";
    static final List<String> FAQ = List.of(
            "무료인가요?",
            "네, 무료예요.",
            "언제 오나요?",
            "매일 아침 8시(KST)에 와요. Trending 수집에 실패한 날은 오지 않아요.",
            "어떤 레포를 소개하나요?",
            "그날 GitHub Trending(전체 언어, 일간) 1~10위 중 새로 들어온 레포를 자세히 소개해요. 7일 넘게 빠졌다가 돌아온 레포도 새로 들어온 레포예요. "
                    + "계속 있는 레포는 며칠째인지와 순위 변화를 한 줄로 알려 드려요.",
            "글은 누가 쓰나요?",
            "README와 릴리스 노트를 바탕으로 AI가 써요. 순위와 스타 수는 GitHub에서 그대로 가져와요. AI 글에는 틀린 내용이 있을 수 있어요.",
            "그만 받고 싶으면요?",
            "매일 받는 메일과 환영 메일의 맨 위와 맨 아래에 있는 \"수신 거부\"를 누르면 돼요.",
            "지난 메일은 어디서 보나요?",
            "웹 아카이브의 날짜별 소개에서 볼 수 있어요. 소개했던 레포는 레포 아카이브에서 이름이나 하는 일로 찾을 수 있어요.");

    @Autowired
    MockMvc mvc;

    final DigestSamples samples = new DigestSamples("https://gitjoop.test");

    Document render(String scenario) throws Exception {
        return Jsoup.parse(
                mvc.perform(get(ArchivePageProbeController.PATH + "home").param("scenario", scenario))
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse()
                        .getContentAsString(StandardCharsets.UTF_8));
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"latest", "none"})
    void 위에서_아래로_첫머리_이렇게_받아요_미리보기_자주_묻는_질문_맨_아래_구독_순서다(String scenario) throws Exception {
        Document doc = render(scenario);
        Element main = doc.selectFirst("main");
        assertThat(main).isNotNull();
        List<Element> all = main.getAllElements();

        Element symbol = one(main, "img[src=/brand/svg/mole-02-excited.svg]");
        assertThat(symbol.hasAttr("alt")).isTrue();
        assertThat(symbol.attr("alt")).isEmpty();
        assertThat(symbol.parent().hasClass("mascot")).isTrue();
        Element h1 = one(main, "h1");
        assertThat(h1.text()).isEqualTo(H1_LINE_1 + " 깃줍이 주워 드려요");
        assertThat(h1.select("br")).hasSize(1);
        assertThat(h1.select("em").text()).isEqualTo("깃줍");
        Element lead = textElement(main, LEAD);
        Element note = textElement(main, NOTE);
        Elements forms = main.select("form[action=/subscribe]");
        assertThat(forms).hasSize(2);
        Element steps = h2(main, "이렇게 받아요");
        Element faq = h2(main, "자주 묻는 질문");
        Element happy = one(main, ".home-cta img[src=/brand/svg/mole-09-cheering.svg]");
        assertThat(happy.attr("alt")).isEmpty();
        assertThat(happy.hasAttr("alt")).isTrue();
        Element bottom = h2(main, "내일 아침 8시에 만나요");

        List<Element> order =
                new ArrayList<>(List.of(symbol, h1, lead, note, forms.get(0), steps, faq, happy, bottom, forms.get(1)));
        Element preview = main.select("h2").stream()
                .filter(h -> h.text().startsWith("최근 메일 미리보기"))
                .findFirst()
                .orElse(null);
        if (scenario.equals("latest")) {
            assertThat(preview).isNotNull();
            order.add(6, preview);
        } else {
            assertThat(preview).as("latest가 없으면 구역 제목까지 없다").isNull();
            assertThat(main.select(".mail-frame")).isEmpty();
        }
        List<Integer> at = order.stream().map(all::indexOf).toList();
        assertThat(at).doesNotContain(-1).isSorted();

        for (Element form : forms) {
            assertThat(form.select("button[type=submit]").text()).isEqualTo(BUTTON);
        }
        assertThat(steps.parent().select("ol.steps > li"))
                .extracting(Element::text)
                .containsExactly(
                        "01 매일 아침 탑10 메일 매일 아침 8시(KST)에 그날 GitHub Trending 1~10위 중 새로 들어온 레포는 자세히, 계속 있는 레포는 한 줄로 보내 드려요.",
                        "02 쉬운 한국어 설명과 주목받는 이유 무슨 레포인지, 왜 지금 뜨는지 README와 릴리스 노트를 바탕으로 짧게 알려 드려요.",
                        "03 웹 아카이브의 자세한 분석 지난 메일과 레포별 자세한 분석은 웹 아카이브에서 언제든 볼 수 있어요.");
        Elements dl = faq.parent().select("dl");
        assertThat(dl).hasSize(1);
        List<String> pairs = new ArrayList<>();
        for (Element e : dl.first().select("dt, dd")) {
            pairs.add(e.tagName() + ":" + e.text());
        }
        List<String> expected = new ArrayList<>();
        for (int i = 0; i < FAQ.size(); i++) {
            expected.add((i % 2 == 0 ? "dt:" : "dd:") + FAQ.get(i));
        }
        assertThat(pairs).containsExactlyElementsOf(expected);
        assertThat(textElement(main, "구독을 마치면 가장 최근 메일이 담긴 환영 메일을 바로 보내 드려요.")).isNotNull();
        assertThat(main.text()).doesNotContain("구독자", "후기");
        assertThat(doc.select("header a[href=/archive]")).isNotEmpty();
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
        assertThat(forms.get(0).select("button").hasClass("button--big")).isTrue();
        assertThat(forms.get(1).select("button").hasClass("button--big")).isFalse();
        Set<String> ids = new HashSet<>();
        for (Element e : doc.select("[id]")) {
            assertThat(ids.add(e.id())).as("같은 id: " + e.id()).isTrue();
        }
    }

    @Test
    void 메일_모양_틀은_머리와_날짜와_1_3위_항목과_전체_보기_링크다() throws Exception {
        Document doc = render("latest");
        DigestView digest = samples.digestFull();
        List<RepoCardView> top3 = digest.newRepos().subList(0, 3);
        Element frame = one(doc, ".mail-frame");

        Element head = one(frame, ".mail-frame__head");
        assertThat(head.select("picture, source")).isEmpty();
        Element logo = one(head, "img[src=/brand/svg/logo-horizontal.svg]");
        assertThat(logo.attr("alt")).isEqualTo("깃줍");
        assertThat(logo.attr("width")).isEqualTo("105");
        assertThat(logo.attr("height")).isEqualTo("40");
        Element sleepy = one(head, "img[src=/brand/svg/mole-04-sleepy.svg]");
        assertThat(sleepy.attr("alt")).isEqualTo("좋은 아침이에요");
        assertThat(sleepy.attr("width")).isEqualTo("44");
        assertThat(sleepy.attr("height")).isEqualTo("44");
        assertThat(head.text()).contains("좋은 아침이에요");
        assertThat(one(frame, ".mail-frame__date").text()).isEqualTo(digest.dateLabel());

        Elements items = frame.select(".mail-frame__item");
        assertThat(items).hasSize(top3.size());
        for (int i = 0; i < top3.size(); i++) {
            RepoCardView card = top3.get(i);
            Element item = items.get(i);
            assertThat(item.select(".rank-chip").text()).isEqualTo(card.rankLabel());
            Element face = one(item, "img[src^=/brand/svg/mole-]");
            assertThat(face.attr("src")).isEqualTo("/brand/svg/" + card.face().file() + ".svg");
            assertThat(face.attr("alt")).isEqualTo(card.face().alt());
            Element title = one(item, "a.mail-frame__hook");
            assertThat(title.attr("href")).isEqualTo(card.detailUrl());
            assertThat(title.text()).isEqualTo(card.hook() == null ? card.fullName() : card.hook());
            assertThat(item.select(".mail-frame__line").text())
                    .isEqualTo(card.oneLiner() == null ? "" : card.oneLiner());
            assertThat(item.select(".tag").text()).isEqualTo(card.entryTag() == null ? "" : card.entryTag());
        }
        Element more = one(frame, "a.mail-frame__more-link");
        assertThat(more.text()).isEqualTo(digest.dateLabel() + " 메일 전체 보기 →");
        assertThat(more.attr("href")).isEqualTo(digest.pageUrl());
        assertThat(doc.select("main h2 small").text()).isEqualTo(digest.dateLabel());
    }

    @Test
    void 표정은_face_값의_웹_파일과_메일과_같은_대체_글이고_hook이_없으면_레포_이름만_쓴다() throws Exception {
        Elements items = render("faces").select(".mail-frame__item");
        List<RepoCardView> cards = samples.digestFull().newRepos();
        List<RepoCardView> expected = List.of(
                cards.get(0), cards.get(3), samples.digestSmall().newRepos().get(2));
        assertThat(items).hasSize(3);
        assertThat(items)
                .extracting(
                        i -> i.select("img").attr("src") + " " + i.select("img").attr("alt"))
                .containsExactly(
                        "/brand/svg/mole-09-cheering.svg 오늘의 1위",
                        "/brand/svg/mole-03-surprised.svg 처음 들어온 레포",
                        "/brand/svg/mole-08-relieved.svg 다시 돌아온 레포");
        RepoCardView shortCard = expected.get(2);
        assertThat(shortCard.hook()).isNull();
        Element shortItem = items.get(2);
        assertThat(shortItem.select("a.mail-frame__hook").text()).isEqualTo(shortCard.fullName());
        assertThat(shortItem.select("a.mail-frame__hook").attr("href")).isEqualTo(shortCard.detailUrl());
        assertThat(shortItem.select(".mail-frame__line")).isEmpty();
    }

    @Test
    void 템플릿은_utext와_face_값_비교를_쓰지_않는다() throws Exception {
        String source = Files.readString(Path.of("src/main/resources/templates/pages/home.html"));
        assertThat(source).doesNotContain("th:utext", "face ==", "face.name", "toLowerCase", "${digest");
    }

    @Test
    void 첫_화면_CSS는_DESIGN_5_3_값이고_그라데이션은_첫머리_모눈에만_grid와_transparent로_쓴다() throws Exception {
        String css = RenderedCss.withoutComments(RenderedCss.publicPage(mvc));
        assertThat(RenderedCss.rootVariables(css))
                .containsEntry("--hero-min-height", "min(46rem, calc(100svh - 4rem))");
        assertThat(RenderedCss.declaration(css, ".intro-reason", "padding")).isEqualTo("var(--space-3) var(--space-4)");
        assertThat(RenderedCss.declaration(css, ".checkbox__input", "margin")).isEqualTo("var(--space-1) 0 0");
        assertThat(RenderedCss.declaration(css, ".hero", "min-height")).isEqualTo("var(--hero-min-height)");
        assertThat(RenderedCss.declaration(css, ".hero", "background-color")).isEqualTo("var(--surface)");
        assertThat(RenderedCss.declaration(css, ".button--big", "min-height")).isEqualTo("3.25rem");
        assertThat(RenderedCss.declaration(css, ".mail-frame", "border-radius")).isEqualTo("var(--radius-lg)");

        Matcher rules = Pattern.compile("([^{}]+)\\{[^{}]*gradient[^{}]*}").matcher(css);
        List<String> selectors = new ArrayList<>();
        while (rules.find()) {
            selectors.add(rules.group(1).trim());
        }
        assertThat(RenderedCss.declaration(css, ".hero", "background-image"))
                .isEqualTo("linear-gradient(var(--grid) 1px, transparent 1px),"
                        + " linear-gradient(90deg, var(--grid) 1px, transparent 1px)");
        assertThat(selectors).containsExactly(".hero");
    }

    private static Element one(Element root, String css) {
        Elements found = root.select(css);
        assertThat(found).as(css).hasSize(1);
        return found.first();
    }

    private static Element h2(Element root, String text) {
        Elements found = root.select("h2:containsOwn(" + text + ")");
        assertThat(found).as(text).hasSize(1);
        return found.first();
    }

    private static Element textElement(Element root, String text) {
        Elements found = root.getElementsMatchingOwnText(Pattern.compile("^" + Pattern.quote(text) + "$"));
        assertThat(found).as(text).hasSize(1);
        return found.first();
    }
}
