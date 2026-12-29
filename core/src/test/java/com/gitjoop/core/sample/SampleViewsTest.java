package com.gitjoop.core.sample;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.gitjoop.core.view.ArchiveItemView;
import com.gitjoop.core.view.ArchiveMonthView;
import com.gitjoop.core.view.CardKind;
import com.gitjoop.core.view.DetailBlockView;
import com.gitjoop.core.view.DetailSectionView;
import com.gitjoop.core.view.DetailView;
import com.gitjoop.core.view.DigestView;
import com.gitjoop.core.view.FlowStepView;
import com.gitjoop.core.view.InlineKind;
import com.gitjoop.core.view.InlineSpan;
import com.gitjoop.core.view.InquiryError;
import com.gitjoop.core.view.InquiryForm;
import com.gitjoop.core.view.InquiryKindView;
import com.gitjoop.core.view.IntroLogView;
import com.gitjoop.core.view.MoleFace;
import com.gitjoop.core.view.RepoCardView;
import com.gitjoop.core.view.RepoPageView;
import com.gitjoop.core.view.StayLineView;
import com.gitjoop.core.view.SubscribeError;
import java.util.List;
import org.junit.jupiter.api.Test;

/** 05-tickets.md 가짜 데이터 시나리오가 표의 조건을 지키는지. */
class SampleViewsTest {

    private final DigestSamples samples = new DigestSamples("https://gitjoop.test");
    private final ArchiveSamples archives = new ArchiveSamples("https://gitjoop.test");
    private final RepoPageSamples repoPages = new RepoPageSamples("https://gitjoop.test");
    private final FormSamples forms = new FormSamples();

    /** BE-148: 02 §6.3 시나리오 표의 `inquiry`. */
    @Test
    void 문의_폼_시나리오가_표와_같다() {
        InquirySamples inquiries = new InquirySamples();
        assertThat(InquirySamples.SCENARIOS).containsExactly("blank", "empty", "too-long", "limited");
        assertThat(inquiries.inquiry("blank")).isEqualTo(InquiryForm.blank());

        InquiryForm empty = inquiries.inquiry("empty");
        assertThat(empty.error()).isEqualTo(InquiryError.EMPTY);
        assertThat(empty.content()).isEmpty();
        assertThat(empty.kinds())
                .filteredOn(InquiryKindView::checked)
                .extracting(InquiryKindView::label)
                .containsExactly("의견");

        assertThat(inquiries.inquiry("too-long").error()).isEqualTo(InquiryError.TOO_LONG);
        assertThat(inquiries.inquiry("too-long").content().strip()).hasSize(1_001);
        assertThat(inquiries.inquiry("limited").error()).isEqualTo(InquiryError.LIMIT);
        assertThat(inquiries.inquiry("limited").content()).isNotBlank();
        assertThatThrownBy(() -> inquiries.inquiry("none")).isInstanceOf(IllegalArgumentException.class);
    }

    /** 02 §6.3 표 `full`: 새로 들어온 레포 4개(1위 처음 들어온 전체 소개, 3위·5위 다시 돌아온 소개, 8위 짧은 소개)와 계속 있는 레포 6개 (BE-081). */
    @Test
    void full은_새로_들어온_레포_4개와_계속_있는_레포_6개다() {
        DigestView d = samples.digest("full");

        assertThat(d.newRepos()).extracting(RepoCardView::rank).containsExactly(1, 3, 5, 8);
        assertThat(d.newRepos())
                .extracting(RepoCardView::kind)
                .containsExactly(CardKind.FULL, CardKind.RETURN, CardKind.RETURN, CardKind.SHORT);
        assertThat(d.stayRepos()).extracting(StayLineView::rank).containsExactly(2, 4, 6, 7, 9, 10);
        assertThat(d.newCount()).isEqualTo(4);
        assertThat(d.preview()).isFalse();
        assertThat(d.emptyHandedFace()).isNull();
    }

