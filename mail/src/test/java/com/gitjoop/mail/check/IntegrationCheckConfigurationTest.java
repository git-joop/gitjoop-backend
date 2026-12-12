package com.gitjoop.mail.check;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.core.config.CoreConfiguration;
import com.gitjoop.core.port.OperatorAlertPort;
import com.gitjoop.core.testsupport.TestGitjoopProperties;
import com.gitjoop.core.theme.ThemeConfiguration;
import com.gitjoop.core.view.AlertType;
import com.gitjoop.mail.check.IntegrationCheckServiceTest.FakeAlerts;
import com.gitjoop.mail.check.IntegrationCheckServiceTest.FakeMail;
import com.gitjoop.mail.send.MailSender;
import com.gitjoop.mail.send.OutgoingMail;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.ConfigurableApplicationContext;

/**
 * BE-061 수용 기준: 확인 빈·시작 리스너는 {@code local}·{@code dev}가 아니고 {@code gitjoop.integration-check.enabled=true}일 때만
 * 만들어진다(기본 꺼짐). 리스너는 {@link ApplicationReadyEvent}에서 앱 시작 확인을 1번 한다. 외부 연동은 가짜만 쓴다.
 */
class IntegrationCheckConfigurationTest {

    private final FakeMail mail = new FakeMail();
    private final FakeAlerts alerts = new FakeAlerts();

    private ApplicationContextRunner runner() {
        return new ApplicationContextRunner()
                .withUserConfiguration(
                        CoreConfiguration.class, ThemeConfiguration.class, IntegrationCheckConfiguration.class)
                .withBean(MailSender.class, () -> mail)
                .withBean(OperatorAlertPort.class, () -> alerts)
                .withPropertyValues(TestGitjoopProperties.REQUIRED);
    }

    @Test
    void 설정이_없으면_빈이_없다() {
        runner().run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context).doesNotHaveBean(IntegrationCheckService.class);
            assertThat(context).doesNotHaveBean(IntegrationCheckStartupListener.class);
        });
    }

    @Test
    void 설정이_false면_빈이_없다() {
        runner().withPropertyValues("gitjoop.integration-check.enabled=false").run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context).doesNotHaveBean(IntegrationCheckService.class);
            assertThat(context).doesNotHaveBean(IntegrationCheckStartupListener.class);
        });
    }

    @Test
    void local_dev_프로필은_true여도_빈이_없다() {
        for (String profile : new String[] {"local", "dev"}) {
            runner().withPropertyValues("spring.profiles.active=" + profile, "gitjoop.integration-check.enabled=true")
                    .run(context -> {
                        assertThat(context).as(profile).hasNotFailed();
                        assertThat(context).as(profile).doesNotHaveBean(IntegrationCheckService.class);
                        assertThat(context).as(profile).doesNotHaveBean(IntegrationCheckStartupListener.class);
                    });
        }
    }

    @Test
    void 프로필이_없고_true면_빈이_있고_만들기만으로는_아무것도_보내지_않는다() {
        runner().withPropertyValues("gitjoop.integration-check.enabled=true").run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context).hasSingleBean(IntegrationCheckService.class);
            assertThat(context).hasSingleBean(IntegrationCheckStartupListener.class);
        });
        assertThat(mail.attempts).isEmpty();
        assertThat(alerts.attempts).isEmpty();
        assertThat(alerts.checks).isZero();
    }

    @Test
    void ApplicationReadyEvent를_받으면_Resend_테스트_발송_뒤_DEPLOY_DONE을_1번씩_보낸다() {
        runner().withPropertyValues("gitjoop.integration-check.enabled=true").run(context -> {
            ConfigurableApplicationContext source =
                    (ConfigurableApplicationContext) context.getSourceApplicationContext();
            source.publishEvent(
                    new ApplicationReadyEvent(new SpringApplication(), new String[0], source, Duration.ZERO));
        });
        assertThat(mail.sent).extracting(OutgoingMail::to).containsExactly("delivered+deploy@resend.dev");
        assertThat(mail.sent.getFirst().from()).isEqualTo(TestGitjoopProperties.FROM_ADDRESS_VALUE);
        assertThat(alerts.attempts).containsExactly(AlertType.DEPLOY_DONE);
    }
}
