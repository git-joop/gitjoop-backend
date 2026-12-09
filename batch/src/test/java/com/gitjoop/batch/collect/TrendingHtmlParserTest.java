package com.gitjoop.batch.collect;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

/** 저장해 둔 실제 Trending HTML로 파서를 확인한다 (01-backend-setup.md §4.1, §7). */
class TrendingHtmlParserTest {

    @Test
    void 실제_Trending_HTML에서_목록_전체를_읽는다() {
        List<TrendingItem> items = TrendingHtmlParser.parse(TrendingSamples.read(TrendingSamples.DAILY));

        assertThat(items).hasSize(16);
        assertThat(items)
                .extracting(TrendingItem::rank)
                .containsExactly(1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16);
        assertThat(items).allSatisfy(item -> {
            assertThat(item.fullName()).matches("[^/\\s]+/[^/\\s]+");
            assertThat(item.description()).isNotBlank();
            assertThat(item.language()).isNotBlank();
            assertThat(item.totalStars()).isPositive();
            assertThat(item.todayStars()).isPositive();
        });
        assertThat(items.getFirst())
                .isEqualTo(new TrendingItem(
                        1,
                        "elementalsouls/Claude-BugHunter",
                        "A Claude Code skill bundle for bug hunting and external red-team work - 85 skills, 16 slash commands, "
                                + "681 disclosed-report patterns curated across 24 core vulnerability classes, "
                                + "plus enterprise identity + infrastructure attack matrices.",
                        "Python",
                        27_134,
                        1_372));
        assertThat(items.get(1).fullName()).isEqualTo("obra/superpowers");
        assertThat(items.getLast().fullName()).isEqualTo("zhouxiaoka/autoclip");
    }

    @Test
    void 레포가_9개인_HTML은_9개만_읽는다() {
        assertThat(TrendingHtmlParser.parse(TrendingSamples.read(TrendingSamples.NINE_REPOS)))
                .hasSize(9);
    }

    @Test
    void 스타_수가_빈_항목은_null로_읽는다() {
        List<TrendingItem> items = TrendingHtmlParser.parse(TrendingSamples.read(TrendingSamples.BLANK_STARS));

        assertThat(items).hasSize(16);
        assertThat(items.get(4).totalStars()).isNull();
        assertThat(items.get(4).fullName()).isEqualTo("cursor/plugins");
        assertThat(items.get(4).todayStars()).isNotNull();
    }

    @Test
    void 설명과_언어가_없는_레포는_null이다() {
        String html = """
                <article class="Box-row">
                  <h2 class="h3 lh-condensed"><a href="/owner/name">owner / name</a></h2>
                  <div class="f6 color-fg-muted mt-2">
                    <a href="/owner/name/stargazers">1,234</a>
                    <span class="d-inline-block float-sm-right">56 stars today</span>
                  </div>
                </article>""";

        assertThat(TrendingHtmlParser.parse(html))
                .containsExactly(new TrendingItem(1, "owner/name", null, null, 1_234, 56));
    }

    @Test
    void 구조가_바뀐_페이지는_빈_목록이다() {
        assertThat(TrendingHtmlParser.parse("<html><body><div class=\"repo\">x</div></body></html>"))
                .isEmpty();
    }
}
