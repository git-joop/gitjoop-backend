package com.gitjoop.acceptance.subscription;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.gitjoop.acceptance.support.AcceptanceTest;
import com.gitjoop.acceptance.support.RecordingMailSender.SentMail;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * 구독 흐름 인수 테스트(TE-002) 공용 도우미. HTTP 요청은 {@code MockMvc}로 앱 전체에 보내고,
 * 인증 메일은 {@link com.gitjoop.acceptance.support.RecordingMailSender}에서 읽는다.
 * 인증 메일 실행기는 동기라서({@code FakeExternalConfiguration}) 신청 응답 뒤 메일이 이미 기록되어 있다.
 */
abstract class SubscriptionAcceptanceSupport extends AcceptanceTest {

    /** 테스트 설정의 공개 주소({@code TestGitjoopProperties.PUBLIC_BASE_URL})로 만든 인증 주소. */
    static final String VERIFY_URL_PREFIX = "https://gitjoop.test/subscribe/verify?token=";
    private static final Pattern VERIFY_URL =
            Pattern.compile(Pattern.quote(VERIFY_URL_PREFIX) + "([A-Za-z0-9_-]+)");

    /** 받은 응답 중 비교할 부분: 상태 코드, 이동 주소, 본문 (F-002). */
    record Response(int status, String location, String body) {
        static Response of(MvcResult result) throws Exception {
            return new Response(result.getResponse().getStatus(),
                    result.getResponse().getHeader("Location"),
                    result.getResponse().getContentAsString());
        }
    }

    // ── 요청 ───────────────────────────────────────────────────────

    /** 동의에 체크하고 신청한다. 폼은 {@code consent=true}를 보낸다. */
    MvcResult subscribe(String email) throws Exception {
        return perform(post("/subscribe").param("email", email).param("consent", "true"));
    }

    MvcResult subscribeWithoutConsent(String email) throws Exception {
        return perform(post("/subscribe").param("email", email));
    }

    /** 메일의 링크를 연다 (GET). */
    MvcResult openLink(String token) throws Exception {
        return perform(get("/subscribe/verify").param("token", token));
    }

    /** 구독 확인 화면의 버튼을 누른다 (POST). */
    MvcResult confirm(String token) throws Exception {
        return perform(post("/subscribe/verify").param("token", token));
    }

    MvcResult perform(MockHttpServletRequestBuilder request) throws Exception {
        return mvc.perform(request).andReturn();
    }

    // ── 메일 ───────────────────────────────────────────────────────

    /** 이 주소로 보낸 인증 메일 (보낸 순서). */
    List<SentMail> verificationMails(String email) {
        return mailSender.sentTo(email).stream()
                .filter(m -> m.mail().text().contains(VERIFY_URL_PREFIX))
                .toList();
    }

    /** 인증 메일의 텍스트 본문에서 토큰을 꺼낸다. HTML 본문에도 같은 인증 주소가 있어야 한다. */
    static String tokenOf(SentMail sent) {
        Matcher m = VERIFY_URL.matcher(sent.mail().text());
        assertThat(m.find()).as("인증 메일 텍스트 본문에 인증 주소가 있다").isTrue();
        String token = m.group(1);
        assertThat(sent.mail().html()).as("인증 메일 HTML 본문에도 같은 인증 주소가 있다")
                .contains(VERIFY_URL_PREFIX + token);
        return token;
    }

    /** 신청해서 받은 마지막 인증 메일의 토큰. */
    String subscribeAndGetToken(String email) throws Exception {
        assertThat(subscribe(email).getResponse().getStatus()).isEqualTo(303);
        List<SentMail> mails = verificationMails(email);
        assertThat(mails).as("인증 메일").isNotEmpty();
        return tokenOf(mails.getLast());
    }

    /** 신청 → 링크 열기 → 확인 버튼까지 마쳐 활성 구독자로 만든다. */
    void subscribeAndActivate(String email) throws Exception {
        String token = subscribeAndGetToken(email);
        assertThat(viewName(confirm(token))).isEqualTo("pages/verify-done");
        assertThat(status(email)).isEqualTo("ACTIVE");
    }

    // ── DB ────────────────────────────────────────────────────────

    /** 구독자 행. 없으면 {@code null}. */
    Map<String, Object> subscriber(String email) {
        List<Map<String, Object>> rows = jdbc.queryForList("select * from subscriber where email = ?", email);
        return rows.isEmpty() ? null : rows.getFirst();
    }

    String status(String email) {
        Map<String, Object> row = subscriber(email);
        return row == null ? null : (String) row.get("status");
    }

    int subscriberCount() {
        return jdbc.queryForObject("select count(*) from subscriber", Integer.class);
    }

    static String viewName(MvcResult result) {
        return result.getModelAndView() == null ? null : result.getModelAndView().getViewName();
    }
}
