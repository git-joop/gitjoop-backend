package com.gitjoop.acceptance.unsubscribe;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.gitjoop.acceptance.support.RecordingMailSender.SentMail;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

/**
 * F-009 메일 앱 구독 취소: 모든 메일이 메일 앱의 원클릭 구독 취소(RFC 8058)를 지원한다. 그 요청이 오면 확인 페이지 없이
 * F-008과 같이 이메일 주소를 삭제한다 (planning/02 §3, TE-003).
 *
 * <p>헤더 값은 01-backend-setup.md §5.2: {@code List-Unsubscribe: <{base}/unsubscribe/one-click?token=…>},
 * {@code List-Unsubscribe-Post: List-Unsubscribe=One-Click}. 경로는 02-architecture.md §6.2(항상 200, 확인 화면 없음).
 * 메일 앱은 RFC 8058대로 헤더의 주소에 {@code List-Unsubscribe=One-Click} 폼 본문으로 POST한다.
 */
@DisplayName("F-009 메일 앱 구독 취소")
class OneClickUnsubscribeAcceptanceTest extends UnsubscribeAcceptanceSupport {

    private static final LocalDate DAY1 = LocalDate.of(2026, 11, 25);
    private static final LocalDate DAY2 = LocalDate.of(2026, 11, 26);

    @Test
    @DisplayName("F-009: 구독자에게 보낸 모든 정기 메일에 원클릭 구독 취소 헤더가 있고, 주소의 토큰은 그 구독자의 것이다")
    void everyDailyMailHasOneClickHeaders() throws Exception {
        data.activeSubscriber("a@example.com");
        data.activeSubscriber("b@example.com");
        data.activeSubscriber("c@example.com");

        sendDailyMail(DAY1);

        List<SentMail> mails = mailSender.sent();
        assertThat(mails).as("구독자 3명에게 1통씩").hasSize(3);
        for (SentMail mail : mails) {
            assertThat(mail.mail().headers()).containsEntry("List-Unsubscribe-Post", "List-Unsubscribe=One-Click");
            String token = oneClickTokenOf(mail);
            assertThat(token).as("본문 수신 거부 링크와 같은 구독자 토큰").isEqualTo(unsubscribeTokenOf(mail));
            assertThat(subscriber(mail.mail().to()).get("unsubscribe_token")).isEqualTo(token);
        }
    }

    @Test
    @DisplayName("F-009: 헤더의 주소로 원클릭 POST가 오면 확인 화면 없이(200, 본문 없음) 주소가 삭제되고 다음 발송부터 메일이 가지 않는다")
    void oneClickPostDeletesWithoutConfirmation() throws Exception {
        data.activeSubscriber("reader@example.com");
        data.activeSubscriber("other@example.com");
        sendDailyMail(DAY1);
        String token = oneClickTokenOf(onlyDailyMail("reader@example.com"));

        MvcResult result = mvc.perform(post("/unsubscribe/one-click?token={token}", token)
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .content("List-Unsubscribe=One-Click"))
                .andReturn();

        assertThat(result.getResponse().getStatus()).isEqualTo(200);
        assertThat(result.getResponse().getContentAsString()).as("확인 화면 없음").isEmpty();
        assertThat(result.getResponse().getHeader("Location"))
                .as("다른 화면으로 보내지 않음")
                .isNull();
        assertThat(exists("reader@example.com")).isFalse();
        assertThat(exists("other@example.com")).isTrue();

        sendDailyMail(DAY2);
        assertThat(dailyMails("reader@example.com")).hasSize(1);
        assertThat(dailyMails("other@example.com")).hasSize(2);
    }

    @Test
    @DisplayName("F-009: 원클릭 주소를 GET으로 열기만 해서는 해지되지 않는다 (01-backend-setup §5.2)")
    void oneClickGetDoesNotDelete() throws Exception {
        data.activeSubscriber("reader@example.com");
        sendDailyMail(DAY1);
        String token = oneClickTokenOf(onlyDailyMail("reader@example.com"));

        MvcResult result =
                mvc.perform(get("/unsubscribe/one-click?token={token}", token)).andReturn();

        assertThat(result.getResponse().getStatus()).as("POST만 처리").isNotEqualTo(200);
        assertThat(exists("reader@example.com")).isTrue();
    }

    @Test
    @DisplayName("F-009: 모르는 토큰의 원클릭 POST도 200이고 아무도 삭제되지 않는다")
    void unknownTokenIsStillOk() throws Exception {
        data.activeSubscriber("reader@example.com");

        MvcResult result = mvc.perform(post("/unsubscribe/one-click?token={token}", "unknown-token")
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .content("List-Unsubscribe=One-Click"))
                .andReturn();

        assertThat(result.getResponse().getStatus()).isEqualTo(200);
        assertThat(exists("reader@example.com")).isTrue();
    }
}
