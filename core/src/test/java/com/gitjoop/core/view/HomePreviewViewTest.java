package com.gitjoop.core.view;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.core.sample.DigestSamples;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;

/** BE-046 수용 기준: 첫 화면 메일 미리보기는 그날 1~3위 카드만 순위순으로 담는다 (02-architecture.md §6.3). */
class HomePreviewViewTest {

    final DigestSamples samples = new DigestSamples("https://gitjoop.test");

    @Test
    void 그날_1_2_3위_카드를_순위순으로_담고_날짜_제목과_주소는_digest_그대로다() {
        DigestView digest = samples.digestFull();

        HomePreviewView latest = HomePreviewView.from(digest);

        assertThat(latest.top3())
                .containsExactly(
                        digest.top10().get(0),
                        digest.top10().get(1),
                        digest.top10().get(2));
        assertThat(latest.top3()).extracting(RepoCardView::rank).containsExactly(1, 2, 3);
        assertThat(latest.dateLabel()).isEqualTo(digest.dateLabel());
        assertThat(latest.pageUrl()).isEqualTo(digest.pageUrl());
    }

    @Test
    void 한_줄_카드여도_순위만_보고_담는다() {
        DigestView digest = samples.digestSmall();

        assertThat(HomePreviewView.from(digest).top3())
                .containsExactly(
                        digest.top10().get(0),
                        digest.top10().get(1),
                        digest.top10().get(2));
    }

    @Test
    void 소개_행이_2개인_날은_2개만_담는다() {
        DigestView digest =
                withTop10(samples.digestFull(), samples.digestFull().top10().subList(0, 2));

        assertThat(HomePreviewView.from(digest).top3())
                .extracting(RepoCardView::rank)
                .containsExactly(1, 2);
    }

    @Test
    void 카드_순서가_섞여_있어도_순위순이고_4위_이하는_들어가지_않는다() {
        DigestView full = samples.digestFull();
        List<RepoCardView> shuffled = new ArrayList<>(full.top10());
        Collections.reverse(shuffled);

        HomePreviewView latest = HomePreviewView.from(withTop10(full, shuffled));

        assertThat(latest.top3()).extracting(RepoCardView::rank).containsExactly(1, 2, 3);
        assertThat(latest.top3()).allSatisfy(card -> assertThat(card.rank()).isLessThanOrEqualTo(3));
    }

    @Test
    void 카드가_없는_날은_빈_목록이다() {
        DigestView digest = withTop10(samples.digestFull(), List.of());

        assertThat(HomePreviewView.from(digest).top3()).isEmpty();
    }

    static DigestView withTop10(DigestView d, List<RepoCardView> top10) {
        return new DigestView(
                d.date(),
                d.dateLabel(),
                d.shortDateLabel(),
                d.preview(),
                d.subject(),
                d.preheader(),
                top10.size(),
                top10,
                d.archiveUrl(),
                d.pageUrl());
    }
}
