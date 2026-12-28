package com.gitjoop.core.digest;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.core.digest.HomePreviews.RepoFacts;
import com.gitjoop.core.sample.DigestSamples;
import com.gitjoop.core.view.DigestView;
import com.gitjoop.core.view.HomePreviewView;
import com.gitjoop.core.view.HomeRepoView;
import com.gitjoop.core.view.RepoCardView;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/** BE-104 수용 기준: 첫 화면 값 조립 (02-architecture.md §6.3 "latest", DESIGN.md §11.4 "순위별 줍더지"). */
class HomePreviewsTest {

    private final DigestSamples samples = new DigestSamples("https://gitjoop.test");
    private final DigestView digest = samples.digestFull();

    private static List<HomeRepoView> all(HomePreviewView view) {
        return Stream.concat(view.board().stream(), view.more().stream()).toList();
    }

    private static HomeRepoView ranked(HomePreviewView view, int rank) {
        return all(view).stream().filter(r -> r.rank() == rank).findFirst().orElseThrow();
    }

    private static DigestView withNew(DigestView d, List<RepoCardView> newRepos) {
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

    @Test
    void 새_레포와_계속_있는_레포를_섞어_3위까지와_4위부터로_나눈다() {
        HomePreviewView view = HomePreviews.of(digest, digest.date(), Map.of());

        assertThat(view.board()).extracting(HomeRepoView::rank).containsExactly(1, 2, 3);
        assertThat(view.more()).extracting(HomeRepoView::rank).containsExactly(4, 5, 6, 7, 8, 9, 10);
        assertThat(view.board()).extracting(HomeRepoView::name).containsExactly("turbo-lint", "fast-db", "doc-gen");
        assertThat(view.dateLabel()).isEqualTo(digest.dateLabel());
        assertThat(view.pageUrl()).isEqualTo(digest.pageUrl());
    }

    @Test
    void 순위별_줍더지와_대체_글() {
        HomePreviewView view = HomePreviews.of(digest, digest.date(), Map.of());

        assertThat(all(view))
                .extracting(HomeRepoView::mole)
                .containsExactly(
                        "mole-09-cheering",
                        "mole-02-excited",
                        "mole-03-surprised",
                        "mole-01-basic",
                        "mole-08-relieved",
                        "mole-04-sleepy",
                        "mole-03-surprised",
                        "mole-02-excited",
                        "mole-01-basic",
                        "mole-08-relieved");
        assertThat(all(view))
                .extracting(HomeRepoView::moleAlt)
                .containsExactly("오늘의 1위", "", "", "", "", "", "", "", "", "");
        assertThat(all(view))
                .filteredOn(HomeRepoView::lead)
                .extracting(HomeRepoView::rank)
                .containsExactly(1);
    }

    @Test
    void 제목은_그날_hook이_먼저고_없으면_최근_hook_그것도_없으면_안내다() {
        HomePreviewView view = HomePreviews.of(
                digest,
                digest.date(),
                Map.of(
                        "acme/turbo-lint", new RepoFacts("C#", 12_345, -3, "예전 제목"),
                        "bigcorp/fast-db", new RepoFacts(" ", 10, 1, "**빠른** `db`"),
                        "solo/tiny-ui", new RepoFacts(null, 10, 1, "** `"),
                        "web/fast-router", new RepoFacts(null, 10, 1, "돌아온 레포의 예전 제목")));

        assertThat(ranked(view, 1)).satisfies(r -> {
            assertThat(r.title()).isEqualTo(digest.newRepos().getFirst().hook());
            assertThat(r.rankLabel()).isEqualTo("1위");
            assertThat(r.owner()).isEqualTo("acme");
            assertThat(r.name()).isEqualTo("turbo-lint");
            assertThat(r.githubUrl()).isEqualTo("https://github.com/acme/turbo-lint");
            assertThat(r.detailUrl()).isEqualTo("https://gitjoop.test/archive/2026-11-25#acme--turbo-lint");
            assertThat(r.language()).isEqualTo("C#");
            assertThat(r.languageTone()).isEqualTo("csharp");
            assertThat(r.totalStars()).isEqualTo("12.3k");
            assertThat(r.todayStars()).isEqualTo("-3");
        });
        assertThat(ranked(view, 2).title()).isEqualTo("빠른 db");
        assertThat(ranked(view, 2).language()).isNull();
        assertThat(ranked(view, 2).languageTone()).isNull();
        assertThat(ranked(view, 2).detailUrl())
                .isEqualTo(digest.stayRepos().getFirst().detailUrl());
        assertThat(ranked(view, 4).title()).as("기호뿐인 hook").isEqualTo("소개 글을 준비하지 못했어요");
        assertThat(ranked(view, 5).title()).isEqualTo("돌아온 레포의 예전 제목");
        assertThat(ranked(view, 8).title()).as("수집 값도 없음").isEqualTo("소개 글을 준비하지 못했어요");
        assertThat(ranked(view, 8).totalStars()).isNull();
        assertThat(ranked(view, 8).todayStars()).isNull();
    }

    @Test
    void 소개_글은_전체_소개인_새_레포_중_순위가_가장_높은_것이다() {
        RepoCardView full = digest.newRepos().getFirst();
        List<RepoCardView> withoutFull = digest.newRepos().subList(1, 4);

        HomePreviewView first = HomePreviews.of(digest, digest.date(), Map.of());
        assertThat(Objects.requireNonNull(first.sample()).card()).isEqualTo(full);
        assertThat(first.sample().repo()).isEqualTo(ranked(first, 1));

        assertThat(HomePreviews.of(withNew(digest, withoutFull), digest.date(), Map.of())
                        .sample())
                .isNull();
    }

    /** BE-142: 날짜는 여는 날이 아니라 기준 날짜다. */
    @Test
    void 소개_글의_주운_날_문구는_기준_날짜로_만든다() {
        for (int daysAfter : List.of(0, 40)) {
            HomePreviewView view = HomePreviews.of(digest, digest.date().plusDays(daysAfter), Map.of());
            assertThat(Objects.requireNonNull(view.sample()).pickedNote()).isEqualTo("11월 25일 아침에 주운 저장소예요.");
        }
    }
}
