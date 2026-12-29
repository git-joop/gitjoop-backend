package com.gitjoop.web.pages;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.gitjoop.core.view.InquiryForm;
import com.gitjoop.web.WebSliceTest;
import com.gitjoop.web.rules.RenderedCss;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Objects;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

/** FE-063 수용 기준: 문의 화면 W14·W15의 문구, 오류 모양, 숨은 칸 (F-059, 04-ui-design.md §7.4·§7.10, DESIGN.md §11.8). */
@WebSliceTest
@ActiveProfiles("local")
class ContactPagesTest {

    static final String HINT = "이름이나 연락처 같은 개인정보는 적지 말아 주세요.";
    static final String WITHOUT_CONTACT = "답장은 드리지 않아요. 보내 주신 내용은 1년 뒤에 지워요. 개인정보 처리방침";

    @Autowired
    MockMvc mvc;

    String html(String page, String scenario) throws Exception {
        return mvc.perform(get("/_dev/preview/pages/" + page).param("scenario", scenario))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
    }

    Document contact(String scenario) throws Exception {
        return Jsoup.parse(html("contact", scenario));
    }

    static Element one(Document doc, String selector) {
        assertThat(doc.select(selector)).as(selector).hasSize(1);
        return Objects.requireNonNull(doc.selectFirst(selector));
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(
            delimiter = '|',
            nullValues = "-",
            value = {
                "blank    | bug     | 어느 화면에서 무엇이 이상했는지 적어 주세요.       | -",
                "empty    | opinion | 있으면 좋겠는 기능이나 아쉬운 점을 적어 주세요. | 내용을 적어 주세요.",
                "too-long | bug     | 어느 화면에서 무엇이 이상했는지 적어 주세요.       | 1,000자까지 적을 수 있어요.",
                "limited  | bug     | 어느 화면에서 무엇이 이상했는지 적어 주세요.       | 지금은 문의를 더 받을 수 없어요. 나중에 다시 보내 주세요."
            })
    void 시나리오마다_문구와_고른_종류와_안내_글이_정해져_있다(String scenario, String kind, String placeholder, String error)
            throws Exception {
        Document doc = contact(scenario);

        assertThat(one(doc, "main h1").html().replaceAll("\\s*<br>\\s*", "<br>"))
                .isEqualTo("고칠 점이나 의견이<br>있으면 알려 주세요");
        assertThat(one(doc, "form.contact-form fieldset > legend").text()).isEqualTo("종류");
        assertThat(doc.select("fieldset label").eachText()).containsExactly("오류 신고", "의견", "기타");
        assertThat(doc.select("input[name=kind]").eachAttr("value")).containsExactly("bug", "opinion", "other");
        assertThat(doc.select("input[name=kind]").eachAttr("data-placeholder"))
                .containsExactly("어느 화면에서 무엇이 이상했는지 적어 주세요.", "있으면 좋겠는 기능이나 아쉬운 점을 적어 주세요.", "하고 싶은 말을 적어 주세요.");
        assertThat(doc.select("input[name=kind][checked]").eachAttr("value")).containsExactly(kind);
        assertThat(one(doc, "label[for=contact-content]").text()).isEqualTo("내용");
        assertThat(one(doc, "textarea#contact-content[name=content]").attr("placeholder"))
                .isEqualTo(placeholder);
        assertThat(doc.select(".contact-form__below > p").eachText()).containsExactly(HINT, "1,000자까지");
        assertThat(doc.select("form .field__error").eachText()).isEqualTo(error == null ? List.of() : List.of(error));
        assertThat(one(doc, "form button[type=submit]").text()).isEqualTo("보내기");
        assertThat(one(doc, "form > button + p").text()).isEqualTo(WITHOUT_CONTACT);
        assertThat(one(doc, "form > button + p a").attr("href")).isEqualTo("/privacy");
    }

    @ParameterizedTest
    @ValueSource(strings = {"empty", "too-long"})
    void 내용_오류는_칸_바로_아래에_있고_칸이_오류와_안내를_가리킨다(String scenario) throws Exception {
        Document doc = contact(scenario);
        Element content = one(doc, "textarea");

        assertThat(content.attr("aria-invalid")).isEqualTo("true");
        assertThat(content.attr("aria-describedby")).isEqualTo("contact-content-error contact-content-hint");
        assertThat(one(doc, "textarea + .field__error").id()).isEqualTo("contact-content-error");
        assertThat(one(doc, "#contact-content-hint").text()).isEqualTo(HINT);
    }

    @Test
    void 개수_제한은_버튼_바로_위에_있고_내용_칸은_오류_모양이_아니다() throws Exception {
        Document doc = contact("limited");

        assertThat(doc.select("form > .field__error + button")).hasSize(1);
        assertThat(one(doc, "textarea").hasAttr("aria-invalid")).isFalse();
        assertThat(one(doc, "textarea").hasAttr("aria-describedby")).isFalse();
        assertThat(one(doc, "textarea").wholeText().strip()).isNotEmpty();
    }

    /** 브라우저는 여는 태그 바로 뒤 줄바꿈 하나를 버리므로, 서버가 하나를 더 두어 적은 글의 첫 줄바꿈이 남게 한다. */
    @Test
    void 적은_내용은_여는_태그_뒤_줄바꿈_하나_다음에_그대로_있다() throws Exception {
        assertThat(html("contact", "blank")).containsPattern("<textarea[^>]*>\n</textarea>");
        assertThat(html("contact", "too-long")).containsPattern("<textarea[^>]*>\n[^<\n]{1001}</textarea>");
    }

    @Test
    void 숨은_칸은_보이지_않고_Tab으로_갈_수_없고_라벨이_있다() throws Exception {
        Document doc = contact("blank");
        Element trap = one(doc, "input[name=website]");

        assertThat(trap.attr("type")).isEqualTo("text");
        assertThat(trap.attr("tabindex")).isEqualTo("-1");
        assertThat(trap.attr("autocomplete")).isEqualTo("off");
        assertThat(one(doc, "label[for=" + trap.id() + "]").text()).isEqualTo("이 칸은 비워 두세요");
        assertThat(Objects.requireNonNull(trap.parent()).attr("aria-hidden")).isEqualTo("true");
        assertThat(trap.parent().className()).isEqualTo("contact-form__blank");
        assertThat(RenderedCss.declaration(RenderedCss.publicPage(mvc), ".contact-form__blank", "display"))
                .isEqualTo("none");
    }

    @Test
    void 브라우저가_먼저_막거나_글을_자르지_않고_글자_수를_읽어_주지_않는다() throws Exception {
        Document doc = contact("blank");
        assertThat(doc.select("[maxlength], [required], form [aria-live], .subscribe-form"))
                .isEmpty();
        assertThat(doc.select("script").eachAttr("src")).containsExactly("/js/contact.js");
    }

    @Test
    void 연락처가_비면_답이_필요하면_문장만_없다() throws Exception {
        assertThat(contact("blank").text()).contains(WITHOUT_CONTACT).doesNotContain("답이 필요하면");
    }

    @Nested
    @TestPropertySource(properties = "gitjoop.site.contact=contact@gitjoop.test")
    class 연락처가_있으면 {

        @Test
        void 메일_주소가_글자로만_보인다() throws Exception {
            Document doc = contact("blank");
            assertThat(one(doc, "form > button + p").text())
                    .isEqualTo("답장은 드리지 않아요. 답이 필요하면 contact@gitjoop.test으로 메일을 보내 주세요."
                            + " 보내 주신 내용은 1년 뒤에 지워요. 개인정보 처리방침");
            assertThat(doc.select("a[href^=mailto], a:contains(contact@)")).isEmpty();
        }
    }

    @Test
    void 보낸_뒤_화면의_문구와_버튼() throws Exception {
        Document doc = Jsoup.parse(html("contact-sent", "default"));

        assertThat(one(doc, "main h1").text()).isEqualTo("잘 받았어요");
        assertThat(one(doc, ".hill__copy > h1 + p.hill__text").text()).isEqualTo("알려 주셔서 고마워요. 하나씩 읽고 깃줍을 고치는 데 쓸게요.");
        assertThat(one(doc, "p.hill__text + .hill__actions:last-child > a.button")
                        .text())
                .isEqualTo("아카이브 둘러보기");
        assertThat(one(doc, ".hill__actions a").attr("href")).isEqualTo("/archive");
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({
        "contact, blank, hill hill--form, scene-letter-star, scene--hill-letter-star",
        "contact-sent, default, hill, mole-09-cheering, scene--hill-mole-09-cheering"
    })
    void 언덕과_굴_안_그림이_정해져_있고_머리에는_문의하기가_없다(String page, String scenario, String hill, String inside, String modifier)
            throws Exception {
        Document doc = Jsoup.parse(html(page, scenario));

        assertThat(doc.body().className()).isEqualTo("burrow burrow--hill");
        assertThat(one(doc, "main > section").className()).isEqualTo(hill);
        Element scene = one(doc, "main > .hill > .hill__copy + .scene");
        assertThat(scene.className()).isEqualTo("scene scene--hill " + modifier);
        assertThat(scene.attr("aria-hidden")).isEqualTo("true");
        assertThat(scene.select("> img").eachAttr("src")).containsExactly("/brand/svg/" + inside + ".svg");
        assertThat(doc.select("header a[href=/contact]")).isEmpty();
        assertThat(doc.select("footer a[href=/contact]").eachText()).containsExactly("문의하기");
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "mail/daily.html",
                "mail/daily.txt",
                "mail/welcome.html",
                "mail/welcome.txt",
                "mail/verify.html",
                "mail/verify.txt"
            })
    void 메일에는_문의하기가_없다(String mail) throws Exception {
        String body = mvc.perform(get("/_dev/preview/" + mail))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
        assertThat(body).isNotBlank().doesNotContain("문의하기", "/contact");
    }

    @ParameterizedTest
    @ValueSource(strings = {"home", "repo-archive", "archive-list", "archive-detail", "repo", "subscribe", "privacy"})
    void 다른_화면의_머리에도_문의하기가_없고_꼬리말에만_있다(String page) throws Exception {
        Document doc = Jsoup.parse(mvc.perform(get("/_dev/preview/pages/" + page))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8));
        assertThat(doc.select("header.site-header")).hasSize(1);
        assertThat(doc.select("a[href=/contact]"))
                .hasSize(1)
                .allSatisfy(a -> assertThat(a.closest("footer")).isNotNull());
    }

