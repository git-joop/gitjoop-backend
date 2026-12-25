package com.gitjoop.batch.detail;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.core.config.GitjoopProperties;
import com.gitjoop.core.testsupport.TestGitjoopProperties;
import java.time.Clock;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.restclient.autoconfigure.RestClientAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;

/**
 * 실제 {@link GitHubClient} 빈은 local이 아닌 프로필에서만 만들어지고, 만들어질 때 GITHUB_TOKEN을 검증한다.
 * local 프로필은 토큰 없이 가짜 클라이언트를 쓴다 (01-backend-setup.md §6.2, 05-tickets.md §3.2).
 */
class GitHubClientConfigurationTest {

    @Configuration(proxyBeanMethods = false)
    @EnableConfigurationProperties(GitjoopProperties.class)
    static class Properties {}

    final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(RestClientAutoConfiguration.class))
            .withUserConfiguration(Properties.class, GitHubClientConfiguration.class, LocalGitHubClient.class)
            .withBean(Clock.class, Clock::systemUTC)
            .withPropertyValues(TestGitjoopProperties.required());

    @Test
    void local이_아니고_토큰이_있으면_실제_클라이언트를_쓴다() {
        runner.withPropertyValues(TestGitjoopProperties.GITHUB_TOKEN).run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context.getBean(GitHubClient.class)).isInstanceOf(RestGitHubClient.class);
            assertThat(context).doesNotHaveBean(LocalGitHubClient.class);
        });
    }

    @Test
    void local이_아니고_토큰이_비면_시작되지_않는다() {
        runner.run(context -> assertThat(context)
                .getFailure()
                .rootCause()
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("GITHUB_TOKEN"));
        runner.withPropertyValues("gitjoop.secrets.github-token=  ")
                .run(context -> assertThat(context).getFailure().rootCause().hasMessageContaining("GITHUB_TOKEN"));
    }

    @Test
    void local은_토큰_없이_뜨고_가짜_클라이언트를_쓴다() {
        runner.withPropertyValues("spring.profiles.active=local").run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context.getBean(GitHubClient.class)).isInstanceOf(LocalGitHubClient.class);
            assertThat(context).doesNotHaveBean(RestGitHubClient.class);
        });
    }
}
