package com.gitjoop.mail.bounce;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.core.config.CoreConfiguration;
import com.gitjoop.core.testsupport.TestGitjoopProperties;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

/**
 * BE-035: 웹훅 서명 검증은 dev 프로필도 local과 같이 비밀값 없이 뜨고, 비밀값이 비면 모든 요청을 거절한다
 * (01-backend-setup.md §11.1). local·dev가 아닌 프로필은 비밀값이 비면 시작되지 않는다.
 */
class BounceConfigurationTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(CoreConfiguration.class, BounceConfiguration.class)
            .withPropertyValues(TestGitjoopProperties.required())
            .withPropertyValues("gitjoop.secrets.resend-webhook-secret=");

    @ParameterizedTest
    @ValueSource(strings = {"local", "dev"})
    void local_dev는_비밀값_없이_뜨고_모든_요청을_거절한다(String profile) {
        runner.withPropertyValues("spring.profiles.active=" + profile).run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context).hasSingleBean(ResendWebhookVerifier.class).hasBean("localResendWebhookVerifier");
            ResendWebhookVerifier verifier = context.getBean(ResendWebhookVerifier.class);
            assertThat(verifier.enabled()).isFalse();
            assertThat(verifier.verify("msg_1", "0", "v1,AAAA", "{}")).isFalse();
        });
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "prod"})
    void local_dev가_아니면_비밀값이_비었을_때_시작되지_않는다(String profile) {
        runner.withPropertyValues("spring.profiles.active=" + profile).run(context -> {
            assertThat(context).hasFailed();
            assertThat(context.getStartupFailure())
                    .rootCause()
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("RESEND_WEBHOOK_SECRET");
        });
    }
}
