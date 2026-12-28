package com.gitjoop.acceptance.daily;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.acceptance.support.FakeLlmClient.Behavior;
import com.gitjoop.acceptance.support.TrendingFixtures;
import com.gitjoop.batch.collect.TrendingItem;
import com.gitjoop.batch.schedule.DailyBatchRunner;
import com.gitjoop.core.port.AlertType;
import java.time.LocalTime;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * BE-031 수용 기준: 운영자 알림은 디스코드(가짜 {@code OperatorAlertPort})로만 가고 메일로는 가지 않으며, 미리보기 메일은 운영자 주소로 간다.
 * 탑10 소개가 모두 짧은 소개인 날은 {@code READY}가 된 뒤 {@code ALL_SHORT} 알림 1통이고 메일은 그대로 나간다.
 */
class OperatorAlertAcceptanceTest extends DailyAcceptanceTest {

    /** 탑10 모두 AI 호출 실패 → 모두 짧은 소개. */
    private void givenAllShortDay() {
        List<TrendingItem> items = TrendingFixtures.normal();
        trending.respondWith(items);
        items.stream().filter(i -> i.rank() <= 10).forEach(i -> github.givenRepo(i.fullName()));
        llm.defaultBehavior(Behavior.failure());
    }

    private int allShortRows() {
        return count("select count(*) from run_alert where alert_key = 'ALL_SHORT'");
    }

    @Test
    @DisplayName("DEC-26 ①: 탑10이 모두 짧은 소개인 날 READY가 된 뒤 ALL_SHORT 알림 1통, 메일은 그대로 발송, 재실행해도 2통째 없음")
    void allShortDaySendsOneAlertAndMailStillGoes() {
        givenAllShortDay();
        data.activeSubscriber("alice@example.com");
        DailyBatchRunner app = runner(false);

        tickAt(app, LocalTime.of(5, 0));
        assertThat(status(today())).isEqualTo("READY");
        assertThat(count("select count(*) from introduction where final_volume = 'SHORT'"))
                .isEqualTo(10);
        assertThat(sentAlerts()).singleElement().satisfies(a -> {
            assertThat(a.type()).isEqualTo(AlertType.ALL_SHORT);
            assertThat(a.firstLine()).isEqualTo("[깃줍 운영] 전체 소개 0개 11/25");
            assertThat(a.message())
                    .isEqualTo("오늘 새로 들어온 저장소 10개가 모두 짧은 소개입니다. 메일은 그대로 보냅니다."
                            + " Anthropic API 키·GitHub 토큰·AI 비용 한도를 확인해 주세요.");
        });
        assertThat(allShortRows()).isEqualTo(1);

        // 같은 날 다시 READY로 가도(예: 중간 상태로 되돌려 관리용 명령 재실행) 2통째는 가지 않는다
        jdbc.update("update daily_run set status = 'ANALYZING' where run_date = ?", today());
        assertThat(app.runDay(today())).isNotNull();
        tickAt(app, LocalTime.of(8, 0));
        app.runDay(today());

        assertThat(status(today())).isEqualTo("SENT");
        assertThat(dailyMailsTo("alice@example.com")).hasSize(1); // 발송은 막지 않는다
        assertThat(operatorAlerts.ofType(AlertType.ALL_SHORT)).hasSize(1);
        assertThat(allShortRows()).isEqualTo(1);
    }

    @Test
    @DisplayName("DEC-26 ①: 소개 중 1개라도 전체 소개면 ALL_SHORT 알림이 가지 않는다")
    void oneFullIntroMeansNoAllShortAlert() {
        givenAllShortDay();
        List<TrendingItem> items = TrendingFixtures.normal();
        llm.forPrompt("- 이름: " + items.getFirst().fullName() + "\n", Behavior.success(analysis(FIRST_HOOK)));

        runWholeDay(runner(false), today());

        assertThat(status(today())).isEqualTo("SENT");
        assertThat(count("select count(*) from introduction where final_volume = 'FULL'"))
                .isEqualTo(1);
        assertThat(sentAlerts()).isEmpty();
        assertThat(allShortRows()).isZero();
    }

    @Test
    @DisplayName("BE-031: 알림 보내기에 실패해도 run_alert 행은 남고 그날 같은 알림을 다시 보내지 않는다")
    void failedAlertIsNotResent() {
        givenAllShortDay();
        operatorAlerts.failAll();
        DailyBatchRunner app = runner(false);

        tickAt(app, LocalTime.of(5, 0));
        jdbc.update("update daily_run set status = 'ANALYZING' where run_date = ?", today());
        tickAt(app, LocalTime.of(5, 30));

        assertThat(status(today())).isEqualTo("READY");
        assertThat(operatorAlerts.ofType(AlertType.ALL_SHORT)).hasSize(1); // 보내려고 한 것은 1번
        assertThat(allShortRows()).isEqualTo(1);
    }

    @Test
    @DisplayName("DEC-26: 운영자 알림은 메일로 가지 않고, 미리보기 메일은 지금처럼 운영자 주소로 간다")
    void alertsAreNotMailedButPreviewStillGoesToOperator() {
        trending.failWithNetworkError();
        runWholeDay(runner, today()); // 수집 실패 알림

        assertThat(sentAlerts()).extracting(a -> a.type()).containsExactly(AlertType.COLLECT_FAILED);
        assertThat(mailSender.sent()).as("가짜 MailSender 기록 0통").isEmpty();

        operatorAlerts.reset();
        trending.reset();
        givenNormalDay();
        runWholeDay(runner, today().plusDays(1)); // 기본 설정: 미리보기 켜짐

        assertThat(dailyMailsTo(OPERATOR)).hasSize(1);
        assertThat(alertMails()).isEmpty();
        assertThat(mailSender.sent()).hasSize(1);
    }
}
