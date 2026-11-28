package com.gitjoop.core.view.sample;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.gitjoop.core.view.AlertType;
import com.gitjoop.core.view.BadgeView;
import com.gitjoop.core.view.CardKind;
import com.gitjoop.core.view.DigestView;
import com.gitjoop.core.view.RepoCardView;
import com.gitjoop.core.view.SubscribeError;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/** 05-tickets.md §3.1 가짜 데이터 시나리오가 표의 조건을 지키는지. */
class SampleViewsTest {

    private final SampleViews samples = new SampleViews("https://gitjoop.test");

    @Test
    void full은_4개_섹션과_카드_4종이_모두_있다() {
        DigestView d = samples.digest("full");

        assertThat(d.top10()).isNotEmpty();
        assertThat(d.newRepos()).isNotEmpty();
        assertThat(d.unanalyzed()).isNotEmpty();
        assertThat(d.staying()).isNotEmpty();
        assertThat(allCards(d).map(RepoCardView::kind)).contains(CardKind.values());
        assertThat(d.preview()).isFalse();
    }

    @Test
    void full에는_탑10_신규_배지_카드_reason_없는_카드_탑10_안_새_레포_한_줄이_있다() {
        DigestView d = samples.digestFull();

        assertThat(d.top10()).anySatisfy(c -> assertThat(c.badges()).extracting(BadgeView::code)
                .containsExactly("TOP10", "NEW"));
        assertThat(allCards(d).filter(c -> c.kind() == CardKind.FULL)).anySatisfy(c -> {
            assertThat(c.reason()).isNull();
            assertThat(c.evidenceText()).isNull();
        });
        assertThat(d.top10()).anySatisfy(c -> {
            assertThat(c.kind()).isEqualTo(CardKind.SHORT);
            assertThat(c.badges()).extracting(BadgeView::code).contains("TOP10").containsAnyOf("NEW", "REENTRY");
        });
    }

    @Test
    void 개수와_문구가_목록과_맞다() {
        DigestView d = samples.digestFull();

        assertThat(d.top10Count()).isEqualTo(d.top10().size());
        assertThat(d.newCount()).isEqualTo(d.newRepos().size() + d.unanalyzed().size());
        assertThat(d.stayingCount()).isEqualTo(d.staying().size());
        assertThat(d.totalCount()).isEqualTo(d.top10Count() + d.newCount() + d.stayingCount());
        assertThat(d.subject()).isEqualTo("[깃줍] 11/25 오늘 주운 레포 " + d.totalCount() + "개");
        assertThat(d.preheader()).isEqualTo(d.top10().getFirst().hook());
        assertThat(d.countSummary()).isEqualTo("탑10 4 · 새로 등장 4 · 계속 머무는 2");
        assertThat(d.pageUrl()).isEqualTo("https://gitjoop.test/archive/2026-11-25");
        assertThat(d.top10().getFirst().detailUrl())
                .isEqualTo("https://gitjoop.test/archive/2026-11-25#" + d.top10().getFirst().anchorId());
    }

    @Test
    void 목록은_순위순이다() {
        DigestView d = samples.digestFull();
        for (List<RepoCardView> list : List.of(d.top10(), d.newRepos(), d.unanalyzed(), d.staying())) {
            assertThat(list).extracting(RepoCardView::rank).isSorted();
        }
    }

    @Test
    void preview는_full과_같고_preview만_참이다() {
        DigestView full = samples.digestFull();
        DigestView preview = samples.digest("preview");

        assertThat(preview.preview()).isTrue();
        assertThat(preview).usingRecursiveComparison().ignoringFields("preview").isEqualTo(full);
    }

    @Test
    void small은_새로_등장과_계속_머무는_섹션이_비어_있다() {
        DigestView d = samples.digest("small");

        assertThat(d.newRepos()).isEmpty();
        assertThat(d.unanalyzed()).isEmpty();
        assertThat(d.staying()).isEmpty();
        assertThat(d.countSummary()).isEqualTo("탑10 " + d.top10().size());
    }

    @Test
    void 나머지_시나리오() {
        assertThat(samples.home("latest")).isEqualTo(samples.digestFull());
        assertThat(samples.home("none")).isNull();
        assertThat(samples.archive("list").items()).hasSize(5);
        assertThat(samples.archive("empty").items()).isEmpty();
        assertThat(samples.repo("with-intro").latestIntro().kind()).isEqualTo(CardKind.FULL);
        assertThat(samples.repo("no-intro").latestIntro()).isNull();
        assertThat(samples.repo("no-intro").history()).isNotEmpty();
        assertThat(samples.formErrors("blank")).isEmpty();
        assertThat(samples.formErrors("invalid-email")).containsExactly(SubscribeError.INVALID_EMAIL);
        assertThat(samples.formErrors("consent-required")).containsExactly(SubscribeError.CONSENT_REQUIRED);
        for (AlertType type : AlertType.values()) {
            assertThat(samples.alert(SampleViews.scenarioName(type)).type()).isEqualTo(type);
        }
    }

    @Test
    void 없는_시나리오는_예외() {
        assertThatThrownBy(() -> samples.digest("nope")).isInstanceOf(SampleViews.UnknownScenarioException.class);
    }

    private static Stream<RepoCardView> allCards(DigestView d) {
        return Stream.of(d.top10(), d.newRepos(), d.unanalyzed(), d.staying()).flatMap(List::stream);
    }
}
