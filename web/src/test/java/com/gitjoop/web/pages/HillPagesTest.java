package com.gitjoop.web.pages;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.gitjoop.web.WebSliceTest;
import com.gitjoop.web.rules.RenderedCss;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.regex.Pattern;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;

/** FE-042 수용 기준: 글이 짧은 화면(W2~W7·W12·500)의 땅굴 모양 (DEC-44, DESIGN.md §11.8). 문구와 폼 동작은 {@link SubscribePagesTest}가 본다. */
@WebSliceTest
class HillPagesTest {

    @Autowired
    MockMvc mvc;

    Document render(String template) throws Exception {
        String scenario = template.equals("pages/subscribe") ? "blank" : "default";
        return Jsoup.parse(
                mvc.perform(get(SubscribePageProbeController.PATH + template).param("scenario", scenario))
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse()
                        .getContentAsString(StandardCharsets.UTF_8));
    }

    String css() throws Exception {
        return RenderedCss.publicPage(mvc);
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(
            nullValues = "-",
            value = {
                "pages/subscribe, -, scene-letter-star, scene--hill-letter-star",
                "pages/subscribe-sent, -, scene-letter-star, scene--hill-letter-star",
                "pages/verify, -, scene-star, scene--hill-star",
                "pages/verify-done, -, mole-09-cheering, scene--hill-mole-09-cheering",
                "pages/verify-expired, -, scene-letter, scene--hill-letter",
                "pages/unsubscribe, -, scene-letter, scene--hill-letter",
                "pages/unsubscribe-done, -, scene-star, scene--hill-star",
                "error/404, -empty, mole-11-confused, scene--hill-mole-11-confused",
                "error/500, -empty, mole-10-crying, scene--hill-mole-10-crying"
            })
    void 글_아래에_언덕_하나가_있고_굴_안_그림이_화면마다_정해져_있다(String template, String variant, String inside, String modifier)
            throws Exception {
        Document doc = render(template);
        String kind = variant == null ? "" : variant;

        assertThat(doc.body().classNames()).containsExactly("burrow", "burrow--hill");
        assertThat(doc.select("main > *")).hasSize(1);
        assertThat(doc.select("main > .hill > .wrap.hill__copy > h1")).hasSize(1);
        Element scene = doc.selectFirst("main > .hill > .hill__copy + .scene");
        assertThat(scene).isNotNull();
        assertThat(scene.classNames()).containsExactly("scene", "scene--hill", modifier);
        assertThat(scene.attr("aria-hidden")).isEqualTo("true");
        assertThat(scene.select("picture > source").stream()
                        .map(s -> s.attr("media") + " " + s.attr("srcset") + " " + size(s)))
                .containsExactly(
                        "(prefers-color-scheme: dark) and (min-width: 40em) " + hill("desktop" + kind + "-dark")
                                + " 1280x460",
                        "(prefers-color-scheme: dark) " + hill("mobile" + kind + "-dark") + " 360x250",
                        "(min-width: 40em) " + hill("desktop" + kind) + " 1280x460");
        Element ground = scene.selectFirst("picture > img:last-child");
        assertThat(ground).isNotNull();
        assertThat(ground.attr("src") + " " + size(ground)).isEqualTo(hill("mobile" + kind) + " 360x250");
        assertThat(scene.select("> img").eachAttr("src")).containsExactly("/brand/svg/" + inside + ".svg");
        assertThat(doc.select("main img")).hasSize(2).allSatisfy(img -> {
            assertThat(img.hasAttr("alt")).isTrue();
            assertThat(img.attr("alt")).isEmpty();
        });
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({
        ".scene--hill .scene__item, 29.6%, 11.6%",
        ".scene--hill-star .scene__item, 25.5%, 10%",
        ".scene--hill-mole-09-cheering .mole, 30.5%, 13.3%",
        ".scene--hill-mole-11-confused .mole, 35.9%, 15.4%",
        ".scene--hill-mole-10-crying .mole, 26%, 11.1%"
    })
    void 굴_안_그림의_폭은_언덕_폭의_비율이다(String selector, String narrow, String wide) throws Exception {
        String css = css();
        assertThat(RenderedCss.declaration(css, selector, "width")).isEqualTo(narrow);
        assertThat(RenderedCss.declaration(RenderedCss.minWidth(css, "40em"), selector, "width"))
                .isEqualTo(wide);
    }

    @Test
    void 굴_안_그림의_자리는_굴_가운데와_굴_바닥이다() throws Exception {
        String css = css();
        String wide = RenderedCss.minWidth(css, "40em");
        String both = ".scene--hill .scene__item,\n.scene--hill .mole";
        assertThat(RenderedCss.rule(css, both)).contains("left: 50%;", "transform: translateX(-50%);");
        assertThat(RenderedCss.rule(wide, both)).contains("left: 72.66%;");
        assertThat(RenderedCss.declaration(css, ".scene--hill .scene__item", "bottom"))
                .isEqualTo("27.4%");
        assertThat(RenderedCss.declaration(wide, ".scene--hill .scene__item", "bottom"))
                .isEqualTo("22.2%");
        assertThat(Pattern.compile("\\.scene--hill \\.mole \\{[^}]*bottom: ([^;]+);")
                        .matcher(css)
                        .results()
                        .map(m -> m.group(1)))
                .as("폭과 상관없이 굴 바닥")
                .containsExactly("12%");
    }

    @Test
    void 하늘은_언덕_끝까지이고_60em부터_글이_언덕_위에_겹치되_아래를_비운다() throws Exception {
        String css = css();
        assertThat(RenderedCss.declaration(css, ".hill", "background"))
                .isEqualTo("linear-gradient(var(--sky-top), var(--sky-read))");
        assertThat(RenderedCss.declaration(css, ".burrow--hill main", "flex"))
                .as("남는 높이는 꼬리말 아래로")
                .isEqualTo("none");
        assertThat(RenderedCss.declaration(css, ".hill__copy", "padding-bottom"))
                .as("60em 미만은 글 아래 12px 뒤에 언덕")
                .isEqualTo("var(--space-3)");
        String split = RenderedCss.minWidth(css, "60em");
        assertThat(RenderedCss.rule(split, ".hill"))
                .contains("min-height: calc(100vw * 460 / 1280 + 96px);", "padding-bottom: max(11.5rem, 14vw);");
        assertThat(RenderedCss.rule(split, ".scene--hill"))
                .contains("position: absolute;", "inset: auto 0 0;", "z-index: -1;");
        assertThat(RenderedCss.declaration(css, ".hill", "isolation")).isEqualTo("isolate");
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({".hill__text, 28rem", ".burrow--hill .subscribe-form, 30rem"})
    void 글과_W2_폼의_최대_폭은_한_번만_정한다(String selector, String width) throws Exception {
        String css = css();
        assertThat(RenderedCss.declaration(css, selector, "max-width")).isEqualTo(width);
        assertThat(Pattern.compile(Pattern.quote(selector) + "[^{}]*\\{[^}]*max-width")
                        .matcher(css)
                        .results())
                .as("40em·60em 블록에서 폭을 다시 정하지 않는다")
                .hasSize(1);
    }

    @Test
    void 제목과_버튼_줄은_폭을_좁힌_글_밖에_있다() throws Exception {
        for (String template : List.of(
                "pages/subscribe-sent",
                "pages/verify",
                "pages/verify-done",
                "pages/verify-expired",
                "pages/unsubscribe",
                "pages/unsubscribe-done",
                "error/404",
                "error/500")) {
            Document doc = render(template);
            assertThat(doc.select(".hill__copy > h1 + p.hill__text + .hill__actions:last-child"))
                    .as(template)
                    .hasSize(1);
            assertThat(doc.select(".hill__actions .button")).as(template).hasSize(1);
            assertThat(doc.select(".hill__text .button, .hill__text h1, .hill__text a"))
                    .as(template)
                    .isEmpty();
        }
        assertThat(render("pages/subscribe").select(".hill--form > .hill__copy > h1 + form.subscribe-form"))
                .hasSize(1);
    }

    @Test
    void 제목_크기는_33px_46px이고_W2만_좁은_화면에서_29px이다() throws Exception {
        String css = css();
        String wide = RenderedCss.minWidth(css, "40em");
        assertThat(RenderedCss.declaration(css, ".hill h1", "font-size")).isEqualTo("2.0625rem");
        assertThat(RenderedCss.declaration(css, ".hill--form h1", "font-size")).isEqualTo("1.8125rem");
        assertThat(RenderedCss.declaration(wide, ".hill h1", "font-size")).isEqualTo("2.875rem");
        assertThat(RenderedCss.rule(wide, ".hill--form h1")).doesNotContain("font-size");
        assertThat(RenderedCss.declaration(css, ".hill__text", "color")).isEqualTo("var(--text-soft)");
        assertThat(RenderedCss.declaration(wide, ".hill__text", "font-size")).isEqualTo("1.0625rem");
    }

    @Test
    void 주_버튼은_별색이고_수신_거부만_중립이며_그림자는_구독하기에만_있다() throws Exception {
        String css = css();
        assertThat(RenderedCss.rule(css, ".hill__actions .button"))
                .contains(
                        "min-height: 3.125rem;",
                        "border-radius: var(--radius-md);",
                        "background: var(--star);",
                        "color: var(--on-star);",
                        "font-size: 1rem;");
        assertThat(RenderedCss.rule(css, ".hill__actions .button--neutral"))
                .contains(
                        "border: var(--border-thin) solid var(--field-line);",
                        "background: var(--card);",
                        "color: var(--ink);");
        assertThat(css).doesNotContainPattern("\\.hill[^{}]*\\{[^}]*box-shadow");
        assertThat(RenderedCss.rule(css, ".hill__actions")).contains("flex-wrap: wrap;", "gap: var(--space-3) 22px;");
        assertThat(RenderedCss.rule(css, ".hill__link")).contains("font-weight: 700;", "text-decoration: underline;");
    }

    @Test
    void 오류가_난_입력_칸은_2px_error_테두리다() throws Exception {
        assertThat(RenderedCss.declaration(css(), ".burrow .field__input[aria-invalid=\"true\"]", "border"))
                .isEqualTo("var(--border-thick) solid var(--error)");
    }

    private static String hill(String name) {
        return "/brand/svg/scene-hill-" + name + ".svg";
    }

    private static String size(Element e) {
        return e.attr("width") + "x" + e.attr("height");
    }
}
