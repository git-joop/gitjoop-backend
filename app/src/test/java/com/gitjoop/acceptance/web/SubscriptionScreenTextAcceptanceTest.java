package com.gitjoop.acceptance.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import java.time.Duration;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/**
 * 구독·인증 화면의 실제 문구 (TE-007, gitjoop-docs#69): F-001 폼 오류, F-003·F-004 W4a·W4·W5.
 * 흐름(저장·활성화·메일)은 TE-002가 확인하므로 여기서는 렌더링된 HTML의 문구만 본다.
 * 인증 메일은 동기 실행기({@code FakeExternalConfiguration})로 보내져 신청 응답 뒤 바로 읽힌다.
 */
class SubscriptionScreenTextAcceptanceTest extends WebAcceptanceSupport {

    private static final String EMAIL = "reader@example.test";

    private static final String INVALID_EMAIL_TEXT = "이메일 주소 형식을 확인해 주세요.";
    private static final String CONSENT_TEXT = "동의가 필요해요.";
    private static final String RETRY_TEXT = "다시 신청해 주세요";

    // ── F-001 폼 오류 (04-ui-design.md §8.3) ──────────────────────────

    @Test
    void F001_형식이_틀린_이메일은_형식_오류_문구와_입력한_이메일을_보여준다() throws Exception {
        Page page = postSubscribe("not-an-email", true);

        assertThat(page.status()).isEqualTo(400);
        assertThat(page.view()).isEqualTo("pages/subscribe");
        assertThat(page.main()).contains(INVALID_EMAIL_TEXT).doesNotContain(CONSENT_TEXT);
        assertThat(emailInput(page)).contains("value=\"not-an-email\"");
    }

    @Test
    void F001_동의_없이_보내면_동의_오류_문구와_입력한_이메일을_보여준다() throws Exception {
        Page page = postSubscribe(EMAIL, false);

        assertThat(page.status()).isEqualTo(400);
        assertThat(page.view()).isEqualTo("pages/subscribe");
        assertThat(page.main()).contains(CONSENT_TEXT).doesNotContain(INVALID_EMAIL_TEXT);
        assertThat(emailInput(page)).contains("value=\"" + EMAIL + "\"");
    }

    @Test
    void F001_형식도_틀리고_동의도_없으면_두_문구가_모두_나오고_이메일이_남아_있다() throws Exception {
        Page page = postSubscribe("reader@@example", false);

        assertThat(page.status()).isEqualTo(400);
        assertThat(page.main()).contains(INVALID_EMAIL_TEXT, CONSENT_TEXT);
        assertThat(emailInput(page)).contains("value=\"reader@@example\"");
    }

    @Test
    void F001_오류가_없는_구독_페이지에는_오류_문구가_없다() throws Exception {
        Page page = open("/subscribe");

        assertThat(page.status()).isEqualTo(200);
        assertThat(page.main()).doesNotContain(INVALID_EMAIL_TEXT, CONSENT_TEXT);
        assertThat(emailInput(page)).contains("value=\"\"");
    }

    // ── F-003·F-004 W5 (04-ui-design.md §7.4) ────────────────────────

    @Test
    void F003_만료된_인증_링크는_W5_다시_신청_안내를_보여준다() throws Exception {
        String token = subscribeAndGetToken(EMAIL);
        clock.advance(Duration.ofHours(24).plusSeconds(1));

        Page opened = perform(get("/subscribe/verify").param("token", token));
        Page confirmed = perform(post("/subscribe/verify").param("token", token));

        assertW5(opened);
        assertW5(confirmed);
    }

    @Test
    void F004_새_링크를_받아_쓸_수_없게_된_이전_링크는_W5를_보여준다() throws Exception {
        String oldToken = subscribeAndGetToken(EMAIL);
        clock.advance(Duration.ofMinutes(10));
        String newToken = subscribeAndGetToken(EMAIL);
        assertThat(newToken).isNotEqualTo(oldToken);

        assertW5(perform(get("/subscribe/verify").param("token", oldToken)));
        assertW5(perform(post("/subscribe/verify").param("token", oldToken)));
    }

    @Test
    void F003_모르는_토큰은_W5를_보여준다() throws Exception {
        assertW5(perform(get("/subscribe/verify").param("token", "unknown-token-0000")));
        assertW5(perform(get("/subscribe/verify")));
        assertW5(perform(post("/subscribe/verify").param("token", "unknown-token-0000")));
    }

    // ── F-003 W4a → W4 ─────────────────────────────────────────────

    @Test
    void F003_유효한_링크를_열면_구독_확인_POST_버튼이_있고_누르면_구독이_완료된다() throws Exception {
        String token = subscribeAndGetToken(EMAIL);

        Page w4a = perform(get("/subscribe/verify").param("token", token));

        assertThat(w4a.status()).isEqualTo(200);
        assertThat(w4a.view()).isEqualTo("pages/verify");
        String main = w4a.main();
        assertThat(main).contains("구독을 확인해 주세요", "아래 버튼을 누르면 구독이 완료돼요.");
        int form = main.indexOf("<form");
        assertThat(form).as("확인 폼").isGreaterThanOrEqualTo(0);
        String formHtml = main.substring(form, main.indexOf("</form>", form));
        assertThat(formHtml)
                .contains(
                        "method=\"post\"",
                        "action=\"/subscribe/verify\"",
                        "type=\"hidden\"",
                        "name=\"token\"",
                        "value=\"" + token + "\"",
                        "type=\"submit\"",
                        "구독 확인");
        assertThat(main).doesNotContain("구독이 완료됐어요");

        Page w4 = perform(post("/subscribe/verify").param("token", token));

        assertThat(w4.status()).isEqualTo(200);
        assertThat(w4.view()).isEqualTo("pages/verify-done");
        assertThat(w4.main()).contains("<h1>구독이 완료됐어요</h1>", "지난 메일 먼저 보기");
        assertThat(w4.main()).doesNotContain("내일");
    }

    // ── 도우미 ──────────────────────────────────────────────────────

    private static void assertW5(Page page) {
        assertThat(page.status()).isEqualTo(200);
        assertThat(page.view()).isEqualTo("pages/verify-expired");
        assertThat(page.main()).contains("링크가 만료됐어요", RETRY_TEXT, "href=\"/subscribe\"", "다시 신청하기");
        assertThat(page.main()).doesNotContain("구독 확인</button>", "구독이 완료됐어요");
    }

    /** 이메일 입력칸 태그. */
    private static String emailInput(Page page) {
        Matcher m = Pattern.compile("<input[^>]*name=\"email\"[^>]*>").matcher(page.html());
        assertThat(m.find()).as("이메일 입력칸").isTrue();
        return m.group();
    }
}
