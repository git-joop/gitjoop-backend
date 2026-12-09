package com.gitjoop.acceptance.unsubscribe;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.acceptance.support.RecordingMailSender.SentMail;
import java.time.LocalDate;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;

/**
 * F-028 발송 실패 처리: 영구 반송(없는 주소·도메인)이나 스팸 신고가 오면 그 구독자의 이메일 주소를 바로 삭제한다.
 * 일시 반송은 같은 날 다시 보내지 않고, 3일 연속 일시 반송이면 삭제한다. 그 사이에 한 번이라도 발송에 성공하면 연속 횟수를
 * 0으로 되돌린다 (planning/02 §3, TE-003).
 *
 * <p>정기 메일을 실제로 발송한 뒤, 그 메시지 ID로 서명한 가짜 Resend 웹훅(Svix 방식)을 {@code POST /webhooks/resend}에
 * 보낸다. 분류·"날"(발송 행의 {@code run_date})·응답 코드는 01-backend-setup.md §5.2 "반송 처리 구현 세부".
 * "발송에 성공"은 {@code email.delivered}(전달됨) 이벤트로 본다(01-backend-setup.md §5.2 표).
 */
@DisplayName("F-028 발송 실패 처리")
class BounceWebhookAcceptanceTest extends UnsubscribeAcceptanceSupport {

    private static final String READER = "reader@example.com";
    private static final String OTHER = "other@example.com";
    private static final LocalDate D1 = LocalDate.of(2026, 11, 25);
    private static final LocalDate D2 = LocalDate.of(2026, 11, 26);
    private static final LocalDate D3 = LocalDate.of(2026, 11, 27);
    private static final LocalDate D4 = LocalDate.of(2026, 11, 28);
    private static final LocalDate D5 = LocalDate.of(2026, 11, 29);

    /** 그날 정기 메일을 보내고 READER가 받은 메일을 돌려준다. */
    private SentMail sendAndGetReaderMail(LocalDate date) {
        sendDailyMail(date);
        return dailyMails(READER).getLast();
    }

    // ── 영구 반송·스팸 신고 ─────────────────────────────────────────

    @Test
    @DisplayName("F-028: 영구 반송(Permanent)이 오면 그 구독자가 바로 삭제된다")
    void permanentBounceDeletesImmediately() throws Exception {
        data.activeSubscriber(READER);
        data.activeSubscriber(OTHER);
        SentMail mail = sendAndGetReaderMail(D1);

        acceptedWebhook(bounced(mail, "Permanent"));

        assertThat(exists(READER)).isFalse();
        assertThat(exists(OTHER)).isTrue();
        assertThat(jdbc.queryForObject(
                        "select count(*) from delivery where message_id = ?", Integer.class, mail.messageId()))
                .as("발송 행도 함께 삭제")
                .isZero();
    }

    @Test
    @DisplayName("F-028: 스팸 신고(email.complained)가 오면 그 구독자가 바로 삭제된다")
    void complaintDeletesImmediately() throws Exception {
        data.activeSubscriber(READER);
        data.activeSubscriber(OTHER);
        SentMail mail = sendAndGetReaderMail(D1);

        acceptedWebhook(complained(mail));

        assertThat(exists(READER)).isFalse();
        assertThat(exists(OTHER)).isTrue();
    }

    @Test
    @DisplayName("F-028: 영구 반송·스팸 신고로 삭제된 주소에는 다음 발송부터 메일이 가지 않는다")
    void deletedByBounceGetsNoMoreMail() throws Exception {
        data.activeSubscriber(READER);
        data.activeSubscriber(OTHER);
        acceptedWebhook(bounced(sendAndGetReaderMail(D1), "Permanent"));

        sendDailyMail(D2);

        assertThat(dailyMails(READER)).hasSize(1);
        assertThat(dailyMails(OTHER)).hasSize(2);
    }

    // ── 일시 반송 ─────────────────────────────────────────────────

    @Test
    @DisplayName("F-028: 일시 반송된 메일은 같은 날 다시 보내지 않는다(같은 날 발송을 다시 돌려도)")
    void softBounceIsNotResentSameDay() throws Exception {
        data.activeSubscriber(READER);
        long runId = sendDailyMail(D1);
        SentMail mail = dailyMails(READER).getLast();

        acceptedWebhook(bounced(mail, "Transient"));
        sendAgain(runId);

        assertThat(dailyMails(READER)).as("같은 날 1통뿐").hasSize(1);
        assertThat(softBounceStreak(READER)).isEqualTo(1);
    }

    @Test
    @DisplayName("F-028: 서로 다른 3일 연속 일시 반송이면 삭제된다(2일째까지는 남아 있다)")
    void threeConsecutiveSoftBouncesDelete() throws Exception {
        data.activeSubscriber(READER);
        data.activeSubscriber(OTHER);

        acceptedWebhook(bounced(sendAndGetReaderMail(D1), "Transient"));
        assertThat(softBounceStreak(READER)).isEqualTo(1);

        acceptedWebhook(bounced(sendAndGetReaderMail(D2), "Transient"));
        assertThat(softBounceStreak(READER)).isEqualTo(2);
        assertThat(exists(READER)).as("2일 연속은 아직 삭제하지 않음").isTrue();

        acceptedWebhook(bounced(sendAndGetReaderMail(D3), "Transient"));
        assertThat(exists(READER)).as("3일 연속 일시 반송이면 삭제").isFalse();
        assertThat(exists(OTHER)).isTrue();

        sendDailyMail(D4);
        assertThat(dailyMails(READER)).as("삭제된 뒤로는 메일이 가지 않음").hasSize(3);
    }

