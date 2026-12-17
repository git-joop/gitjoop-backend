package com.gitjoop.core.sample;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.core.view.ArchiveItemView;
import com.gitjoop.core.view.ArchiveListView;
import com.gitjoop.core.view.ArchiveMonthView;
import java.util.Comparator;
import org.junit.jupiter.api.Test;

class ArchiveSamplesTest {

    private final ArchiveSamples samples = new ArchiveSamples("https://gitjoop.test");

    @Test
    void list는_달이_둘_이상이고_새로_들어온_레포가_없는_날이_있다() {
        ArchiveListView list = samples.archive("list");

        assertThat(list.months()).extracting(ArchiveMonthView::label).containsExactly("2026년 11월", "2026년 10월");
        assertThat(list.months()).flatExtracting(ArchiveMonthView::items).containsExactlyElementsOf(list.items());
        assertThat(list.items())
                .isSortedAccordingTo(Comparator.comparing(ArchiveItemView::date).reversed());
        assertThat(list.items()).extracting(ArchiveItemView::hasNew).contains(true, false);
        assertThat(list.items())
                .allSatisfy(
                        i -> assertThat(i.hasNew()).isEqualTo(!i.countLabel().equals("새 레포 없음")));
        assertThat(list.items())
                .filteredOn(ArchiveItemView::latest)
                .containsExactly(list.items().getFirst());
    }

    @Test
    void empty는_달이_없다() {
        assertThat(samples.archive("empty").months()).isEmpty();
    }
}