    @Test
    void full의_다시_돌아온_소개는_AI를_부른_카드와_변화_없는_카드다() {
        List<RepoCardView> back = samples.digestFull().newRepos().stream()
                .filter(RepoCardView::returned)
                .toList();

        assertThat(back.get(0).hook()).isNotNull();
        assertThat(back.get(0).reason()).isNotNull();
        assertThat(back.get(0).returnNote()).isEqualTo("11/10 이후 2번째로 탑10에 돌아왔어요.");
        assertThat(back.get(1).hook()).isNull();
        assertThat(back.get(1).reason()).isNull();
        assertThat(back.get(1).returnNote()).endsWith(" 이번에 돌아온 이유는 확인하지 못했어요.");
        assertThat(back).allSatisfy(c -> {
            assertThat(c.entryTag()).isEqualTo("다시 왔어요");
            assertThat(c.face()).isNull();
            assertThat(c.easyExplanation()).isNull();
            assertThat(c.hasDetail()).isFalse();
        });
    }

    @Test
    void full의_계속_있는_레포는_직전_순위_없음_순위_그대로_릴리스_태그를_담는다() {
        List<StayLineView> stays = samples.digestFull().stayRepos();

        assertThat(stays).filteredOn(l -> l.rankMove() == null).hasSize(1);
        assertThat(stays).extracting(StayLineView::rankMove).contains("순위 그대로");
        assertThat(stays)
                .extracting(StayLineView::releaseLabel)
                .anySatisfy(r -> assertThat(r).endsWith(" 릴리스"));
        assertThat(stays).allSatisfy(l -> assertThat(l.dayLabel()).endsWith("일째"));
    }

    @Test
    void 카드_표정은_1위만_CHEERING이고_나머지는_null이다() {
        assertThat(samples.digestFull().newRepos())
                .extracting(RepoCardView::face)
                .containsExactly(MoleFace.CHEERING, null, null, null);
        assertThat(samples.digestSmall().newRepos())
                .extracting(RepoCardView::face)
                .containsExactly(MoleFace.CHEERING, null, null, null);
        assertThat(samples.digestSmall().newRepos())
                .extracting(RepoCardView::entryTag)
                .containsExactly(null, null, "다시 왔어요", null);
    }

    /** BE-103 (02 §6.3 시나리오 표): full 1위는 label과 두 문단, 3위는 label, 5위는 label 없음. small은 이전 저장 글. */
    @Test
    void label과_쉬운_설명_문단이_시나리오_표와_같다() {
        List<RepoCardView> full = samples.digestFull().newRepos();
        assertThat(full.get(0).label()).isNotBlank();
        assertThat(full.get(0).easyParagraphs()).hasSize(2);
        assertThat(full.get(1).label()).isNotBlank();
        assertThat(full.subList(2, 4)).extracting(RepoCardView::label).containsOnlyNulls();

        RepoCardView old = samples.digestSmall().newRepos().getFirst();
        assertThat(old.label()).isNull();
        assertThat(old.contentsLabel()).isEqualTo(old.fullName());
        assertThat(old.easyParagraphs()).hasSize(1);
    }

    @Test
    void 레포_상세의_큰_제목과_가장_최근_소개는_짧은_소개만_있으면_null이다() {
        RepoPageView page = repoPages.repoPage("repo");
        assertThat(page.intro()).isNotNull();
        assertThat(page.headline()).isEqualTo(page.intro().card().hook());
        assertThat(page.intro().dayNote()).isEqualTo("11월 25일에 쓴 글이에요.");

        RepoPageView shortOnly = repoPages.repoPage("repo-short-only");
        assertThat(shortOnly.headline()).isNull();
        assertThat(shortOnly.intro()).isNull();
    }

    @Test
    void 개수와_문구가_목록과_맞다() {
        DigestView d = samples.digestFull();

        assertThat(d.subject()).isEqualTo("[깃줍] 11/25 오늘 주운 저장소 4개");
        assertThat(d.countLabel()).isEqualTo("오늘 주운 저장소 4개");
        assertThat(d.preheader()).isEqualTo(d.newRepos().getFirst().hook());
        assertThat(d.pageUrl()).isEqualTo("https://gitjoop.test/archive/2026-11-25");
        assertThat(d.newRepos().getFirst().detailUrl())
                .isEqualTo("https://gitjoop.test/archive/2026-11-25#"
                        + d.newRepos().getFirst().anchorId());
    }

