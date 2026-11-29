package com.gitjoop.acceptance.unsubscribe;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.gitjoop.acceptance.support.AcceptanceTest;
import com.gitjoop.acceptance.support.RecordingMailSender.SentMail;
import com.gitjoop.acceptance.support.TestData.SnapshotRef;
import com.gitjoop.acceptance.support.TrendingFixtures;
import com.gitjoop.batch.collect.TrendingItem;
import com.gitjoop.batch.send.PrepareStep;
import com.gitjoop.batch.send.SendStep;
import com.gitjoop.core.testsupport.TestGitjoopProperties;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * 수신 거부·반송 인수 테스트(TE-003) 공용 도우미.
 *
 * <ul>
 *   <li><b>매일 메일 발송</b>: 그날 성공 스냅샷과 탑10 전체 소개를 {@code TestData}로 만들고, 앱의 메일 준비
 *       ({@link PrepareStep})·발송({@link SendStep}) 단계를 그대로 돌린다. 미리보기 모드는 설정 기본값이 켜짐이라
 *       준비 단계 전에 그 실행의 {@code daily_run.preview}를 {@code false}로 고정한다(준비 단계는 이미 정해진 값을
 *       바꾸지 않음). 보낸 메일과 메시지 ID는 {@code RecordingMailSender}에서 읽는다.</li>
 *   <li><b>서명한 가짜 Resend 웹훅</b>: Svix 방식(01-backend-setup.md §5.2). {@code svix-id.svix-timestamp.본문}을
 *       테스트용 비밀값({@link TestGitjoopProperties#RESEND_WEBHOOK_SECRET_VALUE})의 {@code whsec_} 뒤 base64 키로
 *       HMAC-SHA256 해 {@code v1,<base64>}로 보낸다. 앱의 서명 코드는 쓰지 않고 테스트가 직접 서명한다.
 *       시각은 테스트 시계의 지금이다.</li>
 * </ul>
 */
abstract class UnsubscribeAcceptanceSupport extends AcceptanceTest {

    static final String BASE_URL = "https://gitjoop.test";
    static final String UNSUBSCRIBE_URL_PREFIX = BASE_URL + "/unsubscribe?token=";
    static final String ONE_CLICK_URL_PREFIX = BASE_URL + "/unsubscribe/one-click?token=";
    private static final Pattern UNSUBSCRIBE_URL =
            Pattern.compile(Pattern.quote(UNSUBSCRIBE_URL_PREFIX) + "([A-Za-z0-9_-]+)");
    private static final Pattern ONE_CLICK_HEADER =
            Pattern.compile("^<" + Pattern.quote(ONE_CLICK_URL_PREFIX) + "([A-Za-z0-9_-]+)>$");

    /** 발송 시각: 그날 08:00 KST (DEC-11). */
    static final LocalTime SEND_TIME = LocalTime.of(8, 0);

    @Autowired private PrepareStep prepareStep;
    @Autowired private SendStep sendStep;

    // ── 매일 메일 ─────────────────────────────────────────────────

    /** 그날 매일 메일을 실제 발송(미리보기 아님)하고, 그날 실행 ID를 돌려준다. 시계는 그날 08:00으로 옮긴다. */
    long sendDailyMail(LocalDate date) {
        clock.set(date, SEND_TIME);
        List<TrendingItem> items = TrendingFixtures.items(10);
        SnapshotRef ref = data.successfulSnapshot(date, items);
        for (TrendingItem item : items) {
            data.fullIntroduction(ref.runId(), item.fullName(), item.rank());
        }
        jdbc.update("update daily_run set preview = false where id = ?", ref.runId());
        prepareStep.run(ref.runId());
        sendStep.run(ref.runId());
        return ref.runId();
    }

    /** 같은 실행의 발송 단계를 한 번 더 돌린다(같은 날 재실행). */
    SendStep.Result sendAgain(long runId) {
        return sendStep.run(runId);
    }

    /** 이 주소로 보낸 매일 메일 (보낸 순서). 인증 메일은 빼고, 수신 거부 링크가 있는 메일만. */
    List<SentMail> dailyMails(String email) {
        return mailSender.sentTo(email).stream()
                .filter(m -> m.mail().text().contains(UNSUBSCRIBE_URL_PREFIX))
                .toList();
    }

    /** 이 주소가 그날 받은 매일 메일 1통. */
    SentMail onlyDailyMail(String email) {
        List<SentMail> mails = dailyMails(email);
        assertThat(mails).as("%s가 받은 매일 메일", email).hasSize(1);
        return mails.getFirst();
    }

    /** 매일 메일 텍스트 본문의 수신 거부 링크 토큰. HTML 본문에도 같은 링크가 있어야 한다. */
    static String unsubscribeTokenOf(SentMail sent) {
        Matcher m = UNSUBSCRIBE_URL.matcher(sent.mail().text());
        assertThat(m.find()).as("매일 메일 텍스트 본문에 수신 거부 링크가 있다").isTrue();
        String token = m.group(1);
        assertThat(sent.mail().html()).as("매일 메일 HTML 본문에도 같은 수신 거부 링크가 있다")
                .contains(UNSUBSCRIBE_URL_PREFIX + token);
        return token;
    }

    /** {@code List-Unsubscribe} 헤더의 원클릭 주소 토큰. */
    static String oneClickTokenOf(SentMail sent) {
        String header = sent.mail().headers().get("List-Unsubscribe");
        assertThat(header).as("List-Unsubscribe 헤더").isNotNull();
        Matcher m = ONE_CLICK_HEADER.matcher(header);
        assertThat(m.matches()).as("List-Unsubscribe 헤더가 <%s…> 형식이다: %s", ONE_CLICK_URL_PREFIX, header).isTrue();
        return m.group(1);
    }

    // ── 웹훅 ──────────────────────────────────────────────────────

    /** {@code email.bounced} 본문. {@code bounceType}은 {@code Permanent}·{@code Transient}·{@code Undetermined}. */
    static String bounced(SentMail sent, String bounceType) {
        return """
                {"type":"email.bounced","created_at":"2026-11-25T23:00:00.000Z","data":{"email_id":"%s",\
                "from":"hello@gitjoop.test","to":["%s"],"subject":"%s",\
                "bounce":{"message":"bounce","subType":"General","type":"%s"}}}"""
                .formatted(sent.messageId(), sent.mail().to(), "subject", bounceType);
    }

    /** {@code email.complained}(스팸 신고) 본문. */
    static String complained(SentMail sent) {
        return event("email.complained", sent);
    }

    /** {@code email.delivered}(전달됨) 본문. */
    static String delivered(SentMail sent) {
        return event("email.delivered", sent);
    }

    private static String event(String type, SentMail sent) {
        return """
                {"type":"%s","created_at":"2026-11-25T23:00:00.000Z","data":{"email_id":"%s",\
                "from":"hello@gitjoop.test","to":["%s"],"subject":"subject"}}"""
                .formatted(type, sent.messageId(), sent.mail().to());
    }

    /** 새 이벤트 ID로 서명한 웹훅을 보낸다. */
    MvcResult webhook(String body) throws Exception {
        return webhook("msg_" + UUID.randomUUID(), body);
    }

    /** 이 이벤트 ID로 서명한 웹훅을 보낸다. */
    MvcResult webhook(String eventId, String body) throws Exception {
        String timestamp = Long.toString(clock.instant().getEpochSecond());
        return webhookWithHeaders(eventId, timestamp, sign(eventId, timestamp, body), body);
    }

    MvcResult webhookWithHeaders(String eventId, String timestamp, String signature, String body) throws Exception {
        MockHttpServletRequestBuilder request = post("/webhooks/resend")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body)
                .header("svix-id", eventId)
                .header("svix-timestamp", timestamp)
                .header("svix-signature", signature);
        return mvc.perform(request).andReturn();
    }

    /** 서명이 맞는 웹훅을 보내고 200인지 확인한다. */
    void acceptedWebhook(String body) throws Exception {
        assertThat(webhook(body).getResponse().getStatus()).as("서명한 웹훅 응답").isEqualTo(200);
    }

    /** Svix 방식 서명 {@code v1,<base64>}. */
    static String sign(String eventId, String timestamp, String body) {
        String secret = TestGitjoopProperties.RESEND_WEBHOOK_SECRET_VALUE;
        byte[] key = Base64.getDecoder().decode(secret.substring("whsec_".length()));
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key, "HmacSHA256"));
            byte[] signature = mac.doFinal((eventId + "." + timestamp + "." + body).getBytes(StandardCharsets.UTF_8));
            return "v1," + Base64.getEncoder().encodeToString(signature);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    // ── DB ────────────────────────────────────────────────────────

    /** 구독자 행. 없으면 {@code null}. */
    Map<String, Object> subscriber(String email) {
        List<Map<String, Object>> rows = jdbc.queryForList("select * from subscriber where email = ?", email);
        return rows.isEmpty() ? null : rows.getFirst();
    }

    boolean exists(String email) {
        return subscriber(email) != null;
    }

    int softBounceStreak(String email) {
        Map<String, Object> row = subscriber(email);
        assertThat(row).as("구독자 %s", email).isNotNull();
        return ((Number) row.get("soft_bounce_streak")).intValue();
    }

    int subscriberCount() {
        return jdbc.queryForObject("select count(*) from subscriber", Integer.class);
    }

    static String viewName(MvcResult result) {
        return result.getModelAndView() == null ? null : result.getModelAndView().getViewName();
    }
}