    @Test
    void W14_모양은_DESIGN_11_8_값이다() throws Exception {
        String css = RenderedCss.withoutComments(RenderedCss.publicPage(mvc));

        assertThat(RenderedCss.rule(css, ".burrow--hill .contact-form,\n.burrow--hill .subscribe-form"))
                .contains("max-width: 30rem;", "gap: var(--space-5);");
        assertThat(RenderedCss.rule(css, ".contact-kinds__list"))
                .contains("grid-template-columns: repeat(3, minmax(0, 1fr));", "gap: var(--space-2);");
        assertThat(RenderedCss.rule(css, ".contact-kinds__label"))
                .contains(
                        "min-height: 3.125rem;",
                        "border: var(--border-field) solid var(--field-line);",
                        "border-radius: var(--radius-md);",
                        "background: var(--field);",
                        "color: var(--on-paper);");
        assertThat(RenderedCss.rule(css, ".contact-kinds__input:checked + .contact-kinds__label"))
                .contains("border-color: var(--on-paper);", "background: var(--seat-lead);", "font-weight: 700;");
        assertThat(RenderedCss.rule(css, ".contact-kinds__input:focus + .contact-kinds__label"))
                .contains("outline: 2px solid var(--ink-link);", "outline-offset: 2px;");
        assertThat(RenderedCss.rule(css, ".contact-kinds__input"))
                .contains("inset: 0;", "opacity: 0;")
                .doesNotContain("display");
        assertThat(RenderedCss.rule(css, ".burrow .contact-form__content"))
                .contains("min-height: 10rem;", "padding-block: var(--space-3);", "resize: vertical;");
        assertThat(RenderedCss.rule(css, ".contact-form__count"))
                .contains("white-space: nowrap;", "font-variant-numeric: tabular-nums;");
        assertThat(RenderedCss.rule(css, ".contact-form__count--over"))
                .contains("color: var(--error);", "font-weight: 700;");
    }

    @Test
    void 빈_폼의_안내_글은_처음_고른_종류의_것이다() throws Exception {
        assertThat(one(contact("blank"), "textarea").attr("placeholder"))
                .isEqualTo(InquiryForm.blank().placeholder());
    }
}
