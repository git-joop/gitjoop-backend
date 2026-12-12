package com.gitjoop.acceptance.integrationcheck;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.acceptance.support.AcceptanceTest;
import com.gitjoop.acceptance.support.FakeLlmClient.Behavior;
import com.gitjoop.acceptance.support.TrendingFixtures;
import com.gitjoop.batch.collect.TrendingItem;
import com.gitjoop.batch.schedule.DailyBatchRunner;
import com.gitjoop.core.port.AlertType;
import com.gitjoop.mail.check.IntegrationCheckService;
import java.time.Duration;
import java.time.LocalTime;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.ConfigurableApplicationContext;

/**
 * TE-016 공통: 설정({@code gitjoop.integration-check.enabled})을 켜지 않은 기존 인수 테스트 컨텍스트에서는 확인을 하지 않는다.
 * 다른 인수 테스트와 같은 컨텍스트를 쓴다({@link AcceptanceTest}에 아무것도 더하지 않음).
 */
class CheckDisabledAcceptanceTest extends AcceptanceTest {

    @Autowired
    private ObjectProvider<IntegrationCheckService> integrationCheck;

    @Autowired
    private DailyBatchRunner runner;

    @Autowired
    private ConfigurableApplicationContext context;

    @Test
    @DisplayName("공통: 설정을 켜지 않으면 앱 시작·05:00 배치 시작 때 확인 테스트 발송이 0통이고 디스코드 확인도 0번이다")
    void noCheckWhenDisabled() {
        List<TrendingItem> items = TrendingFixtures.normal();
        trending.respondWith(items);
        items.stream().filter(i -> i.rank() <= 10).forEach(i -> github.givenRepo(i.fullName()));
        llm.defaultBehavior(Behavior.failure());

        context.publishEvent(new ApplicationReadyEvent(new SpringApplication(), new String[0], context, Duration.ZERO));
        clock.set(clock.today(), LocalTime.of(5, 0));
        runner.tick();

        assertThat(integrationCheck.getIfAvailable()).isNull();
        assertThat(jdbc.queryForObject("select status from daily_run where run_date = ?", String.class, clock.today()))
                .isEqualTo("READY");
        assertThat(mailSender.attempts()).extracting(m -> m.to()).noneMatch(to -> to.endsWith("@resend.dev"));
        assertThat(operatorAlerts.connectionChecks()).isZero();
        assertThat(operatorAlerts.sent())
                .extracting(a -> a.type())
                .doesNotContain(AlertType.DEPLOY_DONE, AlertType.RESEND_CHECK_FAILED, AlertType.DISCORD_CHECK_FAILED);
        assertThat(mailSender.sent())
                .extracting(m -> m.mail().subject())
                .noneMatch(subject -> subject.contains("연결 확인"));
    }
}
