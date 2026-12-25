package com.gitjoop.core.sample;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.gitjoop.core.view.DescriptionChangeView;
import com.gitjoop.core.view.DetailBlockView;
import com.gitjoop.core.view.IntroArticleView;
import com.gitjoop.core.view.IntroDayView;
import com.gitjoop.core.view.IntroLogView;
import com.gitjoop.core.view.RepoPageView;
import java.util.List;
import java.util.Objects;
import org.junit.jupiter.api.Test;

/** BE-072 W10 가짜 데이터 시나리오 여섯 개가 FE가 기대는 조건을 지키는지. */
class RepoPageSamplesTest {

    private static final String FIRST_WRITTEN = "깃줍이 이 레포 설명을 처음 썼어요.";

    private final RepoPageSamples samples = new RepoPageSamples("https://gitjoop.test");

    @Test
    void 시나리오는_여섯_개다() {
        assertThat(RepoPageSamples.SCENARIOS)
                .containsExactly(
                        "repo",
                        "repo-dated",
                        "repo-no-description",
                        "repo-no-image",
                        "repo-short-only",
                        "repo-rewritten");
        for (String s : RepoPageSamples.SCENARIOS) {
            RepoPageView v = samples.repoPage(s);
            assertThat(v.log()).as(s).isNotEmpty();
            assertThat(v.similar()).as(s).hasSizeLessThanOrEqualTo(3);
            assertThat(v.log()).as(s).allSatisfy(l -> assertThat(l.shortOnly()).isEqualTo(l.line() == null));
        }
        assertThatThrownBy(() -> samples.repoPage("nope")).isInstanceOf(SampleCommon.UnknownScenarioException.class);
    }

    @Test
    void repo는_설명과_이미지와_흐름과_자세한_분석이_있다() {
        RepoPageView v = samples.repoPage("repo");

        assertThat(v.image()).isNotNull();
        assertThat(v.image().alt()).isEqualTo(v.fullName() + " 레포 이미지");
        assertThat(v.image().url()).startsWith("/repo-images/");
        assertThat(v.description()).isNotNull();
        assertThat(v.description().flow()).isNotEmpty();
        assertThat(v.categoryLabel()).isNotNull();
        assertThat(v.changes()).extracting(DescriptionChangeView::text).containsExactly(FIRST_WRITTEN);
        assertThat(v.intro()).isNotNull();
        assertThat(v.intro().card().detailView()).isNotNull();
        assertThat(v.log()).extracting(IntroLogView::shortOnly).contains(true, false);
    }

    /** BE-122: repo는 version 2의 모든 블록 종류, 앞선 날짜는 version 1이다. */
    @Test
    void repo는_모든_블록_종류가_있는_version_2이고_repo_dated는_version_1이다() {
        IntroArticleView intro = samples.repoPage("repo").intro();
        List<DetailBlockView> blocks = intro.card().detailView().sections().stream()
                .flatMap(s -> s.blocks().stream())
                .toList();

        assertThat(intro.card().detailView().version()).isEqualTo(2);
        assertThat(intro.easyParagraphs()).hasSize(1);
        assertThat(blocks)
                .anyMatch(DetailBlockView::hasText)
                .anyMatch(b -> b.hasItems() && !b.hasReleaseLabel())
                .anyMatch(DetailBlockView::hasSteps)
                .anyMatch(b -> b.hasColumns()
                        && !b.columns().linked()
                        && b.columns().columns().size() == 2)
                .anyMatch(b ->
                        b.hasColumns() && b.columns().linked() && b.columns().three())
                .anyMatch(b -> b.hasCode() && b.code().contains("\n  "))
                .anyMatch(b -> b.hasItems() && "v2.0.0 (11/24)".equals(b.releaseLabel()));

        IntroArticleView dated = samples.repoPage("repo-dated").intro();
        assertThat(dated.card().detailView().version()).isEqualTo(1);
        assertThat(dated.easyParagraphs()).hasSize(2).isEqualTo(dated.card().easyParagraphs());
    }