    /** 소제목 안 흐름 블록의 단계들. 흐름이 없으면 비어 있다. */
    private static List<FlowStepView> steps(DetailSectionView section) {
        return section.blocks().stream().flatMap(b -> b.steps().stream()).toList();
    }

    /** full의 1위는 새 형식 자세한 분석(흐름 있음) (BE-044). */
    @Test
    void full의_1위는_소제목_5개와_흐름_4단계_새_형식이다() {
        List<RepoCardView> cards = samples.digestFull().newRepos();
        RepoCardView first = cards.get(0);

        DetailView view = first.detailView();
        assertThat(view).isNotNull();
        assertThat(view.sections())
                .extracting(DetailSectionView::heading)
                .containsExactly("어떤 프로젝트인가요", "어떻게 동작하나요", "무엇이 들어 있나요", "최근에 바뀐 점", "알아 둘 점");
        assertThat(view.sections())
                .filteredOn(s -> !steps(s).isEmpty())
                .singleElement()
                .satisfies(s -> {
                    assertThat(s.heading()).isIn("어떻게 동작하나요", "무엇이 들어 있나요");
                    assertThat(steps(s)).extracting(FlowStepView::number).containsExactly("1", "2", "3", "4");
                });
        List<InlineSpan> spans = view.sections().stream()
                .flatMap(s -> s.blocks().stream())
                .filter(DetailBlockView::hasText)
                .flatMap(b -> b.text().spans().stream())
                .toList();
        assertThat(spans).extracting(InlineSpan::kind).contains(InlineKind.BOLD, InlineKind.CODE);
        assertThat(spans)
                .filteredOn(sp -> sp.kind() == InlineKind.TEXT)
                .anySatisfy(sp -> assertThat(sp.text()).contains("<b>태그 글자</b>"));
        assertThat(cards.subList(1, 4))
                .allSatisfy(c -> assertThat(c.detailView()).isNull());
    }

    @Test
    void 레포의_가장_최근_자세한_분석은_흐름_있는_새_형식이다() {
        RepoCardView latest = repoPages.repoPage("repo").intro().card();

        assertThat(latest).isNotNull();
        assertThat(latest.detailView()).isNotNull();
        assertThat(latest.detailView().sections())
                .anySatisfy(s -> assertThat(steps(s)).isNotEmpty());
    }

    @Test
    void preview는_full과_같고_preview만_참이다() {
        DigestView full = samples.digestFull();
        DigestView preview = samples.digest("preview");

        assertThat(preview.preview()).isTrue();
        assertThat(preview).usingRecursiveComparison().ignoringFields("preview").isEqualTo(full);
    }

    /** small: 처음 들어온 전체 소개 1개(reason과 자세한 분석 없음)와 짧은 소개 3개, 계속 있는 레포 6개. */
    @Test
    void small은_전체_소개_1개와_짧은_소개_3개_계속_있는_레포_6개다() {
        DigestView d = samples.digest("small");

        assertThat(d.newRepos())
                .extracting(RepoCardView::kind)
                .containsExactly(CardKind.FULL, CardKind.SHORT, CardKind.SHORT, CardKind.SHORT);
        RepoCardView full = d.newRepos().getFirst();
        assertThat(full.reason()).isNull();
        assertThat(full.evidenceText()).isNull();
        assertThat(full.detailView()).isNull();
        assertThat(full.hasDetail()).isFalse();
        assertThat(d.newRepos().subList(1, 4))
                .allSatisfy(c -> assertThat(c.hook()).isNull());
        assertThat(d.stayRepos()).hasSize(6);
    }

    @Test
    void empty_handed는_새로_들어온_레포가_없고_계속_있는_레포_10개다() {
        DigestView d = samples.digest("empty-handed");

        assertThat(d.newRepos()).isEmpty();
        assertThat(d.stayRepos()).extracting(StayLineView::rank).containsExactly(1, 2, 3, 4, 5, 6, 7, 8, 9, 10);
        assertThat(d.newCount()).isZero();
        assertThat(d.subject()).isEqualTo("[깃줍] 11/25 오늘은 새 저장소가 없어요");
        assertThat(d.preheader()).isEqualTo("오늘 탑10은 모두 계속 있던 저장소예요");
        assertThat(d.countLabel()).isEqualTo("오늘은 새 저장소가 없어요");
        assertThat(d.emptyHandedFace()).isEqualTo(MoleFace.EMPTY_HANDED);
        assertThat(d.empty()).isFalse();
        assertThat(d.hasNew()).isFalse();
    }

