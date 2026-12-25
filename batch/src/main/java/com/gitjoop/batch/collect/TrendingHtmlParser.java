package com.gitjoop.batch.collect;

import com.gitjoop.core.trending.TrendingPeriod;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jspecify.annotations.Nullable;

public final class TrendingHtmlParser {

    private static final Pattern FULL_NAME = Pattern.compile("^/?([A-Za-z0-9_.-]+)/([A-Za-z0-9_.-]+)/?$");
    private static final Pattern NUMBER = Pattern.compile("^[\\d,]+$");
    private static final Pattern TODAY_STARS = Pattern.compile("([\\d,]+)\\s+stars?\\s+today");
    private static final Pattern WEEK_STARS = Pattern.compile("([\\d,]+)\\s+stars?\\s+this\\s+week");

    private TrendingHtmlParser() {}

    public static List<TrendingItem> parse(String html, TrendingPeriod period) {
        return parse(Jsoup.parse(html), period);
    }

    static List<TrendingItem> parse(Document document, TrendingPeriod period) {
        Pattern periodStars = switch (period) {
            case DAILY -> TODAY_STARS;
            case WEEKLY -> WEEK_STARS;
        };
        List<TrendingItem> items = new ArrayList<>();
        int rank = 0;
        for (Element row : document.select("article.Box-row")) {
            rank++;
            items.add(new TrendingItem(
                    rank,
                    fullName(row),
                    textOrNull(row.selectFirst("p")),
                    textOrNull(row.selectFirst("[itemprop=programmingLanguage]")),
                    number(row.selectFirst("a[href$=/stargazers]")),
                    periodStars(row.selectFirst("span.float-sm-right"), periodStars)));
        }
        return items;
    }

    private static @Nullable String fullName(Element row) {
        Element link = row.selectFirst("h2 a[href]");
        if (link == null) {
            return null;
        }
        Matcher m = FULL_NAME.matcher(link.attr("href").trim());
        return m.matches() ? m.group(1) + "/" + m.group(2) : null;
    }

    private static @Nullable String textOrNull(@Nullable Element element) {
        if (element == null) {
            return null;
        }
        String text = element.text().trim();
        return text.isEmpty() ? null : text;
    }

    private static @Nullable Integer number(@Nullable Element element) {
        String text = textOrNull(element);
        if (text == null || !NUMBER.matcher(text).matches()) {
            return null;
        }
        return toInt(text);
    }

    private static @Nullable Integer periodStars(@Nullable Element element, Pattern pattern) {
        String text = textOrNull(element);
        if (text == null) {
            return null;
        }
        Matcher m = pattern.matcher(text);
        return m.find() ? toInt(m.group(1)) : null;
    }

    private static @Nullable Integer toInt(String digits) {
        try {
            return Integer.parseInt(digits.replace(",", ""));
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
