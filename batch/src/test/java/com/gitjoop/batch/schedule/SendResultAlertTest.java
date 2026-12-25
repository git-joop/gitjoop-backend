package com.gitjoop.batch.schedule;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.batch.schedule.DailyRunTransitions.SendFinish;
import com.gitjoop.core.delivery.DeliveryFailure;
import com.gitjoop.core.delivery.RecipientKind;
import com.gitjoop.core.delivery.SendQuota;
import com.gitjoop.core.port.AlertType;
import com.gitjoop.mail.alert.OperatorAlertContent;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.LongStream;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** BE-114 발송 결과 알림의 종류와 글 (02-architecture.md §2.4 "발송 결과 알림"). DB 없이 본다. */
class SendResultAlertTest {

    static final String REASON = "정기 메일을 보내지 못했습니다. (MailSendException)";
    static final String QUOTA_CLOSING = "못 보낸 메일은 다시 보내지 않고, 다음 날은 평소대로 시도합니다. Resend 요금제를 확인해 주세요.";

    private static DeliveryFailure failure(long subscriberId, @Nullable String reason) {
        return new DeliveryFailure(RecipientKind.SUBSCRIBER, subscriberId, reason);
    }

    private static SendResultAlert completed(long sent, DeliveryFailure... failures) {
        return SendResultAlert.of(new SendReport(SendFinish.COMPLETED, sent, 0, 0, List.of(failures)))
                .orElseThrow();
    }

    @Test
    void 같은_이유로_실패한_구독자를_한_줄로_묶는다() {
        SendResultAlert alert = completed(3, failure(12, REASON), failure(15, REASON));

        assertThat(alert.type()).isEqualTo(AlertType.SEND_FAILED);
        assertThat(alert.message()).isEqualTo("보냄 3통, 실패 2통.\n\n구독자 12, 15: " + REASON);
    }

    @Test
    void 이유마다_한_줄이고_줄은_발송_행_순서다() {
        SendResultAlert alert = completed(0, failure(1, "나"), failure(2, "가"), failure(3, "나"));

        assertThat(alert.message()).isEqualTo("보냄 0통, 실패 3통.\n\n구독자 1, 3: 나\n구독자 2: 가");
    }

    @Test
    void 실패가_없는_정상_끝과_이미_끝난_날은_알림이_없다() {
        assertThat(SendResultAlert.of(new SendReport(SendFinish.COMPLETED, 5, 0, 0, List.of())))
                .isEmpty();
        assertThat(SendResultAlert.of(SendReport.NOT_SENDING)).isEmpty();
    }

    @Test
    void 미리보기_행은_운영자로_적는다() {
        assertThat(completed(0, new DeliveryFailure(RecipientKind.OPERATOR, null, "이유"))
                        .message())
                .isEqualTo("보냄 0통, 실패 1통.\n\n운영자: 이유");
    }

    @Test
    void 이유가_70자면_그대로_71자면_70자와_말줄임표다() {
        assertThat(completed(0, failure(1, "가".repeat(70))).message()).endsWith("구독자 1: " + "가".repeat(70));
        assertThat(completed(0, failure(1, "가".repeat(71))).message()).endsWith("구독자 1: " + "가".repeat(70) + "…");
    }

    @Test
    void 이유가_비어_있는_행도_번호를_적는다() {
        assertThat(completed(0, failure(7, null)).message()).contains("구독자 7: ").doesNotContain("null");
    }

    @Test
    void 실패가_20명이면_모두_적고_21명이면_외_1명이다() {
        DeliveryFailure[] twenty =
                LongStream.rangeClosed(1, 20).mapToObj(i -> failure(i, REASON)).toArray(DeliveryFailure[]::new);
        DeliveryFailure[] twentyOne =
                LongStream.rangeClosed(1, 21).mapToObj(i -> failure(i, REASON)).toArray(DeliveryFailure[]::new);

        assertThat(completed(0, twenty).message()).contains("19, 20: ").doesNotContain("외 ");
        assertThat(completed(0, twentyOne).message())
                .contains("19, 20: ")
                .doesNotContain("21:")
                .endsWith("\n외 1명");
    }

