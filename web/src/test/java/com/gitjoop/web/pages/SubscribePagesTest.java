package com.gitjoop.web.pages;

import static com.gitjoop.web.pages.ArchivePagesTest.count;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.gitjoop.core.subscription.SubscribeResult;
import com.gitjoop.core.subscription.SubscriptionService;
import com.gitjoop.core.view.PageMeta;
import com.gitjoop.core.view.SubscribeError;
import com.gitjoop.web.WebSliceTest;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * FE-003 수용 기준: 구독·안내 화면 W2~W7, W11, W12(error/404), 500(error/500).
 * 템플릿만 보는 검사는 {@link SubscribePageProbeController}로, 실제 경로를 거치는 검사는 BE-010·BE-011 컨트롤러로 렌더링한다.
 */
@WebSliceTest
class SubscribePagesTest {

    static final Path TEMPLATES = Path.of("src/main/resources/templates");
    static final String ESCAPED_TOKEN = "tok-&lt;&amp;&quot;&gt;&#39;_1";

    @Autowired
    MockMvc mvc;
    /** {@link WebSliceTest}가 목 빈으로 둔다. */
    @Autowired
    SubscriptionService subscriptions;

    String render(String template, String scenario) throws Exception {
        return mvc.perform(get(SubscribePageProbeController.PATH + template).param("scenario", scenario))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
    }

    /** 이 티켓 10개 화면과 시나리오 전부. */
    static Stream<Arguments> 모든_화면() {
        return Stream.of(
                Arguments.of("pages/subscribe", "blank"),
                Arguments.of("pages/subscribe", "invalid-email"),
                Arguments.of("pages/subscribe", "consent-required"),
                Arguments.of("pages/subscribe", "no-errors"),
                Arguments.of("pages/subscribe-sent", "default"),
                Arguments.of("pages/verify", "default"),
                Arguments.of("pages/verify-done", "preview-mode"),
                Arguments.of("pages/verify-done", "live"),
                Arguments.of("pages/verify-expired", "default"),
                Arguments.of("pages/unsubscribe", "default"),
                Arguments.of("pages/unsubscribe-done", "default"),
                Arguments.of("pages/privacy", "with-contact"),
                Arguments.of("pages/privacy", "no-contact"),
                Arguments.of("error/404", "default"),
                Arguments.of("error/500", "default"));
    }

    // ── 제목·본문·버튼 문구 (04-ui-design.md §7.4) ─────────────────

    /** 화면, 시나리오, 제목, 본문, 버튼·링크(문구 → 주소). */
    static Stream<Arguments> 안내_화면_문구() {
        return Stream.of(
                Arguments.of(
                        "pages/subscribe-sent",
                        "default",
                        "메일함을 확인해 주세요",
                        "입력하신 주소로 인증 메일을 보냈어요. 24시간 안에 메일 속 링크를 눌러야 구독이 완료돼요. 메일이 안 보이면 스팸함도 확인해 주세요.",
                        List.of("아카이브 둘러보기", "/archive")),
                Arguments.of("pages/verify", "default", "구독을 확인해 주세요", "아래 버튼을 누르면 구독이 완료돼요.", List.of()),
                Arguments.of(
                        "pages/verify-done",
                        "live",
                        "구독이 완료됐어요",
                        "다음 아침 8시 메일부터 주운 저장소를 보내 드릴게요.",
                        List.of("지난 메일 먼저 보기", "/archive/dates")),
                Arguments.of(
                        "pages/verify-done",
                        "preview-mode",
                        "구독이 완료됐어요",
                        "정식 발송이 시작되면 아침 8시에 보내 드려요.",
                        List.of("지난 메일 먼저 보기", "/archive/dates")),
                Arguments.of(
                        "pages/verify-expired",
                        "default",
                        "링크가 만료됐어요",
                        "인증 링크는 24시간 동안만 쓸 수 있어요. 새 링크를 받은 경우 이전 링크는 쓸 수 없어요. 다시 신청해 주세요.",
                        List.of("다시 신청하기", "/subscribe")),
                Arguments.of(
                        "pages/unsubscribe",
                        "default",
                        "메일을 그만 받으시겠어요?",
                        "버튼을 누르면 이메일 주소가 바로 삭제되고, 다음 메일부터 보내지 않아요.",
                        List.of("계속 받을래요", "/archive")),
                Arguments.of(
                        "pages/unsubscribe-done",
                        "default",
                        "수신 거부가 완료됐어요",
                        "이메일 주소를 삭제했어요. 그동안 함께해 주셔서 고마워요.",
                        List.of("다시 구독하기", "/subscribe", "지난 메일 보기", "/archive/dates")),
                Arguments.of(
                        "error/404",
                        "default",
                        "주울 게 없는 곳이에요",
                        "주소를 다시 확인해 주세요. (404)",
                        List.of("아카이브로", "/archive", "홈으로", "/")),
                Arguments.of("error/500", "default", "잠시 문제가 생겼어요", "조금 뒤에 다시 시도해 주세요.", List.of("홈으로", "/")));
    }

