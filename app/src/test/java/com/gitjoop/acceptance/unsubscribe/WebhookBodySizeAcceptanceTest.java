package com.gitjoop.acceptance.unsubscribe;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.acceptance.support.RealServerClient;
import com.gitjoop.acceptance.support.RealServerTest;
import com.gitjoop.acceptance.support.RecordingMailSender.SentMail;
import java.io.ByteArrayInputStream;
import java.net.http.HttpRequest.BodyPublisher;
import java.net.http.HttpRequest.BodyPublishers;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.web.server.LocalServerPort;

/**
 * TE-034: 웹훅 본문 크기 (F-028, 01-backend-setup.md §5.2 "본문 크기", BE-115). 서명이 맞는 이벤트를 실제 서버 포트로 보낸다.
 *
 * <p>64KB를 넘는 본문은 영구 반송 이벤트에 쓰지 않는 칸을 덧붙여 만들고 서명도 맞춘다. 크기 제한이 없으면 구독자가 지워지는
 * 요청이므로, 같은 이벤트를 정확히 64KB로 보냈을 때 지워지는 것도 함께 본다.
 */
@RealServerTest
@DisplayName("F-028 웹훅 본문 크기")
class WebhookBodySizeAcceptanceTest extends UnsubscribeAcceptanceSupport {

    private static final int LIMIT = 65_536;
    private static final String READER = "reader@example.com";
    private static final String OTHER = "other@example.com";
    private static final LocalDate D1 = LocalDate.of(2026, 11, 25);

    @LocalServerPort
    private int port;

    private RealServerClient server;

    @BeforeEach
    void connect() {
        server = new RealServerClient(port);
    }

    @Test
    @DisplayName("F-028: 서명이 맞는 email.delivered·email.bounced는 실제 서버에서도 200이고 지금처럼 처리된다")
    void signedEventsAreHandled() throws Exception {
        data.activeSubscriber(READER);
        data.activeSubscriber(OTHER);

        sendDailyMail(D1);
        assertThat(sendKnownLength(bounced(dailyMails(READER).getLast(), "Transient")))
                .isEqualTo(200);
        assertThat(softBounceStreak(READER)).as("일시 반송 1일").isEqualTo(1);

        sendDailyMail(D1.plusDays(1));
        assertThat(sendKnownLength(delivered(dailyMails(READER).getLast()))).isEqualTo(200);
        assertThat(softBounceStreak(READER)).as("전달됨으로 초기화").isZero();

        sendDailyMail(D1.plusDays(2));
        assertThat(sendChunked(bounced(dailyMails(READER).getLast(), "Permanent")))
                .as("길이를 알리지 않아도 64KB 이하면 처리")
                .isEqualTo(200);
        assertThat(exists(READER)).as("영구 반송으로 삭제").isFalse();
        assertThat(exists(OTHER)).isTrue();
        assertThat(processedEvents())
                .extracting(row -> row.get("event_type"))
                .containsExactlyInAnyOrder("email.bounced", "email.delivered", "email.bounced");
    }

    @Test
    @DisplayName("F-028: 64KB를 넘는 웹훅은 길이를 알리든 알리지 않든(chunked) 413이고 아무것도 바뀌지 않으며, 그 뒤 64KB 이벤트는 200으로 처리된다")
    void tooLargeBodyChangesNothing() throws Exception {
        data.activeSubscriber(READER);
        data.activeSubscriber(OTHER);
        sendDailyMail(D1);
        SentMail mail = onlyDailyMail(READER);
        assertThat(sendKnownLength(bounced(mail, "Transient"))).isEqualTo(200);
        List<Map<String, Object>> subscribers = subscribers();
        List<Map<String, Object>> events = processedEvents();
        assertThat(subscribers).hasSize(2);
        assertThat(events).hasSize(1);

        String tooLarge = padded(bounced(mail, "Permanent"), LIMIT + 1);
        assertThat(sendKnownLength(tooLarge)).as("길이를 알린 요청").isEqualTo(413);
        assertThat(subscribers()).isEqualTo(subscribers);
        assertThat(processedEvents()).isEqualTo(events);

        assertThat(sendChunked(tooLarge)).as("길이를 알리지 않은 요청").isEqualTo(413);
        assertThat(subscribers()).isEqualTo(subscribers);
        assertThat(processedEvents()).isEqualTo(events);

        assertThat(sendKnownLength(padded(bounced(mail, "Permanent"), LIMIT)))
                .as("같은 이벤트가 정확히 64KB")
                .isEqualTo(200);
        assertThat(exists(READER)).as("크기만 맞으면 지워지는 이벤트다").isFalse();
        assertThat(exists(OTHER)).isTrue();
        assertThat(processedEvents()).hasSize(2);
    }

    private int sendKnownLength(String body) throws Exception {
        BodyPublisher publisher = BodyPublishers.ofString(body, StandardCharsets.UTF_8);
        assertThat(publisher.contentLength()).isEqualTo(body.getBytes(StandardCharsets.UTF_8).length);
        return send(body, publisher);
    }

    private int sendChunked(String body) throws Exception {
        BodyPublisher publisher =
                BodyPublishers.ofInputStream(() -> new ByteArrayInputStream(body.getBytes(StandardCharsets.UTF_8)));
        assertThat(publisher.contentLength()).as("길이를 모르는 본문").isNegative();
        return send(body, publisher);
    }

    /** 새 이벤트 ID로 {@code body}에 맞게 서명해 보내고 상태 코드를 돌려준다. */
    private int send(String body, BodyPublisher publisher) throws Exception {
        String eventId = "msg_" + UUID.randomUUID();
        String timestamp = Long.toString(clock.instant().getEpochSecond());
        Map<String, String> headers = Map.of(
                "Content-Type",
                "application/json",
                "svix-id",
                eventId,
                "svix-timestamp",
                timestamp,
                "svix-signature",
                sign(eventId, timestamp, body));
        return server.post("/webhooks/resend", headers, publisher).statusCode();
    }

    /** 쓰지 않는 칸을 덧붙여 정확히 {@code bytes}바이트로 만든 이벤트. */
    private static String padded(String event, int bytes) {
        String head = event.substring(0, event.lastIndexOf('}')) + ",\"padding\":\"";
        String tail = "\"}";
        int used = (head + tail).getBytes(StandardCharsets.UTF_8).length;
        return head + "a".repeat(bytes - used) + tail;
    }

    private List<Map<String, Object>> subscribers() {
        return jdbc.queryForList("select * from subscriber order by id");
    }

    private List<Map<String, Object>> processedEvents() {
        return jdbc.queryForList("select * from processed_webhook_event order by event_id");
    }
}
