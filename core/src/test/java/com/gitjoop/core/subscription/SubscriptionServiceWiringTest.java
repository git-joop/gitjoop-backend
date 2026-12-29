package com.gitjoop.core.subscription;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import com.gitjoop.core.config.CoreConfiguration;
import com.gitjoop.core.ops.DailyOpsStats;
import com.gitjoop.core.port.VerificationMailPort;
import com.gitjoop.core.port.WelcomeMailPort;
import com.gitjoop.core.run.DailyRunRepository;
import com.gitjoop.core.testsupport.TestGitjoopProperties;
import java.lang.reflect.Constructor;
import java.util.Arrays;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.NoSuchBeanDefinitionException;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Lazy;
import org.springframework.transaction.PlatformTransactionManager;

/** BE-014: {@code VerificationMailPort}는 {@code @Lazy} 없이 주입하고, 빈이 없으면 시작에 실패한다. */
class SubscriptionServiceWiringTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withPropertyValues(TestGitjoopProperties.required())
            .withUserConfiguration(CoreConfiguration.class, VerificationMailExecutorConfiguration.class)
            .withBean(SubscriberRepository.class, () -> mock(SubscriberRepository.class))
            .withBean(PlatformTransactionManager.class, () -> mock(PlatformTransactionManager.class))
            .withBean(DailyOpsStats.class, () -> mock(DailyOpsStats.class))
            .withBean(DailyRunRepository.class, () -> mock(DailyRunRepository.class))
            .withBean(WelcomeMailPort.class, RecordingWelcomeMail::new)
            .withBean(SubscriptionService.class);

    @Test
    void SubscriptionService에는_Lazy가_없다() {
        assertThat(SubscriptionService.class.isAnnotationPresent(Lazy.class)).isFalse();
        for (Constructor<?> constructor : SubscriptionService.class.getDeclaredConstructors()) {
            assertThat(constructor.isAnnotationPresent(Lazy.class)).isFalse();
            assertThat(Arrays.stream(constructor.getParameters()).filter(p -> p.isAnnotationPresent(Lazy.class)))
                    .isEmpty();
        }
    }

    @Test
    void VerificationMailPort_빈이_없으면_컨텍스트가_시작되지_않는다() {
        runner.run(context -> {
            assertThat(context).hasFailed();
            assertThat(context.getStartupFailure())
                    .rootCause()
                    .isInstanceOf(NoSuchBeanDefinitionException.class)
                    .hasMessageContaining(VerificationMailPort.class.getName());
        });
    }

    @Test
    void VerificationMailPort_빈이_있으면_시작된다() {
        runner.withBean(VerificationMailPort.class, () -> (email, url) -> {})
                .run(context -> assertThat(context).hasNotFailed().hasSingleBean(SubscriptionService.class));
    }
}