    @ParameterizedTest(name = "{0}?scenario={1}")
    @MethodSource("안내_화면_문구")
    void 안내_화면의_제목_본문_버튼_문구가_표와_같다(String template, String scenario, String title, String body, List<String> links)
            throws Exception {
        String main = main(render(template, scenario));
        String text = text(main);

        assertThat(count(main, "<h1")).isEqualTo(1);
        assertThat(main).contains("<h1>" + title + "</h1>");
        assertThat(text).contains(body);
        for (int i = 0; i < links.size(); i += 2) {
            assertThat(main)
                    .containsPattern("<a( class=\"[^\"]*\")? href=\"" + Pattern.quote(links.get(i + 1)) + "\">"
                            + Pattern.quote(links.get(i)) + "</a>");
        }
    }

    @Test
    void W4a와_W6의_POST_버튼_문구와_W6의_중립_버튼() throws Exception {
        assertThat(main(render("pages/verify", "default")))
                .contains("<button class=\"button\" type=\"submit\">구독 확인</button>");
        assertThat(main(render("pages/unsubscribe", "default")))
                .contains("<button class=\"button button--neutral\" type=\"submit\">수신 거부</button>");
    }

    @Test
    void W4는_previewMode에_따라_한_문구만_나오고_내일이라고_쓰지_않는다() throws Exception {
        String live = text(main(render("pages/verify-done", "live")));
        String preview = text(main(render("pages/verify-done", "preview-mode")));
        assertThat(live).doesNotContain("정식 발송이 시작되면");
        assertThat(preview).doesNotContain("다음 아침 8시 메일부터");
        assertThat(live + preview).doesNotContain("내일");
    }

    @Test
    void W2_구독_폼은_POST_subscribe이고_브라우저_검사로_이메일_형식과_동의를_요구한다() throws Exception {
        Element form = Jsoup.parse(render("pages/subscribe", "blank")).selectFirst("form.subscribe-form");
        assertThat(form).isNotNull();
        assertThat(form.attr("method")).isEqualTo("post");
        assertThat(form.attr("action")).isEqualTo("/subscribe");
        assertThat(form.select("input[type=email][name=email][required]")).hasSize(1);
        assertThat(form.select("input[type=checkbox][name=consent][value=true][required]"))
                .hasSize(1);
    }

    @Test
    void W3은_입력한_이메일_주소를_보여주지_않는다() throws Exception {
        String html = render("pages/subscribe-sent", "default");
        assertThat(html).doesNotContain(SubscribePageProbeController.TYPED_EMAIL, "@example.com");
        assertThat(main(html)).doesNotContain("@", "<input", "<form");
    }

    @Test
    void W6은_이메일_주소를_보여주지_않는다() throws Exception {
        assertThat(main(render("pages/unsubscribe", "default"))).doesNotContain("@");
    }

    // ── 구독 폼 오류 (04-ui-design.md §8.3) ─────────────────────────

    @Test
    void invalid_email이면_형식_오류_문구가_나오고_입력한_이메일이_유지된다() throws Exception {
        String html = render("pages/subscribe", "invalid-email");
        assertThat(html).contains("이메일 주소 형식을 확인해 주세요.", "value=\"not-an-email\"", "aria-invalid=\"true\"");
        assertThat(html).doesNotContain("동의가 필요해요.");
    }

    @Test
    void consent_required면_동의_오류_문구가_나오고_입력한_이메일이_유지된다() throws Exception {
        String html = render("pages/subscribe", "consent-required");
        assertThat(html).contains("동의가 필요해요.", "value=\"reader@example.com\"");
        assertThat(html).doesNotContain("이메일 주소 형식을 확인해 주세요.");
    }

