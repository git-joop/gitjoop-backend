package com.gitjoop.core.view;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.core.digest.HomePreviews;
import com.gitjoop.core.sample.DigestSamples;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * 첫 화면은 그날 탑10을 순위순으로 1~3위와 나머지로 나눠 담는다 (02-architecture.md §6.3). 06 §6-2: FE-038 전에는 새로 들어온 레포 카드를
 * 최대 3개 담는 top3를 봤다.
 */
class HomePreviewViewTest {

    final DigestSamples samples = new DigestSamples("https://gitjoop.test");

    @Test
    void 레포를_순위순으로_판과_나머지로_나누고_날짜_제목과_주소는_digest_그대로다() {
        DigestView digest = samples.digestFull();

        HomePreviewView latest = home(digest);

        assertThat(latest.board()).extracting(HomeRepoView::rank).containsExactly(1, 2, 3);
        assertThat(latest.more()).extracting(HomeRepoView::rank).containsExactly(4, 5, 6, 7, 8, 9, 10);
        assertThat(latest.dateLabel()).isEqualTo(digest.dateLabel());
        assertThat(latest.pageUrl()).isEqualTo(digest.pageUrl());
    }

    @Test
    void 한_줄_카드여도_순위만_보고_담는다() {
        assertThat(ranks(home(samples.digestSmall()))).containsExactly(1, 2, 3, 4, 5, 6, 7, 8, 9, 10);
    }

    @Test
    void 새로_들어온_레포가_2개인_날은_2개와_계속_있는_레포를_담는다() {
        DigestView full = samples.digestFull();
        DigestView digest = withNew(full, full.newRepos().subList(0, 2));

        assertThat(ranks(home(digest))).hasSize(2 + full.stayRepos().size()).contains(1, 3);
    }

    @Test
    void 카드_순서가_섞여_있어도_순위순이다() {
        DigestView full = samples.digestFull();
        List<RepoCardView> shuffled = new ArrayList<>(full.newRepos());
        Collections.reverse(shuffled);

        assertThat(ranks(home(withNew(full, shuffled)))).containsExactly(1, 2, 3, 4, 5, 6, 7, 8, 9, 10);
    }

    @Test
    void 계속_있는_레포만_있는_날도_레포를_담고_소개_글은_없다() {
        HomePreviewView latest = home(samples.digest("empty-handed"));

        assertThat(ranks(latest)).containsExactly(1, 2, 3, 4, 5, 6, 7, 8, 9, 10);
        assertThat(latest.sample()).isNull();
    }

    static List<Integer> ranks(HomePreviewView view) {
        return Stream.concat(view.board().stream(), view.more().stream())
                .map(HomeRepoView::rank)
                .toList();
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
