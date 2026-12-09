package com.gitjoop.batch.collect;

import java.io.IOException;
import java.time.Duration;
import java.util.List;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile("!local")
public class JsoupTrendingClient implements TrendingClient {

    public static final String DAILY_URL = "https://github.com/trending?since=daily";
    static final Duration TIMEOUT = Duration.ofSeconds(30);
    private static final String USER_AGENT = "Mozilla/5.0 (compatible; gitjoop-batch)";

    private final String url;

    public JsoupTrendingClient() {
        this(DAILY_URL);
    }

    JsoupTrendingClient(String url) {
        this.url = url;
    }

    @Override
    public List<TrendingItem> fetchDaily() {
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
        return TrendingHtmlParser.parse(document);
    }
}