    @Test
    void 나머지_시나리오() {
        assertThat(samples.home("latest")).isEqualTo(samples.digestFull());
        assertThat(samples.home("none")).isNull();
        assertThat(archives.archive("list").months())
                .flatExtracting(ArchiveMonthView::items)
                .hasSize(5);
        assertThat(repoPages.repoPage("repo").log())
                .extracting(IntroLogView::shortOnly)
                .containsOnly(true, false);
        assertThat(archives.archive("empty").months()).isEmpty();
        assertThat(repoPages.repoPage("repo").intro().card().kind()).isEqualTo(CardKind.FULL);
        assertThat(repoPages.repoPage("repo").intro().card().face()).isEqualTo(MoleFace.CHEERING);
        assertThat(repoPages.repoPage("repo").log())
                .extracting(IntroLogView::line)
                .anySatisfy(line -> assertThat(line).contains("번째로 탑10에 돌아왔어요."));
        assertThat(archives.archive("list").months())
                .flatExtracting(ArchiveMonthView::items)
                .extracting(ArchiveItemView::countLabel)
                .contains("새 저장소 없음");
        assertThat(repoPages.repoPage("repo-short-only").intro()).isNull();
        assertThat(repoPages.repoPage("repo-short-only").log()).isNotEmpty();
        assertThat(forms.formErrors("blank")).isEmpty();
        assertThat(forms.formErrors("invalid-email")).containsExactly(SubscribeError.INVALID_EMAIL);
        assertThat(forms.formErrors("consent-required")).containsExactly(SubscribeError.CONSENT_REQUIRED);
        for (String s : List.of("blank", "invalid-email", "consent-required")) { // FE-013, gitjoop-docs#138
            assertThat(forms.form(s).errors()).as(s).isEqualTo(forms.formErrors(s));
        }
    }

    @Test
    void 없는_시나리오는_예외() {
        assertThatThrownBy(() -> samples.digest("nope")).isInstanceOf(SampleCommon.UnknownScenarioException.class);
    }

    /** 02 §6.3 가짜 데이터 표: 계속 있는 레포의 제목과 레포 상세 링크 (BE-118). */
    @Test
    void full의_계속_있는_레포는_자세한_분석_4개_레포_보기_2개이고_제목_없는_것이_1개다() {
        List<StayLineView> stays = samples.digestFull().stayRepos();

        assertThat(stays)
                .filteredOn(l -> l.repoLink() != null && l.repoLink().label().equals("자세한 분석 보기"))
                .hasSize(4)
                .allSatisfy(l -> {
                    assertThat(l.title()).isNotBlank();
                    assertThat(l.repoLink().url())
                            .matches("https://gitjoop\\.test/repos/" + l.fullName() + "\\?date=2026-11-\\d\\d");
                });
        List<StayLineView> plain = stays.stream()
                .filter(l -> l.repoLink() != null && l.repoLink().label().equals("저장소 보기"))
                .toList();
        assertThat(plain)
                .hasSize(2)
                .allSatisfy(
                        l -> assertThat(l.repoLink().url()).isEqualTo("https://gitjoop.test/repos/" + l.fullName()));
        assertThat(plain).filteredOn(l -> l.title() == null).hasSize(1);
    }

    @Test
    void small의_계속_있는_레포_1개는_제목도_링크도_없다() {
        assertThat(samples.digestSmall().stayRepos())
                .filteredOn(l -> l.title() == null && l.repoLink() == null)
                .hasSize(1);
    }

    @Test
    void digest_카드에는_모두_레포_상세_링크가_있다() {
        for (String scenario : List.of("full", "preview", "small")) {
            assertThat(samples.digest(scenario).newRepos())
                    .allSatisfy(c -> assertThat(c.repoLink()).isNotNull());
        }
    }
}
