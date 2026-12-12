package com.gitjoop.core.sample;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.gitjoop.core.port.AlertType;
import com.gitjoop.core.view.CardKind;
import com.gitjoop.core.view.DetailSectionView;
import com.gitjoop.core.view.DetailView;
import com.gitjoop.core.view.DigestView;
import com.gitjoop.core.view.FlowStepView;
import com.gitjoop.core.view.InlineKind;
import com.gitjoop.core.view.InlineSpan;
import com.gitjoop.core.view.IntroLogView;
import com.gitjoop.core.view.MoleFace;
import com.gitjoop.core.view.RepoCardView;
import com.gitjoop.core.view.SubscribeError;
import java.util.List;
import org.junit.jupiter.api.Test;

/** 05-tickets.md §3.1 가짜 데이터 시나리오가 표의 조건을 지키는지. */
class SampleViewsTest {

    private final DigestSamples samples = new DigestSamples("https://gitjoop.test");
    private final ArchiveSamples archives = new ArchiveSamples("https://gitjoop.test");
    private final RepoPageSamples repoPages = new RepoPageSamples("https://gitjoop.test");
    private final FormSamples forms = new FormSamples();
    private final AlertSamples alerts = new AlertSamples();

    @Test
    void full은_1위부터_10위까지_전체_소개_9개와_짧은_소개_한_줄_1개다() {
        DigestView d = samples.digest("full");

        assertThat(d.top10()).extracting(RepoCardView::rank).containsExactly(1, 2, 3, 4, 5, 6, 7, 8, 9, 10);
        assertThat(d.top10()).filteredOn(c -> c.kind() == CardKind.FULL).hasSize(9);
        assertThat(d.top10())
                .filteredOn(c -> c.kind() == CardKind.SHORT)
                .singleElement()
                .satisfies(c -> {
                    assertThat(c.rank()).isBetween(2, 9); // 중간 순위
                    assertThat(c.hook()).isNull();
                    assertThat(c.reason()).isNull();
                });
        assertThat(d.preview()).isFalse();
    }

    @Test
    void full에는_reason_없는_카드와_순위_변화_없는_카드가_있다() {
        DigestView d = samples.digestFull();

        assertThat(d.top10())
                .filteredOn(c -> c.kind() == CardKind.FULL && c.reason() == null)
                .singleElement()
                .satisfies(c -> {
                    assertThat(c.evidenceText()).isNull();
                    assertThat(c.hook()).isNotNull();
                    assertThat(c.rankChange())
                            .as("reason 없는 카드와 순위 변화 없는 카드는 다른 카드")
                            .isNotNull();
                });
        assertThat(d.top10())
                .filteredOn(c -> c.rankChange() == null)
                .singleElement()
                .satisfies(c -> assertThat(c.trend()).isNull());
        assertThat(d.top10()).allSatisfy(c -> assertThat(c.trend() == null).isEqualTo(c.rankChange() == null));
    }

    @Test
    void 개수와_문구가_목록과_맞다() {
        DigestView d = samples.digestFull();

        assertThat(d.totalCount()).isEqualTo(d.top10().size()).isEqualTo(10);
        assertThat(d.subject()).isEqualTo("[깃줍] 11/25 오늘 주운 레포 10개");
        assertThat(d.preheader()).isEqualTo(d.top10().getFirst().hook());
        assertThat(d.pageUrl()).isEqualTo("https://gitjoop.test/archive/2026-11-25");
        assertThat(d.top10().getFirst().detailUrl())
                .isEqualTo("https://gitjoop.test/archive/2026-11-25#"
                        + d.top10().getFirst().anchorId());
    }

