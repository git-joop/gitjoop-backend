package com.gitjoop.acceptance.integrationcheck;

import com.gitjoop.acceptance.support.AcceptanceTest;
import com.gitjoop.acceptance.support.FakeLlmClient.Behavior;
import com.gitjoop.acceptance.support.RecordingMailSender;
import com.gitjoop.acceptance.support.RecordingMailSender.SentMail;
import com.gitjoop.acceptance.support.RecordingOperatorAlerts;
import com.gitjoop.acceptance.support.RecordingOperatorAlerts.Alert;
import com.gitjoop.acceptance.support.TrendingFixtures;
import com.gitjoop.batch.collect.TrendingItem;
import com.gitjoop.batch.schedule.BatchStartCheckExecutor;
import com.gitjoop.core.testsupport.TestGitjoopProperties;
import java.time.LocalDate;
import java.util.List;
import org.springframework.boot.availability.AvailabilityChangeEvent;
import org.springframework.boot.availability.ReadinessState;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.ApplicationListener;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.test.context.TestPropertySource;

/**
 * TE-016 외부 연동 확인 인수 테스트의 바탕 (F-044·F-045, DEC-35, 01-backend-setup.md §5.5).
 *
 * <ul>
 *   <li>{@code gitjoop.integration-check.enabled=true}를 넘겨 다른 인수 테스트와 섞이지 않는 별도 컨텍스트를 띄운다. 프로필이 없으므로
 *       실행 환경은 운영이고 확인 빈({@code IntegrationCheckService})이 만들어진다. 이 패키지의 확인 테스트는 모두 이 컨텍스트 하나를
 *       나눠 쓴다.</li>
 *   <li>Resend·디스코드는 가짜({@link RecordingMailSender}·{@link RecordingOperatorAlerts})다.</li>
 *   <li>05:00 배치 시작 확인은 동기 실행기({@link BatchStartCheckExecutor#sync()})로 tick 스레드에서 끝까지 돈다.
 *       그래서 tick이 끝나면 확인 결과가 이미 기록되어 있다.</li>
 *   <li>앱이 처음 떴을 때의 확인 결과는 {@link StartupRecord}가 {@code ApplicationReadyEvent} 바로 뒤(준비 상태
 *       {@code ACCEPTING_TRAFFIC})에 떠 둔다. 테스트마다 가짜를 비우기 전의 기록이다.</li>
 * </ul>
 */
@TestPropertySource(properties = "gitjoop.integration-check.enabled=true")
@Import(IntegrationCheckAcceptanceTest.IntegrationCheckTestConfiguration.class)
abstract class IntegrationCheckAcceptanceTest extends AcceptanceTest {

    static final String OPERATOR = TestGitjoopProperties.OPERATOR_ADDRESS_VALUE;
    static final String DEPLOY_TEST_ADDRESS = "delivered+deploy@resend.dev";
    static final String BATCH_TEST_ADDRESS = "delivered+batch@resend.dev";
    static final String RESEND_ERROR = "Resend 발송 요청이 실패했습니다: HTTP 403 validation_error";

    @TestConfiguration(proxyBeanMethods = false)
    static class IntegrationCheckTestConfiguration {

        @Bean
        @Primary
        BatchStartCheckExecutor syncBatchStartCheckExecutor() {
            return BatchStartCheckExecutor.sync();
        }

        @Bean
        StartupRecord startupRecord(RecordingMailSender mailSender, RecordingOperatorAlerts operatorAlerts) {
            return new StartupRecord(mailSender, operatorAlerts);
        }
    }

    /** 앱이 처음 떴을 때 확인이 보낸 메일·알림. */
    static final class StartupRecord implements ApplicationListener<AvailabilityChangeEvent<?>> {

        private final RecordingMailSender mailSender;
        private final RecordingOperatorAlerts operatorAlerts;
        private volatile List<SentMail> mails;
        private volatile List<Alert> alerts;

        StartupRecord(RecordingMailSender mailSender, RecordingOperatorAlerts operatorAlerts) {
            this.mailSender = mailSender;
            this.operatorAlerts = operatorAlerts;
        }

        @Override
        public void onApplicationEvent(AvailabilityChangeEvent<?> event) {
            if (event.getState() == ReadinessState.ACCEPTING_TRAFFIC && alerts == null) {
                mails = mailSender.sent();
                alerts = operatorAlerts.sent();
            }
        }

        List<SentMail> mails() {
            return mails;
        }

        List<Alert> alerts() {
            return alerts;
        }
    }

    /** 정상 하루: Trending 25개, 탑10 레포의 GitHub 응답, 스키마에 맞는 AI 응답. */
    void givenNormalDay() {
        List<TrendingItem> items = TrendingFixtures.normal();
        trending.respondWith(items);
        items.stream().filter(i -> i.rank() <= 10).forEach(i -> github.givenRepo(i.fullName()));
        llm.defaultBehavior(Behavior.success("""
                {"hook":"hook","oneLiner":"한 줄 소개","easyExplanation":"쉬운 설명","reason":"지금 뜨는 이유",\
                "detail":{"overview":["자세한 설명"],"sections":[{"title":"이렇게 써요","blocks":[{"type":"paragraph","text":"명령 하나로 시작해요"}]}],"extras":[],"recentChanges":[],"who":[],"notes":[]}}"""));
    }

    String status(LocalDate date) {
        return jdbc.queryForObject("select status from daily_run where run_date = ?", String.class, date);
    }

    /** 확인 테스트 메일(Resend 테스트 주소)로 보내려고 한 것. 실패 포함. */
    List<String> testMailAttempts() {
        return mailSender.attempts().stream()
                .map(m -> m.to())
                .filter(to -> to.endsWith("@resend.dev"))
                .toList();
    }
}
