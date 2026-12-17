package com.gitjoop.core.view;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.core.digest.HomePreviews;
import com.gitjoop.core.sample.DigestSamples;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * BE-046·BE-081 수용 기준: 첫 화면 메일 미리보기는 그날 새로 들어온 레포 카드를 순위순으로 최대 3개 담는다 (02-architecture.md §6.3). 06 §6-2:
 * BE-081 전에는 그날 1~3위 카드였다.
 */
class HomePreviewViewTest {

    final DigestSamples samples = new DigestSamples("https://gitjoop.test");

    @Test
    void 새로_들어온_레포_카드를_순위순으로_3개까지_담고_날짜_제목과_주소는_digest_그대로다() {
        DigestView digest = samples.digestFull();

        HomePreviewView latest = home(digest);

        assertThat(latest.top3())
                .containsExactly(
                        digest.newRepos().get(0),
                        digest.newRepos().get(1),
                        digest.newRepos().get(2));
        assertThat(latest.top3()).extracting(RepoCardView::rank).containsExactly(1, 3, 5);
        assertThat(latest.dateLabel()).isEqualTo(digest.dateLabel());
        assertThat(latest.pageUrl()).isEqualTo(digest.pageUrl());
    }

    @Test
    void 한_줄_카드여도_순위만_보고_담는다() {
        DigestView digest = samples.digestSmall();

        assertThat(home(digest).top3())
                .containsExactly(
                        digest.newRepos().get(0),
                        digest.newRepos().get(1),
                        digest.newRepos().get(2));
    }

    @Test
    void 새로_들어온_레포가_2개인_날은_2개만_담는다() {
        DigestView digest =
                withNew(samples.digestFull(), samples.digestFull().newRepos().subList(0, 2));

        assertThat(home(digest).top3()).extracting(RepoCardView::rank).containsExactly(1, 3);
    }

    @Test
    void 카드_순서가_섞여_있어도_순위순이다() {
        DigestView full = samples.digestFull();
        List<RepoCardView> shuffled = new ArrayList<>(full.newRepos());
        Collections.reverse(shuffled);

        HomePreviewView latest = home(withNew(full, shuffled));

        assertThat(latest.top3()).extracting(RepoCardView::rank).containsExactly(1, 3, 5);
    }

    @Test
    void 계속_있는_레포만_있는_날은_빈_목록이다() {
        assertThat(home(samples.digest("empty-handed")).top3()).isEmpty();
    }

    static HomePreviewView home(DigestView digest) {
        return HomePreviews.of(digest, digest.date(), Map.of());
    }

    static DigestView withNew(DigestView d, List<RepoCardView> newRepos) {
        return new DigestView(
                d.date(),
                d.dateLabel(),
                d.shortDateLabel(),
                d.preview(),
                d.subject(),
                d.preheader(),
                newRepos.size(),
                d.countLabel(),
                newRepos,
                d.stayRepos(),
                d.emptyHandedFace(),
                d.archiveUrl(),
                d.pageUrl());
    }
}
