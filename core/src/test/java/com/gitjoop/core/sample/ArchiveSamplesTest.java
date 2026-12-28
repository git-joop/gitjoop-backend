package com.gitjoop.core.sample;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.core.view.ArchiveItemView;
import com.gitjoop.core.view.ArchiveListView;
import com.gitjoop.core.view.ArchiveMonthLinkView;
import com.gitjoop.core.view.ArchiveMonthView;
import java.util.Comparator;
import java.util.List;
import org.junit.jupiter.api.Test;

class ArchiveSamplesTest {

    private final ArchiveSamples samples = new ArchiveSamples("https://gitjoop.test");

    @Test
    void list는_달이_둘_이상이고_새로_들어온_레포가_없는_날이_있다() {
        ArchiveListView list = samples.archive("list");

        assertThat(list.months()).extracting(ArchiveMonthView::label).containsExactly("2026년 11월", "2026년 10월");
        List<ArchiveItemView> days =
                list.months().stream().flatMap(month -> month.items().stream()).toList();
        assertThat(days)
                .isSortedAccordingTo(Comparator.comparing(ArchiveItemView::date).reversed());
        assertThat(days).extracting(ArchiveItemView::hasNew).contains(true, false);
        assertThat(days)
                .allSatisfy(
                        i -> assertThat(i.hasNew()).isEqualTo(!i.countLabel().equals("새 저장소 없음")));
        assertThat(days).filteredOn(ArchiveItemView::latest).containsExactly(days.getFirst());
    }

    @Test
    void empty는_달이_없다() {
        assertThat(samples.archive("empty").months()).isEmpty();
    }

    /** BE-142 */
    @Test
    void many_months는_달이_3개_이상인_처음_화면이다() {
        ArchiveListView list = samples.archive("many-months");

        assertThat(list.months()).extracting(ArchiveMonthView::label).containsExactly("2026년 11월", "2026년 10월");
        assertThat(list.selectedMonth()).isNull();
        assertThat(list.olderMonth()).isEqualTo(new ArchiveMonthLinkView("2026년 9월", "/archive/dates?month=2026-09"));
        assertThat(list.newerMonth()).isNull();
    }

    /** BE-142 */
    @Test
    void month는_달을_고른_화면이고_두_링크가_있고_가장_최근_날이_없다() {
        ArchiveListView list = samples.archive("month");

        assertThat(list.months()).extracting(ArchiveMonthView::label).containsExactly("2026년 10월");
        assertThat(list.selectedMonth()).isEqualTo("2026년 10월");
        assertThat(list.olderMonth()).isEqualTo(new ArchiveMonthLinkView("2026년 9월", "/archive/dates?month=2026-09"));
        assertThat(list.newerMonth()).isEqualTo(new ArchiveMonthLinkView("2026년 11월", "/archive/dates?month=2026-11"));
        assertThat(list.months().getFirst().items()).noneMatch(ArchiveItemView::latest);
    }
}
