package com.gitjoop.batch.collect;

import com.gitjoop.core.trending.TrendingPeriod;
import java.io.IOException;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.springframework.context.annotation.Conditional;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile("!local")
@Conditional(FixedTrendingCondition.Not.class)
public class JsoupTrendingClient implements TrendingClient {

    public static final String DAILY_URL = "https://github.com/trending?since=daily";
    public static final String WEEKLY_URL = "https://github.com/trending?since=weekly";
    static final Duration TIMEOUT = Duration.ofSeconds(30);
    private static final String USER_AGENT = "Mozilla/5.0 (compatible; gitjoop-batch)";

    private final String dailyUrl;
    private final String weeklyUrl;

    public JsoupTrendingClient() {
        this(DAILY_URL, WEEKLY_URL);
    }

    JsoupTrendingClient(String dailyUrl, String weeklyUrl) {
        this.dailyUrl = dailyUrl;
        this.weeklyUrl = weeklyUrl;
    }

    @Override
    public List<TrendingItem> fetchDaily() {
        return fetch(dailyUrl, TrendingPeriod.DAILY);
    }

    @Override
    public List<TrendingItem> fetchWeekly(LocalDate runDate) {
        return fetch(weeklyUrl, TrendingPeriod.WEEKLY);
    }

    private static List<TrendingItem> fetch(String url, TrendingPeriod period) {
        Document document;
        try {
            document = Jsoup.connect(url)
                    .userAgent(USER_AGENT)
                    .header("Accept-Language", "en-US,en;q=0.9")
                    .timeout((int) TIMEOUT.toMillis())
                    .followRedirects(true)
                    .get();
        } catch (IOException | RuntimeException e) {
            throw new TrendingFetchException("Trending 요청 실패: " + e.getMessage(), e);
        }
        return TrendingHtmlParser.parse(document, period);
    }
}
