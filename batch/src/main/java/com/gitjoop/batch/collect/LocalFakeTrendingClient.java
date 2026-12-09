package com.gitjoop.batch.collect;

import com.gitjoop.core.config.CoreConfiguration;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import org.springframework.context.annotation.Profile;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

/**
 * {@code local} 전용 가짜 {@link TrendingClient} (05-tickets.md §3.2, 01-backend-setup.md §6.2).
 * GitHub Trending에 요청하지 않고 저장해 둔 실제 Trending HTML 샘플 2개 중 하나를 돌려준다.
 * 실행 날짜의 {@link LocalDate#toEpochDay()}가 홀수면 {@value #ODD}, 짝수면 {@value #EVEN}.
 * 연속한 두 날짜(31일 → 다음 날 1일 포함)는 항상 다른 샘플이다. 두 샘플은 일부 레포와 순서가 달라
 * 연속된 두 날짜로 실행하면 두 번째 날에 순위 변화가 생긴다.
 */
@Component
@Profile("local")
public class LocalFakeTrendingClient implements TrendingClient {

    static final String ODD = "local/collect/trending-odd.html";
    static final String EVEN = "local/collect/trending-even.html";

    private final Clock clock;

    public LocalFakeTrendingClient(Clock clock) {
        this.clock = clock;
    }

    /** 실행 날짜가 없으면 Clock의 오늘로 고른다. */
    @Override
    public List<TrendingItem> fetchDaily() {
        return fetchDaily(LocalDate.ofInstant(clock.instant(), CoreConfiguration.ZONE));
    }

    @Override
    public List<TrendingItem> fetchDaily(LocalDate runDate) {
        return TrendingHtmlParser.parse(read(sampleFor(runDate)));
    }

    static String sampleFor(LocalDate runDate) {
        return Math.floorMod(runDate.toEpochDay(), 2) == 1 ? ODD : EVEN;
    }

    private static String read(String path) {
        try (InputStream in = new ClassPathResource(path).getInputStream()) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException("local Trending 샘플을 읽지 못함: " + path, e);
        }
    }
}