    @ParameterizedTest
    @ValueSource(strings = {"blank", "no-errors"})
    void 오류가_없으면_빈_Set이든_null이든_오류_문구가_없다(String scenario) throws Exception {
        String html = render("pages/subscribe", scenario);
        assertThat(html).doesNotContain("이메일 주소 형식을 확인해 주세요.", "동의가 필요해요.", "aria-invalid");
    }

    @Test
    void W2는_전체_구독_폼이고_동의_안내_다섯_줄과_처리방침_링크가_있다() throws Exception {
        String main = main(render("pages/subscribe", "blank"));
        assertThat(main)
                .contains(
                        "<form class=\"subscribe-form\" method=\"post\" action=\"/subscribe\">",
                        "[필수] 개인정보 수집·이용에 동의해요",
                        "<a class=\"field__privacy-link\" href=\"/privacy\">개인정보 처리방침 전체 보기</a>",
                        "<button class=\"button button--block\" type=\"submit\">구독하기</button>");
        assertConsentNotice(main);
    }

    static void assertConsentNotice(String html) {
        Element doc = Jsoup.parse(html);
        assertThat(doc.select("form .field--consent > label + .field__summary > li")
                        .eachText())
                .containsExactly(
                        "수집 항목: 이메일 주소, 동의 일시, 구독·발송 기록",
                        "이용 목적: 메일 발송",
                        "보관 기간: 구독하는 동안(수신 거부하면 바로 삭제)",
                        "동의하지 않을 수 있지만, 그러면 구독할 수 없어요.",
                        "만 14세 이상만 구독할 수 있어요.");
        assertThat(doc.select("form .field__summary + .field__privacy")).hasSize(1);
        assertThat(doc.select("form .field__notice, form details, form .field__summary[hidden]"))
                .isEmpty();
        assertThat(doc.select("form input[type=checkbox]")).hasSize(1);
        assertThat(doc.select("[id]").eachAttr("id")).doesNotHaveDuplicates();
    }

    /** 실제 POST /subscribe(BE-010) 오류 응답이 이 화면으로 오류 문구와 입력값을 보여준다. W1에서 보낸 폼도 같은 경로다. */
    @ParameterizedTest
    @MethodSource("실제_구독_오류")
    void 실제_POST_subscribe_오류_응답에_오류_문구와_입력한_이메일이_나온다(
            String email, String consent, Set<SubscribeError> errors, String message) throws Exception {
        given(subscriptions.subscribe(anyString(), anyBoolean())).willReturn(SubscribeResult.rejected(errors));
        MockHttpServletRequestBuilder request = post("/subscribe").param("email", email);
        if (consent != null) {
            request.param("consent", consent);
        }
        String html = mvc.perform(request)
                .andExpect(status().isBadRequest())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertThat(html).contains(message, "value=\"" + email + "\"", "<html lang=\"ko\">");
        assertConsentNotice(html);
    }

    static Stream<Arguments> 실제_구독_오류() {
        return Stream.of(
                Arguments.of("not-an-email", "true", Set.of(SubscribeError.INVALID_EMAIL), "이메일 주소 형식을 확인해 주세요."),
                Arguments.of("me@example.com", null, Set.of(SubscribeError.CONSENT_REQUIRED), "동의가 필요해요."));
    }

    // ── 구독 확인·수신 거부: POST 버튼 하나, 숨은 토큰, 자바스크립트 없음 ─────

    @ParameterizedTest
    @ValueSource(strings = {"pages/verify", "pages/unsubscribe"})
    void 구독_확인과_수신_거부는_토큰을_숨은_필드로_보내는_POST_버튼_하나다(String template) throws Exception {
        String main = main(render(template, "default"));
        String action = template.equals("pages/verify") ? "/subscribe/verify" : "/unsubscribe";

        assertThat(count(main, "<form")).isEqualTo(1);
        assertThat(count(main, "<button")).isEqualTo(1);
        assertThat(main)
                .contains(
                        "<form method=\"post\" action=\"" + action + "\">",
                        "<input type=\"hidden\" name=\"token\" value=\"" + ESCAPED_TOKEN + "\">");
        // 폼 안에는 숨은 토큰과 버튼만 있다
        String form = main.substring(main.indexOf("<form"), main.indexOf("</form>"));
        assertThat(count(form, "<input")).isEqualTo(1);
        assertThat(form).doesNotContain("type=\"text\"", "type=\"email\"");
    }