    @Test
    @DisplayName("F-028: 일시 반송 사이에 한 번이라도 발송에 성공(전달됨)하면 연속 횟수가 0으로 돌아간다")
    void deliveredInBetweenResetsStreak() throws Exception {
        data.activeSubscriber(READER);

        acceptedWebhook(bounced(sendAndGetReaderMail(D1), "Transient"));
        acceptedWebhook(bounced(sendAndGetReaderMail(D2), "Transient"));
        assertThat(softBounceStreak(READER)).isEqualTo(2);

        acceptedWebhook(delivered(sendAndGetReaderMail(D3)));
        assertThat(softBounceStreak(READER)).as("전달 성공으로 연속 횟수 초기화").isZero();

        acceptedWebhook(bounced(sendAndGetReaderMail(D4), "Transient"));
        assertThat(softBounceStreak(READER)).as("다시 1부터 센다").isEqualTo(1);
        assertThat(exists(READER)).as("일시 반송은 모두 3번이지만 연속은 아니므로 남아 있다").isTrue();

        acceptedWebhook(bounced(sendAndGetReaderMail(D5), "Transient"));
        assertThat(softBounceStreak(READER)).isEqualTo(2);
        assertThat(exists(READER)).isTrue();
    }

    @Test
    @DisplayName("F-028: 초기화 뒤 다시 3일 연속 일시 반송이면 삭제된다")
    void streakAfterResetDeletesOnThirdDay() throws Exception {
        data.activeSubscriber(READER);

        acceptedWebhook(bounced(sendAndGetReaderMail(D1), "Transient"));
        acceptedWebhook(delivered(sendAndGetReaderMail(D2)));
        acceptedWebhook(bounced(sendAndGetReaderMail(D3), "Transient"));
        acceptedWebhook(bounced(sendAndGetReaderMail(D4), "Transient"));
        assertThat(exists(READER)).isTrue();

        acceptedWebhook(bounced(sendAndGetReaderMail(D5), "Transient"));
        assertThat(exists(READER)).isFalse();
    }

    @Test
    @DisplayName("F-028: 3일 연속은 메일을 보낸 날 기준이라, 보내지 않은 날은 연속을 끊지 않는다 (01-backend-setup §5.2)")
    void dayWithoutSendDoesNotBreakStreak() throws Exception {
        data.activeSubscriber(READER);

        acceptedWebhook(bounced(sendAndGetReaderMail(D1), "Transient"));
        // D2는 발송하지 않은 날(수집 실패 등)
        acceptedWebhook(bounced(sendAndGetReaderMail(D3), "Transient"));
        assertThat(softBounceStreak(READER)).isEqualTo(2);

        acceptedWebhook(bounced(sendAndGetReaderMail(D4), "Transient"));
        assertThat(exists(READER)).isFalse();
    }

    @Test
    @DisplayName("F-028: 같은 날 메일의 일시 반송이 여러 번 와도 하루로 센다(같은 이벤트 ID 재전송 포함)")
    void sameDaySoftBouncesCountOnce() throws Exception {
        data.activeSubscriber(READER);
        SentMail d1 = sendAndGetReaderMail(D1);

        String body = bounced(d1, "Transient");
        assertThat(webhook("msg_same", body).getResponse().getStatus()).isEqualTo(200);
        assertThat(webhook("msg_same", body).getResponse().getStatus())
                .as("이미 처리한 이벤트도 200")
                .isEqualTo(200);
        acceptedWebhook(body); // 다른 이벤트 ID, 같은 날
        acceptedWebhook(body);

        assertThat(softBounceStreak(READER)).isEqualTo(1);

        acceptedWebhook(bounced(sendAndGetReaderMail(D2), "Transient"));
        assertThat(softBounceStreak(READER)).isEqualTo(2);
        assertThat(exists(READER)).isTrue();
    }

    // ── 서명·그 외 이벤트 ────────────────────────────────────────────

    @Test
    @DisplayName("F-028: 서명이 틀리거나 시각이 5분 넘게 벗어난 웹훅은 401이고 아무것도 바뀌지 않는다")
    void invalidSignatureChangesNothing() throws Exception {
        data.activeSubscriber(READER);
        SentMail mail = sendAndGetReaderMail(D1);
        String body = bounced(mail, "Permanent");
        String now = Long.toString(clock.instant().getEpochSecond());
        String old = Long.toString(clock.instant().getEpochSecond() - 301);

        MvcResult wrongSignature = webhookWithHeaders("msg_1", now, sign("msg_1", now, body + " "), body);
        MvcResult tooOld = webhookWithHeaders("msg_2", old, sign("msg_2", old, body), body);
        MvcResult noSignature = webhookWithHeaders("msg_3", now, "", body);

        assertThat(wrongSignature.getResponse().getStatus()).isEqualTo(401);
        assertThat(tooOld.getResponse().getStatus()).isEqualTo(401);
        assertThat(noSignature.getResponse().getStatus()).isEqualTo(401);
        assertThat(exists(READER)).isTrue();
        assertThat(jdbc.queryForObject("select count(*) from processed_webhook_event", Integer.class))
                .isZero();
    }

    @Test
    @DisplayName("F-028: 반송 종류를 알 수 없는(Undetermined) 이벤트는 기록만 하고 구독자를 지우거나 세지 않는다")
    void undeterminedBounceIsOnlyRecorded() throws Exception {
        data.activeSubscriber(READER);
        SentMail mail = sendAndGetReaderMail(D1);

        acceptedWebhook(bounced(mail, "Undetermined"));

        assertThat(exists(READER)).isTrue();
        assertThat(softBounceStreak(READER)).isZero();
        assertThat(jdbc.queryForObject("select count(*) from processed_webhook_event", Integer.class))
                .isEqualTo(1);
    }
}
