package com.gitjoop.core.sample;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.core.view.ArchiveItemView;
import com.gitjoop.core.view.ArchiveListView;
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
}
