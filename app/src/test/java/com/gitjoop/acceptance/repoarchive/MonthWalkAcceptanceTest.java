package com.gitjoop.acceptance.repoarchive;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * TE-040 (F-011, DEC-58): 날짜별 소개(W8)에서 화면의 "이전 달"·"다음 달" 링크만 눌러 메일이 있는 모든 달을 오간다.
 *
 * <p>틀린 달이 처음 화면과 같고 {@code noindex}인 것은 {@code web/ArchiveAcceptanceTest}가, 메일 꼬리말의 {@code /archive/dates} 링크는
 * {@code mail/BurrowMailAcceptanceTest}가 본다.
 */
@DisplayName("F-011 날짜별 소개의 달 이동")
class MonthWalkAcceptanceTest extends RepoArchiveAcceptanceSupport {

    private static final String OLDER = "이전 달";
    private static final String NEWER = "다음 달";

    private static final List<LocalDate> DECEMBER =
            List.of(LocalDate.of(2026, 12, 31), LocalDate.of(2026, 12, 14), LocalDate.of(2026, 12, 1));
    private static final List<LocalDate> NOVEMBER = List.of(LocalDate.of(2026, 11, 30), LocalDate.of(2026, 11, 1));
    private static final List<LocalDate> SEPTEMBER = List.of(LocalDate.of(2026, 9, 30), LocalDate.of(2026, 9, 2));

    @Test
    @DisplayName("TE-040: 처음 화면에서 '이전 달'로 메일이 없는 10월을 건너뛰어 9월까지 갔다가 '다음 달'로 12월까지 돌아오고, 달을 고른 화면마다 모든 날이 정확히 한 번 나온다")
    void walksToTheOldestMonthAndBack() throws Exception {
        List<LocalDate> published = new ArrayList<>();
        for (List<LocalDate> month : List.of(DECEMBER, NOVEMBER, SEPTEMBER)) {
            for (LocalDate date : month) {
                publishDay(date, "walk/kept");
                published.add(date);
            }
        }
        data.failedSnapshot(LocalDate.of(2026, 10, 15), "HTTP 503");

        Page first = open("/archive/dates");
        assertThat(months(first)).as("처음 화면의 달").containsExactly("2026년 12월", "2026년 11월");
        assertThat(days(first)).as("처음 화면의 날").containsExactlyElementsOf(published.subList(0, 5));
        assertThat(monthLinks(first)).as("처음 화면의 달 이동").containsExactly("이전 달 2026년 9월");

        Page september = follow(first, OLDER);
        assertMonth(september, "2026년 9월", SEPTEMBER, "다음 달 2026년 11월");
        Page november = follow(september, NEWER);
        assertMonth(november, "2026년 11월", NOVEMBER, "이전 달 2026년 9월", "다음 달 2026년 12월");
        Page december = follow(november, NEWER);
        assertMonth(december, "2026년 12월", DECEMBER, "이전 달 2026년 11월");

        List<LocalDate> seen = new ArrayList<>();
        for (Page month : List.of(december, november, september)) {
            seen.addAll(days(month));
        }
        assertThat(seen).as("달 화면 전체에서 날마다 한 번").containsExactlyElementsOf(published);
        assertThat(days(follow(december, OLDER))).as("12월의 '이전 달'").containsExactlyElementsOf(NOVEMBER);
        assertThat(days(follow(november, OLDER))).as("11월의 '이전 달'").containsExactlyElementsOf(SEPTEMBER);
    }

    private static void assertMonth(Page page, String label, List<LocalDate> days, String... links) {
        assertThat(page.status()).as("%s 상태", label).isEqualTo(200);
        assertThat(months(page)).as("%s 화면의 달", label).containsExactly(label);
        assertThat(days(page)).as("%s 화면의 날", label).containsExactlyElementsOf(days);
        assertThat(monthLinks(page)).as("%s 화면의 달 이동", label).containsExactly(links);
    }

    private static List<String> months(Page page) {
        return page.doc().select("main .month__title").eachText();
    }

    private static List<LocalDate> days(Page page) {
        return page.doc().select("main .day-row a.day-row__date").eachAttr("href").stream()
                .map(href -> LocalDate.parse(href.substring("/archive/".length())))
                .toList();
    }

    private static List<String> monthLinks(Page page) {
        return page.doc().select("main nav[aria-label=달 이동] a").eachText();
    }

    private Page follow(Page page, String way) throws Exception {
        List<String> hrefs = page.doc()
                .select("main nav[aria-label=달 이동] a:contains(" + way + ")")
                .eachAttr("href");
        assertThat(hrefs).as("'%s' 링크", way).hasSize(1);
        return open(hrefs.getFirst());
    }
}
