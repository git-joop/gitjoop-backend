package com.gitjoop.mail.check;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.core.config.CoreConfiguration;
import com.gitjoop.core.port.AlertType;
import com.gitjoop.core.port.OperatorAlertPort;
import com.gitjoop.core.testsupport.TestGitjoopProperties;
import com.gitjoop.mail.send.MailSender;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

/**
 * BE-061 수용 기준: 확인 빈과 앱 시작 리스너는 {@code local}·{@code dev}가 아니고 {@code gitjoop.integration-check.enabled=true}일
 * 때만 만들어진다(기본 꺼짐). 리스너는 {@link ApplicationReadyEvent}에서 앱 시작 확인을 부른다 (01-backend-setup.md §5.5 정한 것 3).
 */
class IntegrationCheckConfigurationTest {

    private final IntegrationCheckServiceTest.FakeMailSender mail = new IntegrationCheckServiceTest.FakeMailSender();
    private final IntegrationCheckServiceTest.FakeAlerts alerts = new IntegrationCheckServiceTest.FakeAlerts();

    private ApplicationContextRunner runner() {
        return new ApplicationContextRunner()
                .withUserConfiguration(CoreConfiguration.class, IntegrationCheckConfiguration.class)
                .withBean(MailSender.class, () -> mail)
                .withBean(OperatorAlertPort.class, () -> alerts)
                .withPropertyValues(TestGitjoopProperties.required());
    }

    @Test
    void 설정이_없으면_확인_빈과_리스너가_없다() {
        runner().run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context).doesNotHaveBean(IntegrationCheckService.class);
            assertThat(context).doesNotHaveBean(IntegrationCheckStartupListener.class);
        });
    }

    @Test
    void 설정이_false면_확인_빈과_리스너가_없다() {
        runner().withPropertyValues("gitjoop.integration-check.enabled=false").run(context -> {
            assertThat(context).doesNotHaveBean(IntegrationCheckService.class);
            assertThat(context).doesNotHaveBean(IntegrationCheckStartupListener.class);
        });
    }

    @Test
    void local_프로필이면_true여도_없다() {
        runner().withPropertyValues("gitjoop.integration-check.enabled=true", "spring.profiles.active=local")
                .run(context -> {
                    assertThat(context).doesNotHaveBean(IntegrationCheckService.class);
                    assertThat(context).doesNotHaveBean(IntegrationCheckStartupListener.class);
                });
    }

    @Test
    void dev_프로필이면_true여도_없다() {
        runner().withPropertyValues("gitjoop.integration-check.enabled=true", "spring.profiles.active=dev")
                .run(context -> {
                    assertThat(context).doesNotHaveBean(IntegrationCheckService.class);
                    assertThat(context).doesNotHaveBean(IntegrationCheckStartupListener.class);
                });
    }

    @Test
    void 프로필이_없고_true면_확인_빈과_리스너가_있다() {
        runner().withPropertyValues("gitjoop.integration-check.enabled=true").run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context).hasSingleBean(IntegrationCheckService.class);
            assertThat(context).hasSingleBean(IntegrationCheckStartupListener.class);
            assertThat(mail.attempts).isEmpty();
            assertThat(alerts.sent).isEmpty();
        });
    }

    @Test
    void 리스너는_ApplicationReadyEvent에서_앱_시작_확인을_1번_부른다() {
        runner().withPropertyValues("gitjoop.integration-check.enabled=true").run(context -> {
            context.publishEvent(
                    new ApplicationReadyEvent(new SpringApplication(), new String[0], context, Duration.ZERO));

            assertThat(mail.attempts).containsExactly("delivered+deploy@resend.dev");
            assertThat(alerts.sent)
                    .extracting(IntegrationCheckServiceTest.Alert::type)
                    .containsExactly(AlertType.DEPLOY_DONE);
            assertThat(mail.sent.get(0).from()).isEqualTo(TestGitjoopProperties.FROM_ADDRESS_VALUE);
        });
    }
}
