package com.gitjoop.batch.collect;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** local 프로필의 TrendingClient는 가짜이고, 홀수·짝수 날 샘플이 서로 다르다. */
class LocalFakeTrendingClientTest {

    static final Clock CLOCK = Clock.fixed(Instant.parse("2026-11-28T20:00:00Z"), ZoneId.of("Asia/Seoul"));

    @Configuration(proxyBeanMethods = false)
    static class ClockConfig {
        @Bean
        Clock clock() {
            return CLOCK;
        }
    }

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(ClockConfig.class, JsoupTrendingClient.class, LocalFakeTrendingClient.class);

    @Test
    void local_프로필에서는_가짜_TrendingClient만_만들어진다() {
        runner.withPropertyValues("spring.profiles.active=local").run(context -> {
            assertThat(context).hasSingleBean(TrendingClient.class);
            assertThat(context.getBean(TrendingClient.class)).isInstanceOf(LocalFakeTrendingClient.class);
            assertThat(context).doesNotHaveBean(JsoupTrendingClient.class);
        });
    }

    @Test
    void local이_아니면_실제_TrendingClient가_만들어진다() {
        runner.run(context -> {
            assertThat(context).hasSingleBean(TrendingClient.class);
            assertThat(context.getBean(TrendingClient.class)).isInstanceOf(JsoupTrendingClient.class);
        });
    }

    @Test
    void 일이_홀수면_odd_짝수면_even_샘플이다() {
        assertThat(LocalFakeTrendingClient.sampleFor(LocalDate.parse("2026-11-29"))).isEqualTo(LocalFakeTrendingClient.ODD);
        assertThat(LocalFakeTrendingClient.sampleFor(LocalDate.parse("2026-11-30"))).isEqualTo(LocalFakeTrendingClient.EVEN);
        assertThat(LocalFakeTrendingClient.sampleFor(LocalDate.parse("2026-12-01"))).isEqualTo(LocalFakeTrendingClient.ODD);
    }

    @Test
    void 두_샘플_모두_수집_성공_조건을_만족하고_일부_레포가_다르다() {
        LocalFakeTrendingClient fake = new LocalFakeTrendingClient(CLOCK);
        List<TrendingItem> odd = fake.fetchDaily(LocalDate.parse("2026-11-29"));
        List<TrendingItem> even = fake.fetchDaily(LocalDate.parse("2026-11-30"));

        assertThat(TrendingValidator.failureReason(odd)).isEmpty();
        assertThat(TrendingValidator.failureReason(even)).isEmpty();
        Set<String> oddNames = odd.stream().map(TrendingItem::fullName).collect(Collectors.toSet());
        Set<String> evenNames = even.stream().map(TrendingItem::fullName).collect(Collectors.toSet());
        assertThat(evenNames).isNotEqualTo(oddNames);
        assertThat(evenNames.stream().filter(n -> !oddNames.contains(n))).isNotEmpty();
        assertThat(oddNames.stream().filter(n -> !evenNames.contains(n))).isNotEmpty();
    }

    @Test
    void 날짜를_주지_않으면_Clock의_오늘로_고른다() {
        // CLOCK = 2026-11-29 KST(홀수)
        assertThat(new LocalFakeTrendingClient(CLOCK).fetchDaily())
                .isEqualTo(new LocalFakeTrendingClient(CLOCK).fetchDaily(LocalDate.parse("2026-11-29")));
    }
}