    @Test
    void repo_no_description은_설명_분류_변경_내역이_없고_한_문장은_oneLiner다() {
        RepoPageView v = samples.repoPage("repo-no-description");

        assertThat(v.description()).isNull();
        assertThat(v.categoryLabel()).isNull();
        assertThat(v.changes()).isEmpty();
        assertThat(v.info().descriptionDateLabel()).isNull();
        assertThat(v.summary()).isEqualTo(v.intro().card().oneLiner());
    }

    @Test
    void repo_no_image는_이미지만_없다() {
        RepoPageView v = samples.repoPage("repo-no-image");

        assertThat(v.image()).isNull();
        assertThat(v.description()).isNotNull();
    }

    @Test
    void repo_short_only는_전체_소개가_없다() {
        RepoPageView v = samples.repoPage("repo-short-only");

        assertThat(v.intro()).isNull();
        assertThat(v.summary()).isNull();
        assertThat(v.description()).isNull();
        assertThat(v.log()).allSatisfy(l -> assertThat(l.shortOnly()).isTrue());
    }

    @Test
    void repo_rewritten은_판_3개이고_맨_아래가_처음_쓴_판이다() {
        RepoPageView v = samples.repoPage("repo-rewritten");

        assertThat(v.changes()).hasSize(3);
        assertThat(v.changes().getLast().text()).isEqualTo(FIRST_WRITTEN);
        assertThat(v.changes()).extracting(DescriptionChangeView::text).contains("설명을 다시 썼어요");
    }

    /** BE-119 (02 §6.3): repo-dated는 repo를 앞선 전체 소개 날짜로 연 모양이다. */
    @Test
    void repo는_날짜_선택이_있고_접혀_있으며_repo_dated는_같은_레포의_앞선_글을_펼친다() {
        RepoPageView repo = samples.repoPage("repo");
        RepoPageView dated = samples.repoPage("repo-dated");

        assertThat(repo.introDays()).extracting(IntroDayView::current).containsExactly(true, false);
        assertThat(repo.intro().openDetail()).isFalse();
        assertThat(dated.introDays()).extracting(IntroDayView::current).containsExactly(false, true);
        assertThat(dated.introDays())
                .extracting(IntroDayView::url)
                .containsExactlyElementsOf(
                        repo.introDays().stream().map(IntroDayView::url).toList());
        assertThat(dated.intro().openDetail()).isTrue();
        assertThat(dated.intro().card().detailView())
                .isNotNull()
                .isNotEqualTo(repo.intro().card().detailView());
        assertThat(dated.intro().card().easyExplanation())
                .isNotEqualTo(repo.intro().card().easyExplanation());
        assertThat(dated.intro().dayNote()).isEqualTo("11월 20일에 쓴 글이에요.");
        assertThat(dated.headline()).isEqualTo(dated.intro().card().hook()).isNotEqualTo(repo.headline());
        assertThat(dated)
                .usingRecursiveComparison()
                .ignoringFields("headline", "intro", "introDays")
                .isEqualTo(repo);
    }

    @Test
    void 날짜_선택은_소개_기록의_introUrl과_같고_전체_소개가_1번_이하면_비어_있다() {
        for (String s : RepoPageSamples.SCENARIOS) {
            RepoPageView v = samples.repoPage(s);
            List<String> fullDays = v.log().stream()
                    .map(IntroLogView::introUrl)
                    .filter(Objects::nonNull)
                    .toList();
            assertThat(v.introDays())
                    .as(s)
                    .extracting(IntroDayView::url)
                    .containsExactlyElementsOf(fullDays.size() < 2 ? List.of() : fullDays);
        }
        assertThat(samples.repoPage("repo-no-image").intro()).isNotNull();
        assertThat(samples.repoPage("repo-no-image").introDays()).isEmpty();
    }
}
