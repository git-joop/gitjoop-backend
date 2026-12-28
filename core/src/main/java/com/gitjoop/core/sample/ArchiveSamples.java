package com.gitjoop.core.sample;

import static com.gitjoop.core.sample.SampleCommon.DATE;
import static com.gitjoop.core.sample.SampleCommon.unknown;

import com.gitjoop.core.format.DisplayText;
import com.gitjoop.core.view.ArchiveItemView;
import com.gitjoop.core.view.ArchiveListView;
import com.gitjoop.core.view.ArchiveMonthLinkView;
import com.gitjoop.core.view.ArchiveMonthView;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;

public final class ArchiveSamples {

    public static final List<String> SCENARIOS = List.of("list", "empty", "many-months", "month");

    private static final LocalDate LAST_MONTH = LocalDate.of(2026, 10, 31);

    public ArchiveSamples(String baseUrl) {}

    public ArchiveListView archiveList() {
        return new ArchiveListView(List.of(november(), october()), null, null, null, "/archive");
    }

    public ArchiveListView archiveEmpty() {
        return new ArchiveListView(List.of(), null, null, null, "/archive");
    }

    private static ArchiveListView manyMonths() {
        return new ArchiveListView(
                List.of(november(), october()), null, monthLink(YearMonth.of(2026, 9)), null, "/archive");
    }

    private static ArchiveListView selectedMonth() {
        ArchiveMonthView october = october();
        return new ArchiveListView(
                List.of(october),
                october.label(),
                monthLink(YearMonth.of(2026, 9)),
                monthLink(YearMonth.of(2026, 11)),
                "/archive");
    }

    public ArchiveListView archive(String scenario) {
        return switch (scenario) {
            case "list" -> archiveList();
            case "empty" -> archiveEmpty();
            case "many-months" -> manyMonths();
            case "month" -> selectedMonth();
            default -> throw unknown("archive", scenario);
        };
    }

    private static ArchiveMonthView november() {
        return new ArchiveMonthView(
                "2026년 11월",
                List.of(
                        item(DATE, 4, "코드를 저장할 때마다 실수를 바로 짚어 줘요"),
                        item(DATE.minusDays(1), 0, "오늘 탑10은 모두 계속 있던 저장소예요"),
                        item(DATE.minusDays(2), 2, "AI가 브라우저를 대신 조종해 줘요")));
    }

    private static ArchiveMonthView october() {
        return new ArchiveMonthView(
                "2026년 10월",
                List.of(
                        item(LAST_MONTH, 1, "주말에도 꾸준한 데이터베이스"),
                        item(LAST_MONTH.minusDays(1), 3, "회의록을 AI가 대신 정리해 줘요")));
    }

    private static ArchiveMonthLinkView monthLink(YearMonth month) {
        return new ArchiveMonthLinkView(DisplayText.monthLabel(month), "/archive/dates?month=" + month);
    }

    private static ArchiveItemView item(LocalDate date, int newCount, String headline) {
        return new ArchiveItemView(
                date,
                DisplayText.dateLabel(date),
                "/archive/" + date,
                DisplayText.dayOfMonthLabel(date),
                DisplayText.weekdayLabel(date),
                date.equals(DATE),
                headline,
                DisplayText.archiveCountLabel(newCount),
                newCount > 0);
    }
}
