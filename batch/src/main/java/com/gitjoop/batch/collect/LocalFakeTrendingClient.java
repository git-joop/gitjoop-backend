package com.gitjoop.batch.collect;

import com.gitjoop.core.config.CoreConfiguration;
import com.gitjoop.core.trending.TrendingPeriod;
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

@Component
@Profile("local")
public class LocalFakeTrendingClient implements TrendingClient {

    static final String ODD = "local/collect/trending-odd.html";
    static final String EVEN = "local/collect/trending-even.html";
    static final String WEEKLY = "local/collect/trending-weekly.html";

    private final Clock clock;

    public LocalFakeTrendingClient(Clock clock) {
        this.clock = clock;
    }

    @Override
    public List<TrendingItem> fetchDaily() {
        return fetchDaily(LocalDate.ofInstant(clock.instant(), CoreConfiguration.ZONE));
    }

    @Override
    public List<TrendingItem> fetchDaily(LocalDate runDate) {
        return TrendingHtmlParser.parse(read(sampleFor(runDate)), TrendingPeriod.DAILY);
    }

    @Override
    public List<TrendingItem> fetchWeekly(LocalDate runDate) {
        return TrendingHtmlParser.parse(read(WEEKLY), TrendingPeriod.WEEKLY);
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
