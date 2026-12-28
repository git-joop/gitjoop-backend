package com.gitjoop.core.sample;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.gitjoop.core.view.HomePreviewView;
import com.gitjoop.core.view.HomeRepoView;
import com.gitjoop.core.view.RepoCardView;
import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/** BE-104 수용 기준: W1 시나리오 {@code latest}·{@code older}·{@code no-sample}·{@code none} (02-architecture.md §6.3 표). */
class HomeSamplesTest {

    private static final String NO_HOOK = "소개 글을 준비하지 못했어요";

    private final HomeSamples homes = new HomeSamples("https://gitjoop.test");
    private final DigestSamples digests = new DigestSamples("https://gitjoop.test");

    private HomePreviewView home(String scenario) {
        return Objects.requireNonNull(homes.home(scenario));
    }

    private static List<HomeRepoView> all(HomePreviewView view) {
        return Stream.concat(view.board().stream(), view.more().stream()).toList();
    }

    @Test
    void latest는_오늘_주운_레포_10개이고_제목_없음과_언어_없음과_표에_없는_언어가_있다() {
        HomePreviewView latest = home("latest");

        assertThat(latest.boardTitle()).isEqualTo("오늘 주운 저장소");
        assertThat(latest.board()).extracting(HomeRepoView::rank).containsExactly(1, 2, 3);
        assertThat(latest.more()).extracting(HomeRepoView::rank).containsExactly(4, 5, 6, 7, 8, 9, 10);
        List<Integer> stayRanks = digests.digestFull().stayRepos().stream()
                .map(line -> line.rank())
                .toList();
        List<HomeRepoView> stays =
                all(latest).stream().filter(r -> stayRanks.contains(r.rank())).toList();
        assertThat(stays).filteredOn(r -> r.title().equals(NO_HOOK)).hasSize(1);
        assertThat(stays)
                .filteredOn(r -> r.language() == null)
                .hasSize(1)
                .allSatisfy(r -> assertThat(r.languageTone()).isNull());
        assertThat(stays)
                .filteredOn(r -> "other".equals(r.languageTone()))
                .hasSize(1)
                .allSatisfy(r -> assertThat(r.language()).isEqualTo("Elixir"));
        assertThat(Objects.requireNonNull(latest.sample()).repo())
                .isEqualTo(latest.board().getFirst());
    }

    @Test
    void 카드의_스타_표기와_첫_화면의_스타_표기가_같다() {
        for (String scenario : List.of("latest", "older", "no-sample")) {
            List<HomeRepoView> repos = all(home(scenario));
            for (RepoCardView card :
                    Objects.requireNonNull(digests.home(scenario)).newRepos()) {
                assertThat(repos)
                        .filteredOn(r -> r.rank() == card.rank())
                        .singleElement()
                        .satisfies(r -> {
                            assertThat(r.totalStars()).isEqualTo(card.totalStars());
                            assertThat(r.todayStars()).isEqualTo(card.todayStars());
                        });
            }
        }
    }

    @Test
    void older는_small_날이고_지난_날짜라_최근에_주운_레포다() {
        HomePreviewView older = home("older");

        assertThat(older.boardTitle()).isEqualTo("최근에 주운 저장소");
        assertThat(all(older)).hasSize(10);
    }

    @Test
    void no_sample은_레포_10개가_있고_sample만_null이다() {
        HomePreviewView noSample = home("no-sample");

        assertThat(noSample.sample()).isNull();
        assertThat(all(noSample)).hasSize(10);
    }

    @Test
    void none은_null이고_모르는_시나리오는_예외다() {
        assertThat(homes.home("none")).isNull();
        assertThatThrownBy(() -> homes.home("nope")).isInstanceOf(SampleCommon.UnknownScenarioException.class);
    }

    /** BE-142 */
    @Test
    void sample이_있는_시나리오에는_주운_날_문구가_있다() {
        for (String scenario : List.of("latest", "older")) {
            assertThat(Objects.requireNonNull(home(scenario).sample()).pickedNote())
                    .as(scenario)
                    .isEqualTo("11월 25일 아침에 주운 저장소예요.");
        }
    }
}
