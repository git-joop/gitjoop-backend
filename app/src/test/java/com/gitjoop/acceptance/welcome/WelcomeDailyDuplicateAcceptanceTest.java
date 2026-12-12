package com.gitjoop.acceptance.welcome;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.batch.send.SendStep;
import java.time.LocalDate;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * TE-015 ⑤ 정기 메일 중복 (F-006, F-042): 환영 메일에 담긴 날의 발송 대상에서 그 구독자를 뺀다(02-architecture.md §2.4
 * "발송 대상 고정", §4.4 "환영 메일").
 */
@DisplayName("F-006 환영 메일과 정기 메일 중복")
class WelcomeDailyDuplicateAcceptanceTest extends WelcomeAcceptanceSupport {

    private static final LocalDate DAY_R = LocalDate.of(2026, 11, 24);
    private static final LocalDate NEXT_DAY = LocalDate.of(2026, 11, 25);
    private static final String OTHER = "other@example.com";

    @Test
    @DisplayName(
            "TE-015 ⑤정기 메일 중복(F-006): 활성 구독자 0명이라 발송 행 없이 SENT가 된 날 R의 SendStep이 다시 불려도 환영 메일로 R을 받은 구독자의 R 발송 행은 생기지 않고, 다음 날 정기 메일은 받는다")
    void welcomedSubscriberIsExcludedFromThatDayButGetsNextDay() throws Exception {
        long dayR = publishDay(DAY_R, "dayr");
        SendStep.Result empty = sendStep.run(dayR);
        assertThat(empty).as("활성 구독자 0명인 날 (02 §2.4)").isEqualTo(new SendStep.Result(0, 0, 0));
        assertThat(deliveryCount()).as("발송 행 없이 SENT").isZero();

        subscribeAndReceiveWelcome(READER);
        assertThat(welcomeRunId(READER)).as("환영 메일에 담긴 날 = R").isEqualTo(dayR);
        data.activeSubscriber(OTHER); // 대조군: 환영 메일로 R을 받지 않은 구독자

        sendStep.run(dayR);

        assertThat(deliveryCount(dayR, READER)).as("환영 메일로 R을 받은 구독자의 R 발송 행").isZero();
        assertThat(dailyMails(READER)).as("R 정기 메일을 또 받지 않는다").isEmpty();
        assertThat(deliveryCount(dayR, OTHER)).as("대조군은 R 발송 행이 생긴다").isEqualTo(1);
        assertThat(dailyMails(OTHER)).hasSize(1);

        long next = publishDay(NEXT_DAY, "next");
        sendStep.run(next);

        assertThat(deliveryCount(next, READER)).as("다음 날 발송 행").isEqualTo(1);
        assertThat(dailyMails(READER))
                .as("다음 날 정기 메일은 받는다")
                .singleElement()
                .satisfies(m -> assertThat(m.mail().html()).contains(repo("next", 1)));
    }
}
