package com.gitjoop.core.subscription;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import com.gitjoop.core.config.CoreConfiguration;
import com.gitjoop.core.ops.DailyOpsStats;
import com.gitjoop.core.port.VerificationMailPort;
import com.gitjoop.core.port.WelcomeMailPort;
import com.gitjoop.core.run.DailyRunRepository;
import com.gitjoop.core.testsupport.TestGitjoopProperties;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.NoSuchBeanDefinitionException;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.transaction.PlatformTransactionManager;

/** BE-047: {@code WelcomeMailPort}도 인증 메일 포트처럼 반드시 있어야 하고, 빈이 없으면 시작에 실패한다. */
class SubscriptionWelcomeWiringTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withPropertyValues(TestGitjoopProperties.required())
            .withUserConfiguration(CoreConfiguration.class, VerificationMailExecutorConfiguration.class)
            .withBean(SubscriberRepository.class, () -> mock(SubscriberRepository.class))
            .withBean(DailyRunRepository.class, () -> mock(DailyRunRepository.class))
            .withBean(PlatformTransactionManager.class, () -> mock(PlatformTransactionManager.class))
            .withBean(DailyOpsStats.class, () -> mock(DailyOpsStats.class))
            .withBean(VerificationMailPort.class, () -> (email, url) -> {})
            .withBean(SubscriptionService.class);

    @Test
    void WelcomeMailPort_빈이_없으면_컨텍스트가_시작되지_않는다() {
        runner.run(context -> {
            assertThat(context).hasFailed();
            assertThat(context.getStartupFailure())
                    .rootCause()
                    .isInstanceOf(NoSuchBeanDefinitionException.class)
                    .hasMessageContaining(WelcomeMailPort.class.getName());
        });
    }

    @Test
    void WelcomeMailPort_빈이_있으면_시작된다() {
        runner.withBean(WelcomeMailPort.class, RecordingWelcomeMail::new)
                .run(context -> assertThat(context).hasNotFailed().hasSingleBean(SubscriptionService.class));
    }
}
