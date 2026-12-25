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
    void epochDay가_홀수면_odd_짝수면_even_샘플이다() {
        // 2026-11-29 = epochDay 20786(짝수)
        assertThat(LocalFakeTrendingClient.sampleFor(LocalDate.parse("2026-11-29")))
                .isEqualTo(LocalFakeTrendingClient.EVEN);
        assertThat(LocalFakeTrendingClient.sampleFor(LocalDate.parse("2026-11-30")))
                .isEqualTo(LocalFakeTrendingClient.ODD);
        assertThat(LocalFakeTrendingClient.sampleFor(LocalDate.parse("2026-12-01")))
                .isEqualTo(LocalFakeTrendingClient.EVEN);
    }

    @Test
    void 달이_바뀌어도_연속한_두_날짜는_다른_샘플이다() {
        // 31일 → 1일처럼 일(day)이 홀수로 이어지는 경우 (BE-015)
        assertThat(LocalFakeTrendingClient.sampleFor(LocalDate.parse("2026-01-31")))
                .isNotEqualTo(LocalFakeTrendingClient.sampleFor(LocalDate.parse("2026-02-01")));
        assertThat(LocalFakeTrendingClient.sampleFor(LocalDate.parse("2026-12-31")))
                .isNotEqualTo(LocalFakeTrendingClient.sampleFor(LocalDate.parse("2027-01-01")));
        assertThat(LocalFakeTrendingClient.sampleFor(LocalDate.parse("2028-02-29")))
                .isNotEqualTo(LocalFakeTrendingClient.sampleFor(LocalDate.parse("2028-03-01")));
        // 1970년 이전(음수 epochDay)을 포함해 연속한 어느 두 날짜도 같은 샘플이 아니다
        LocalDate start = LocalDate.parse("1969-12-01");
        for (LocalDate d = start; d.isBefore(start.plusYears(70)); d = d.plusDays(1)) {
            assertThat(LocalFakeTrendingClient.sampleFor(d))
                    .as(d.toString())
                    .isNotEqualTo(LocalFakeTrendingClient.sampleFor(d.plusDays(1)));
        }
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
        // 두 샘플에 함께 있는 레포 중 순위(목록 위치)가 다른 것이 있어 순위 변화가 생긴다
        List<String> oddOrder = odd.stream().map(TrendingItem::fullName).toList();
        List<String> evenOrder = even.stream().map(TrendingItem::fullName).toList();
        assertThat(evenOrder.stream()
                        .filter(oddNames::contains)
                        .filter(n -> evenOrder.indexOf(n) != oddOrder.indexOf(n)))
                .isNotEmpty();
    }

    @Test
    void 날짜를_주지_않으면_Clock의_오늘로_고른다() {
        // CLOCK = 2026-11-29 KST
        assertThat(new LocalFakeTrendingClient(CLOCK).fetchDaily())
                .isEqualTo(new LocalFakeTrendingClient(CLOCK).fetchDaily(LocalDate.parse("2026-11-29")));
    }

    @Test
    void 주간_샘플은_수집_성공_조건을_만족하고_daily와_순서가_다르다() {
        LocalFakeTrendingClient fake = new LocalFakeTrendingClient(CLOCK);
        List<TrendingItem> weekly = fake.fetchWeekly(LocalDate.parse("2026-11-29"));

        assertThat(TrendingValidator.failureReason(weekly)).isEmpty();
        assertThat(weekly.getFirst().fullName())
                .isNotEqualTo(fake.fetchDaily(LocalDate.parse("2026-11-29"))
                        .getFirst()
                        .fullName())
                .isNotEqualTo(fake.fetchDaily(LocalDate.parse("2026-11-30"))
                        .getFirst()
                        .fullName());
    }
}