    @ParameterizedTest
    @CsvSource({"DAILY, 하루", "MONTHLY, 한 달"})
    void 한도_문구인_행이_있으면_메일_한도_초과이고_그_번호는_목록에_없다(SendQuota quota, String label) {
        SendResultAlert alert = completed(
                2,
                failure(3, quota.failureReason()),
                failure(4, quota.failureReason()),
                failure(5, quota.failureReason()));

        assertThat(alert.type()).isEqualTo(AlertType.MAIL_QUOTA_EXCEEDED);
        assertThat(alert.message())
                .isEqualTo("Resend의 " + label + " 발송 한도를 넘어 남은 발송을 멈췄습니다. 보냄 2통, 한도 때문에 못 보냄 3통.\n" + QUOTA_CLOSING);
    }

    @Test
    void 한도_전에_다른_이유로_실패한_구독자는_수와_번호와_이유를_적는다() {
        String quota = SendQuota.DAILY.failureReason();

        assertThat(completed(1, failure(12, REASON), failure(13, quota), failure(14, quota))
                        .message())
                .isEqualTo("Resend의 하루 발송 한도를 넘어 남은 발송을 멈췄습니다. 보냄 1통, 한도 때문에 못 보냄 2통. 다른 이유로 실패 1통.\n\n구독자 12: "
                        + REASON + "\n" + QUOTA_CLOSING);
    }

    @Test
    void 중단이면_한도_문구인_행이_있어도_발송_중단이고_실패에_세지만_목록에는_없다() {
        SendResultAlert alert = SendResultAlert.of(new SendReport(
                        SendFinish.INTERRUPTED,
                        50,
                        1,
                        48,
                        List.of(failure(9, REASON), failure(10, SendQuota.DAILY.failureReason()))))
                .orElseThrow();

        assertThat(alert.type()).isEqualTo(AlertType.SEND_INTERRUPTED);
        assertThat(alert.message())
                .isEqualTo("발송이 끝까지 진행되지 못했습니다(앱 종료 또는 오류). 보냄 50통, 실패 2통, 결과를 모름 1통, 보내지 않음 48통."
                        + " 남은 구독자에게는 그날 보내지 않습니다.\n\n구독자 9: " + REASON);
    }

    @ParameterizedTest
    @ValueSource(strings = {"SEND_FAILED", "MAIL_QUOTA_EXCEEDED", "SEND_INTERRUPTED"})
    void 이유가_모두_다르고_70자를_넘어도_알림_전체가_2000자_이하이고_외_n명이_잘리지_않는다(AlertType type) {
        List<DeliveryFailure> failures = new ArrayList<>();
        for (int i = 0; i < 9_999; i++) {
            failures.add(failure(
                    1_000_000 + i, i + "가".repeat(1000 - String.valueOf(i).length())));
        }
        if (type == AlertType.MAIL_QUOTA_EXCEEDED) {
            failures.add(failure(2_000_000, SendQuota.MONTHLY.failureReason()));
        }
        SendFinish finish = type == AlertType.SEND_INTERRUPTED ? SendFinish.INTERRUPTED : SendFinish.COMPLETED;
        SendResultAlert alert = SendResultAlert.of(new SendReport(finish, 99_999, 9_999, 99_999, failures))
                .orElseThrow();
        assertThat(alert.type()).isEqualTo(type);

        String content = OperatorAlertContent.of("깃줍", type, LocalDate.of(2026, 12, 25), alert.message());

        assertThat(content.length()).isLessThanOrEqualTo(2000);
        assertThat(content).endsWith(alert.message()).contains("\n외 9979명");
    }
}