    @Test
    void 이_티켓의_화면에_자바스크립트가_없다() throws Exception {
        Pattern handler = Pattern.compile("\\son[a-z]+\\s*=", Pattern.CASE_INSENSITIVE);
        for (Arguments a : 모든_화면().toList()) {
            String html = render((String) a.get()[0], (String) a.get()[1]);
            assertThat(html)
                    .as(a.get()[0] + "")
                    .doesNotContainIgnoringCase("<script")
                    .doesNotContain("javascript:");
            assertThat(handler.matcher(html).find()).as(a.get()[0] + " on* 속성").isFalse();
        }
    }

    // ── 처리방침 (planning/02 §5.1) ────────────────────────────────

    @Test
    void 처리방침에_14개_항목이_모두_있다() throws Exception {
        String main = main(render("pages/privacy", "with-contact"));
        String text = text(main);
        for (String heading : List.of(
                "수집 항목",
                "이용 목적",
                "보관 기간",
                "파기 절차와 방법",
                "처리 위탁",
                "국외 이전",
                "제3자 제공",
                "안전성 확보 조치",
                "만 14세 미만",
                "자동 수집",
                "이용자 권리",
                "개인정보 보호책임자",
                "피해 구제",
                "시행일")) {
            assertThat(main).contains("<h2 class=\"policy-item__title\">" + heading + "</h2>");
        }
        assertThat(text)
                .contains(
                        "이메일 주소, 수집·이용 동의 일시", // 수집 항목
                        "깃줍 메일(인증 메일, 환영 메일, 정기 메일) 발송", // 이용 목적
                        "수신 거부하면 바로 삭제해요",
                        "24시간 안에 인증하지 않은 신청은 삭제해요", // 보관 기간
                        "메일 발송: Resend(Plus Five Five, Inc.)", // 처리 위탁 (site.mailProcessor)
                        "이전받는 자: Resend(Plus Five Five, Inc.)",
                        "privacy@resend.com",
                        "이전되는 국가: 미국",
                        "이전되는 항목: 이메일 주소, 메일 내용", // 국외 이전
                        "이전 목적: 메일 발송",
                        "메일을 보낼 때 네트워크로 전송",
                        "위탁 계약 기간. 계약이 끝나면 90일 안에 삭제",
                        "제3자에게 제공하지 않아요.", // 제3자 제공
                        "언제든 받으신 메일의 수신 거부 링크로 이메일 주소를 삭제할 수 있어요.", // 이용자 권리
                        "깃줍 개인정보 담당", // 개인정보 보호책임자
                        SubscribePageProbeController.CONTACT); // 개인정보 보호책임자 (site.contact)
        assertThat(text).doesNotContain("Resend, Inc.", "운영자 연락처는");
        assertThat(Jsoup.parse(main).select("#contact li").eachText())
                .containsExactly("깃줍 개인정보 담당", SubscribePageProbeController.CONTACT);
        assertThat(Jsoup.parse(main).select("a, table")).isEmpty();
        assertThat(text).doesNotContain("매일" + " 메일"); // 옛 용어가 없다 (BE-017, gitjoop-docs#78. 나눠 쓴 것은 git grep 0건 기준 때문)
    }

    @Test
    void 처리방침_문의처가_비어_있으면_안내_문구를_보여준다() throws Exception {
        String main = main(render("pages/privacy", "no-contact"));
        assertThat(main)
                .contains("운영자 연락처는 정식 발송을 시작하기 전에 이곳에 알려 드려요.")
                .doesNotContain(SubscribePageProbeController.CONTACT);
        assertThat(Jsoup.parse(main).select("#contact li").eachText())
                .containsExactly("깃줍 개인정보 담당", "운영자 연락처는 정식 발송을 시작하기 전에 이곳에 알려 드려요.");
    }

    @Test
    void 처리방침의_서비스_이름_위탁_업체_문의처는_설정값이다() {
        String src = ArchivePagesTest.read("privacy");
        assertThat(src).contains("${site.name}", "${site.mailProcessor}", "${site.contact}");
        // "Resend"는 th:text가 덮어쓰는 자리 표시값에만 있다
        assertThat(src.replaceAll(
                        "<span th:text=\"\\$\\{site\\.mailProcessor}\">Resend\\(Plus Five Five, Inc\\.\\)</span>", ""))
                .doesNotContain("Resend", "Plus Five Five");
    }

    // ── 공통 머리·꼬리, lang, meta ──────────────────────────────

