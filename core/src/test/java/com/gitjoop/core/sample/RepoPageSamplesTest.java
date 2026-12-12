package com.gitjoop.core.sample;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.gitjoop.core.view.DescriptionChangeView;
import com.gitjoop.core.view.IntroLogView;
import com.gitjoop.core.view.RepoPageView;
import org.junit.jupiter.api.Test;

/** BE-072 W10 가짜 데이터 시나리오 다섯 개가 FE가 기대는 조건을 지키는지. */
class RepoPageSamplesTest {

    private static final String FIRST_WRITTEN = "깃줍이 이 레포 설명을 처음 썼어요.";

    private final RepoPageSamples samples = new RepoPageSamples("https://gitjoop.test");

    @Test
    void 시나리오는_다섯_개다() {
        assertThat(RepoPageSamples.SCENARIOS)
                .containsExactly("repo", "repo-no-description", "repo-no-image", "repo-short-only", "repo-rewritten");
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
        assertThat(v.latestDetail()).isNotNull();
        assertThat(v.latestDetail().card().detailView()).isNotNull();
        assertThat(v.log()).extracting(IntroLogView::shortOnly).contains(true, false);
    }

    @Test
    void repo_no_description은_설명_분류_변경_내역이_없고_한_문장은_oneLiner다() {
        RepoPageView v = samples.repoPage("repo-no-description");

        assertThat(v.description()).isNull();
        assertThat(v.categoryLabel()).isNull();
        assertThat(v.changes()).isEmpty();
        assertThat(v.info().descriptionDateLabel()).isNull();
        assertThat(v.summary()).isEqualTo(v.latestDetail().card().oneLiner());
    }

    @Test
    void repo_no_image는_이미지만_없다() {
        RepoPageView v = samples.repoPage("repo-no-image");

        assertThat(v.image()).isNull();
        assertThat(v.description()).isNotNull();
        assertThat(v.tile().letter()).isEqualTo("A");
    }

    @Test
    void repo_short_only는_전체_소개가_없다() {
        RepoPageView v = samples.repoPage("repo-short-only");

        assertThat(v.latestDetail()).isNull();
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
}
