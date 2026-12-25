package com.gitjoop.acceptance.support;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.batch.collect.TrendingClient;
import com.gitjoop.batch.collect.TrendingItem;
import com.gitjoop.mail.send.MailSendResult;
import com.gitjoop.mail.send.MailSender;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 구현 티켓(BE-002·004·005·008)이 실제 구현 빈을 넣어도, 인수 테스트에서는 가짜만 남고 실제 구현은 만들어지지 않는다.
 * (실제 구현 빈 정의를 지우는 후처리기만 떼어 확인한다.)
 */
class FakeExternalConfigurationTest {

    static boolean realCreated;

    @Configuration(proxyBeanMethods = false)
    static class RealClients {

        @Bean
        TrendingClient jsoupTrendingClient() {
            realCreated = true;
            return new TrendingClient() {
                @Override
                public List<TrendingItem> fetchDaily() {
                    return List.of();
                }

                @Override
                public List<TrendingItem> fetchWeekly(LocalDate runDate) {
                    return List.of();
                }
            };
        }

        @Bean
        MailSender resendMailSender() {
            realCreated = true;
            return mail -> new MailSendResult("real");
        }
    }

    @Configuration(proxyBeanMethods = false)
    static class Fakes {

        @Bean
        FakeTrendingClient fakeTrendingClient() {
            return new FakeTrendingClient();
        }

        @Bean
        RecordingMailSender recordingMailSender() {
            return new RecordingMailSender();
        }

        @Bean
        static BeanFactoryPostProcessor removeRealExternalClients() {
            return FakeExternalConfiguration.removeRealExternalClients();
        }
    }

    @Test
    void 실제_구현_빈은_지워지고_가짜만_남는다() {
        realCreated = false;
        try (var context = new AnnotationConfigApplicationContext(RealClients.class, Fakes.class)) {
            assertThat(context.getBeansOfType(TrendingClient.class)).containsOnlyKeys("fakeTrendingClient");
            assertThat(context.getBeansOfType(MailSender.class)).containsOnlyKeys("recordingMailSender");
            assertThat(context.getBean(TrendingClient.class)).isInstanceOf(FakeTrendingClient.class);
        }
        assertThat(realCreated).isFalse();
    }
}