    @ParameterizedTest(name = "{0}?scenario={1}")
    @MethodSource("모든_화면")
    void 공통_머리_꼬리가_있고_꼬리말에_개인정보_처리방침_링크가_있다(String template, String scenario) throws Exception {
        String html = render(template, scenario);
        assertThat(count(html, "<header class=\"site-header\">")).isEqualTo(1);
        assertThat(count(html, "<footer class=\"site-footer\">")).isEqualTo(1);
        String footer = html.substring(html.indexOf("<footer class=\"site-footer\">"), html.indexOf("</footer>"));
        assertThat(footer).contains("<a href=\"/privacy\">개인정보 처리방침</a>", "<a href=\"/subscribe\">구독하기</a>");
        assertThat(html).doesNotContain("th:fragment", "th:block", "<th:", "th:remove", "[#", "[(");
    }

    @ParameterizedTest(name = "{0}?scenario={1}")
    @MethodSource("모든_화면")
    void lang_ko이고_title과_description이_모델_meta_값이며_noindex는_W3부터_W7만(String template, String scenario)
            throws Exception {
        String html = render(template, scenario);
        PageMeta meta = SubscribePageProbeController.meta(template);
        assertThat(html).startsWith("<!DOCTYPE html>").contains("<html lang=\"ko\">");
        assertThat(count(html, "<title>")).isEqualTo(1);
        assertThat(html)
                .contains(
                        "<title>" + meta.title() + "</title>",
                        "<meta name=\"description\" content=\"" + meta.description() + "\">");
        if (meta.noindex()) {
            assertThat(count(html, "<meta name=\"robots\" content=\"noindex\">"))
                    .isEqualTo(1);
        } else {
            assertThat(html).doesNotContain("noindex", "name=\"robots\"");
        }
    }

    /** 실제 경로(BE-010·BE-011)가 넣은 meta로도 제목·noindex가 나온다. */
    @ParameterizedTest(name = "{0}")
    @MethodSource("실제_경로")
    void 실제_경로의_화면도_meta_제목과_noindex가_나온다(String path, int status, String title, boolean noindex) throws Exception {
        // 목 빈의 checkVerification은 null(= VALID 아님)을 돌려주므로 /subscribe/verify는 W5다.
        String html = mvc.perform(get(path))
                .andExpect(status().is(status))
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertThat(html)
                .contains(
                        "<html lang=\"ko\">",
                        "<title>" + title + "</title>",
                        "<h1>" + title.substring(0, title.indexOf(" · ")) + "</h1>",
                        "<a href=\"/privacy\">개인정보 처리방침</a>");
        assertThat(html.contains("<meta name=\"robots\" content=\"noindex\">")).isEqualTo(noindex);
    }

    static Stream<Arguments> 실제_경로() {
        return Stream.of(
                Arguments.of("/subscribe/sent", 200, "메일함을 확인해 주세요 · 깃줍", true),
                Arguments.of("/subscribe/verify?token=x", 200, "링크가 만료됐어요 · 깃줍", true),
                Arguments.of("/unsubscribe/done", 200, "수신 거부가 완료됐어요 · 깃줍", true),
                Arguments.of("/privacy", 200, "개인정보 처리방침 · 깃줍", false),
                Arguments.of("/archive/2026-1-5", 404, "주울 게 없는 곳이에요 · 깃줍", false));
    }

    @Test
    void 템플릿에_th_utext가_없다() {
        for (String t : List.of(
                "pages/subscribe",
                "pages/subscribe-sent",
                "pages/verify",
                "pages/verify-done",
                "pages/verify-expired",
                "pages/unsubscribe",
                "pages/unsubscribe-done",
                "pages/privacy",
                "error/404",
                "error/500")) {
            assertThat(source(t)).as(t).doesNotContain("th:utext", "<script");
        }
    }

    // ── 도우미 ────────────────────────────────────────────

    /** {@code <main>} 부분. */
    static String main(String html) {
        int start = html.indexOf("<main");
        int end = html.indexOf("</main>");
        assertThat(start).isNotNegative();
        return html.substring(start, end);
    }

    /** 태그를 빼고 공백을 하나로 줄인 글자. */
    static String text(String html) {
        return html.replaceAll("<[^>]+>", " ")
                .replaceAll("\\s+", " ")
                .replace(" .", ".")
                .trim();
    }

    static String source(String template) {
        try {
            return Files.readString(TEMPLATES.resolve(template + ".html")).replaceAll("(?s)<!--.*?-->", "");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