    /** full의 자세한 분석: 1위·2위는 새 형식, 3위는 이전 줄글, 나머지는 그대로 (BE-044). */
    @Test
    void full의_1위는_소제목_5개와_흐름_4단계_새_형식이다() {
        List<RepoCardView> cards = samples.digestFull().top10();
        RepoCardView first = cards.get(0);

        assertThat(first.detail()).isNull();
        DetailView view = first.detailView();
        assertThat(view).isNotNull();
        assertThat(view.sections())
                .extracting(DetailSectionView::heading)
                .containsExactly("어떤 프로젝트인가요", "어떻게 쓰나요", "무엇이 들어 있나요", "최근에 바뀐 점", "알아 둘 점");
        assertThat(view.sections()).extracting(DetailSectionView::number).containsExactly("1", "2", "3", "4", "5");
        assertThat(view.sections())
                .extracting(DetailSectionView::anchorId)
                .allSatisfy(id -> assertThat(id).startsWith(first.anchorId() + ":"));
        assertThat(view.sections())
                .filteredOn(s -> !s.flow().isEmpty())
                .singleElement()
                .satisfies(s -> {
                    assertThat(s.heading()).isIn("어떻게 쓰나요", "무엇이 들어 있나요");
                    assertThat(s.flow()).extracting(FlowStepView::number).containsExactly("1", "2", "3", "4");
                });
        List<InlineSpan> spans = view.sections().stream()
                .flatMap(s -> s.paragraphs().stream())
                .flatMap(p -> p.spans().stream())
                .toList();
        assertThat(spans).extracting(InlineSpan::kind).contains(InlineKind.BOLD, InlineKind.CODE);
        assertThat(spans)
                .filteredOn(sp -> sp.kind() == InlineKind.TEXT)
                .anySatisfy(sp -> assertThat(sp.text()).contains("<b>태그 글자</b>"));
    }

    @Test
    void full의_2위는_흐름_없는_소제목_2개_3위는_줄글이다() {
        List<RepoCardView> cards = samples.digestFull().top10();

        RepoCardView second = cards.get(1);
        assertThat(second.detail()).isNull();
        assertThat(second.detailView()).isNotNull();
        assertThat(second.detailView().sections())
                .hasSize(2)
                .allSatisfy(s -> assertThat(s.flow()).isEmpty());

        RepoCardView third = cards.get(2);
        assertThat(third.detailView()).isNull();
        assertThat(third.detail()).isNotBlank();
        assertThat(cards.subList(3, 10))
                .allSatisfy(c -> assertThat(c.detailView()).isNull());
    }

    @Test
    void 레포의_가장_최근_자세한_분석은_흐름_있는_새_형식이다() {
        RepoCardView latest = repoPages.repoPage("repo").latestDetail().card();

        assertThat(latest).isNotNull();
        assertThat(latest.detail()).isNull();
        assertThat(latest.detailView()).isNotNull();
        assertThat(latest.detailView().sections())
                .anySatisfy(s -> assertThat(s.flow()).isNotEmpty());
    }

    @Test
    void preview는_full과_같고_preview만_참이다() {
        DigestView full = samples.digestFull();
        DigestView preview = samples.digest("preview");

        assertThat(preview.preview()).isTrue();
        assertThat(preview).usingRecursiveComparison().ignoringFields("preview").isEqualTo(full);
    }

    @Test
    void small은_전체_소개_3개와_짧은_소개_7개다() {
        DigestView d = samples.digest("small");

        assertThat(d.top10()).extracting(RepoCardView::rank).containsExactly(1, 2, 3, 4, 5, 6, 7, 8, 9, 10);
        assertThat(d.top10()).filteredOn(c -> c.kind() == CardKind.FULL).hasSize(3);
        assertThat(d.top10())
                .filteredOn(c -> c.kind() == CardKind.SHORT)
                .hasSize(7)
                .allSatisfy(c -> assertThat(c.hook()).isNull());
        assertThat(d.totalCount()).isEqualTo(10);
    }

