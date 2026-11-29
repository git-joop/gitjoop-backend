package com.gitjoop.batch.collect;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;

/**
 * GitHub Trending 페이지 HTML → {@link TrendingItem} 목록 (planning/03 §4.1).
 * 페이지에서 읽지 못한 값은 null로 두고 버리지 않는다. 성공 판단은 {@link TrendingValidator}가 한다.
 * 순위는 페이지에 숫자로 나오지 않으므로 목록 안의 위치(1부터)다.
 */
public final class TrendingHtmlParser {

    private static final Pattern FULL_NAME = Pattern.compile("^/?([A-Za-z0-9_.-]+)/([A-Za-z0-9_.-]+)/?$");
    private static final Pattern NUMBER = Pattern.compile("^[\\d,]+$");
    private static final Pattern TODAY_STARS = Pattern.compile("([\\d,]+)\\s+stars?\\s+today");

    private TrendingHtmlParser() {}

    public static List<TrendingItem> parse(String html) {
        return parse(Jsoup.parse(html));
    }

    public static List<TrendingItem> parse(Document document) {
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
                    todayStars(row.selectFirst("span.float-sm-right"))));
        }
        return items;
    }

    private static String fullName(Element row) {
        Element link = row.selectFirst("h2 a[href]");
        if (link == null) {
            return null;
        }
        Matcher m = FULL_NAME.matcher(link.attr("href").trim());
        return m.matches() ? m.group(1) + "/" + m.group(2) : null;
    }

    private static String textOrNull(Element element) {
        if (element == null) {
            return null;
        }
        String text = element.text().trim();
        return text.isEmpty() ? null : text;
    }

    private static Integer number(Element element) {
        String text = textOrNull(element);
        if (text == null || !NUMBER.matcher(text).matches()) {
            return null;
        }
        return toInt(text);
    }

    private static Integer todayStars(Element element) {
        String text = textOrNull(element);
        if (text == null) {
            return null;
        }
        Matcher m = TODAY_STARS.matcher(text);
        return m.find() ? toInt(m.group(1)) : null;
    }

    private static Integer toInt(String digits) {
        try {
            return Integer.parseInt(digits.replace(",", ""));
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
