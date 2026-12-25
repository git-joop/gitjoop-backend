package com.gitjoop.acceptance.daily;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import com.gitjoop.acceptance.support.RecordingOperatorAlerts.Alert;
import com.gitjoop.batch.schedule.DailyBatchRunner;
import com.gitjoop.mail.send.OutgoingMail;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import org.jsoup.Jsoup;

/** TE-033 발송 결과 인수 테스트의 공용 도우미: 구독자 준비, 발송 행·아카이브·알림 확인. */
abstract class SendResultAcceptanceSupport extends DailyAcceptanceTest {

    static final LocalTime FIVE = LocalTime.of(5, 0);
    static final LocalTime EIGHT = LocalTime.of(8, 0);

    static final String DAILY_FAILURE = "정기 메일을 보내지 못했습니다. (MailSendException)";
    static final String PREVIEW_FAILURE = "미리보기 메일을 보내지 못했습니다. (MailSendException)";

    /** 발송 행 하나. 미리보기 행은 {@code email}이 null이다. */
    record DeliveryRow(String email, String status, String reason, String messageId) {}

    /** {@code reader01@example.com}부터 차례로 활성 구독자를 만든다. 발송 순서는 만든 순서다. */
    List<String> subscribers(int count) {
        List<String> emails = new ArrayList<>();
        for (int i = 1; i <= count; i++) {
            String email = "reader%02d@example.com".formatted(i);
            data.activeSubscriber(email);
            emails.add(email);
        }
        return List.copyOf(emails);
    }

    long idOf(String email) {
        Long id = jdbc.queryForObject("select id from subscriber where email = ?", Long.class, email);
        assertThat(id).isNotNull();
        return id;
    }

    /** 알림에 적히는 모양의 번호 목록: {@code 12, 15}. */
    String idsOf(List<String> emails) {
        return emails.stream().map(email -> String.valueOf(idOf(email))).collect(Collectors.joining(", "));
    }

    /** 그날 발송 행, 보내는 순서대로. */
    List<DeliveryRow> deliveries(LocalDate date) {
        return jdbc.query(
                """
                select s.email, d.status, d.failure_reason, d.message_id from delivery d
                join daily_run r on r.id = d.run_id left join subscriber s on s.id = d.subscriber_id
                where r.run_date = ? order by d.id""",
                (rs, n) -> new DeliveryRow(
                        rs.getString("email"),
                        rs.getString("status"),
                        rs.getString("failure_reason"),
                        rs.getString("message_id")),
                date);
    }

    List<String> attemptedRecipients() {
        return mailSender.attempts().stream().map(OutgoingMail::to).toList();
    }

    /** 발송이 처리돼 끝 상태가 됐고 중단이 아니다. "없다"를 보기 전에 부른다. */
    void assertFinishedNormally(LocalDate date) {
        assertThat(runRow(date)).containsEntry("status", "SENT").containsEntry("send_interrupted", false);
        assertThat(runRow(date).get("sent_at")).isNotNull();
    }

    /** 그날 알림이 이것 1통뿐인지 보고 돌려준다. */
    Alert onlyAlert() {
        List<Alert> alerts = sentAlerts();
        assertThat(alerts).hasSize(1);
        return alerts.getFirst();
    }

    static void assertNoAddress(Alert alert, List<String> emails) {
        assertThat(alert.content())
                .doesNotContain(emails)
                .doesNotContain(OPERATOR)
                .doesNotContain("@");
    }

    /** 날짜별 소개 목록에 그날 링크가 있고 그날 화면도 열린다. */
    void assertInArchive(LocalDate date) throws Exception {
        assertThat(archiveLinks()).contains("/archive/" + date);
        assertThat(statusOf("/archive/" + date)).isEqualTo(200);
    }

    void assertNotInArchive(LocalDate date) throws Exception {
        assertThat(archiveLinks()).doesNotContain("/archive/" + date);
        assertThat(statusOf("/archive/" + date)).isEqualTo(404);
    }

    private List<String> archiveLinks() throws Exception {
        String html =
                mvc.perform(get("/archive/dates")).andReturn().getResponse().getContentAsString();
        return Jsoup.parse(html).select("a.day-row__date").eachAttr("href");
    }

    private int statusOf(String path) throws Exception {
        return mvc.perform(get(path)).andReturn().getResponse().getStatus();
    }

    /** 같은 날 다시 보낼 수 있는 길을 모두 밟는다: 다음 tick, 08:05, 재시작한 앱, 관리용 명령. */
    void tryEveryWayToSendAgain(DailyBatchRunner app, LocalDate date) {
        tickAt(app, date, LocalTime.of(8, 1));
        tickAt(app, date, LocalTime.of(8, 5));
        DailyBatchRunner restarted = runner(false);
        tickAt(restarted, date, LocalTime.of(8, 6));
        restarted.runDay(date);
    }
}