    /** full·small의 표정: 1위 HAPPY, 순위 변화 없는 8위 SURPRISED, 나머지 BASIC (BE-048). */
    @Test
    void full과_small의_표정은_1위_HAPPY_8위_SURPRISED_나머지_BASIC이다() {
        for (String scenario : List.of("full", "preview", "small")) {
            List<RepoCardView> cards = samples.digest(scenario).top10();
            assertThat(cards.get(7).rankChange()).isNull();
            assertThat(cards)
                    .as(scenario)
                    .extracting(RepoCardView::face)
                    .containsExactly(
                            MoleFace.HAPPY,
                            MoleFace.BASIC,
                            MoleFace.BASIC,
                            MoleFace.BASIC,
                            MoleFace.BASIC,
                            MoleFace.BASIC,
                            MoleFace.BASIC,
                            MoleFace.SURPRISED,
                            MoleFace.BASIC,
                            MoleFace.BASIC);
        }
    }

    /** first-day: 모든 카드의 직전 순위가 없고, 1위 HAPPY·나머지 BASIC (BE-048). */
    @Test
    void first_day는_모든_카드_순위_변화가_없고_1위만_HAPPY다() {
        DigestView d = samples.digest("first-day");

        assertThat(d.top10()).extracting(RepoCardView::rank).containsExactly(1, 2, 3, 4, 5, 6, 7, 8, 9, 10);
        assertThat(d.top10()).extracting(RepoCardView::rankChange).containsOnlyNulls();
        assertThat(d.top10()).extracting(RepoCardView::trend).containsOnlyNulls();
        assertThat(d.top10().getFirst().face()).isEqualTo(MoleFace.HAPPY);
        assertThat(d.top10().subList(1, 10)).extracting(RepoCardView::face).containsOnly(MoleFace.BASIC);
        assertThat(d).usingRecursiveComparison().ignoringFields("top10").isEqualTo(samples.digestFull());
    }

    @Test
    void 나머지_시나리오() {
        assertThat(samples.home("latest")).isEqualTo(samples.digestFull());
        assertThat(samples.home("none")).isNull();
        assertThat(archives.archive("list").items()).hasSize(5);
        assertThat(repoPages.repoPage("repo").log())
                .extracting(IntroLogView::shortOnly)
                .containsOnly(true, false);
        assertThat(archives.archive("empty").items()).isEmpty();
        assertThat(repoPages.repoPage("repo").latestDetail().card().kind()).isEqualTo(CardKind.FULL);
        assertThat(repoPages.repoPage("repo").latestDetail().card().face()).isEqualTo(MoleFace.BASIC);
        assertThat(repoPages.repoPage("repo-short-only").latestDetail()).isNull();
        assertThat(repoPages.repoPage("repo-short-only").log()).isNotEmpty();
        assertThat(forms.formErrors("blank")).isEmpty();
        assertThat(forms.formErrors("invalid-email")).containsExactly(SubscribeError.INVALID_EMAIL);
        assertThat(forms.formErrors("consent-required")).containsExactly(SubscribeError.CONSENT_REQUIRED);
        for (String s : List.of("blank", "invalid-email", "consent-required")) { // FE-013, gitjoop-docs#138
            assertThat(forms.form(s).errors()).as(s).isEqualTo(forms.formErrors(s));
        }
        for (AlertType type : AlertType.values()) {
            assertThat(alerts.alert(AlertSamples.scenarioName(type)).type()).isEqualTo(type);
        }
    }

    @Test
    void Resend_연결_확인_실패_알림_첫_문장은_실제_문구다() {
        assertThat(alerts.alert(AlertType.RESEND_CHECK_FAILED).message())
                .startsWith(
                        "05:00 배치 시작 때 Resend 연결 확인이 실패했습니다: " + "Resend 발송 요청이 실패했습니다: HTTP 403 validation_error\n");
    }

    @Test
    void 없는_시나리오는_예외() {
        assertThatThrownBy(() -> samples.digest("nope")).isInstanceOf(SampleCommon.UnknownScenarioException.class);
    }
}
