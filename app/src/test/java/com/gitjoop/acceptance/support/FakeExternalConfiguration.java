package com.gitjoop.acceptance.support;

import com.gitjoop.batch.analyze.LlmClient;
import com.gitjoop.batch.collect.TrendingClient;
import com.gitjoop.batch.detail.GitHubClient;
import com.gitjoop.mail.send.MailSender;
import java.util.List;
import java.util.Set;
import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.beans.factory.support.BeanDefinitionRegistry;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

/**
 * 인수 테스트용 가짜 외부 연동과 시계.
 *
 * <ul>
 *   <li>앱의 {@link java.time.Clock}은 {@link MutableClock}이 대신한다 ({@link Primary}).</li>
 *   <li>{@link TrendingClient}·{@link GitHubClient}·{@link LlmClient}·{@link MailSender}는 가짜만 남긴다.
 *       각 구현 티켓(BE-002·004·005·008)이 만든 실제 구현 빈은 정의 단계에서 지워, 만들어지지도 않는다
 *       (실제 구현 빈의 비밀값 검증·외부 호출이 일어나지 않는다).</li>
 * </ul>
 */
@TestConfiguration(proxyBeanMethods = false)
public class FakeExternalConfiguration {

    static final Set<String> FAKE_BEAN_NAMES = Set.of(
            "fakeTrendingClient", "fakeGitHubClient", "fakeLlmClient", "recordingMailSender");
    static final List<Class<?>> REPLACED_TYPES = List.of(
            TrendingClient.class, GitHubClient.class, LlmClient.class, MailSender.class);

    @Bean
    @Primary
    MutableClock acceptanceClock() {
        return new MutableClock();
    }

    @Bean
    @Primary
    FakeTrendingClient fakeTrendingClient() {
        return new FakeTrendingClient();
    }

    @Bean
    @Primary
    FakeGitHubClient fakeGitHubClient() {
        return new FakeGitHubClient();
    }

    @Bean
    @Primary
    FakeLlmClient fakeLlmClient(MutableClock acceptanceClock) {
        return new FakeLlmClient(acceptanceClock);
    }

    @Bean
    @Primary
    RecordingMailSender recordingMailSender() {
        return new RecordingMailSender();
    }

    @Bean
    TestData testData() {
        return new TestData();
    }

    @Bean
    DatabaseCleaner databaseCleaner() {
        return new DatabaseCleaner();
    }

    /** 가짜가 아닌 외부 연동 구현 빈 정의를 지운다. */
    @Bean
    static BeanFactoryPostProcessor removeRealExternalClients() {
        return FakeExternalConfiguration::removeRealBeans;
    }

    private static void removeRealBeans(ConfigurableListableBeanFactory beanFactory) {
        BeanDefinitionRegistry registry = (BeanDefinitionRegistry) beanFactory;
        for (Class<?> type : REPLACED_TYPES) {
            for (String name : beanFactory.getBeanNamesForType(type, true, false)) {
                if (!FAKE_BEAN_NAMES.contains(name) && registry.containsBeanDefinition(name)) {
                    registry.removeBeanDefinition(name);
                }
            }
        }
    }
}
