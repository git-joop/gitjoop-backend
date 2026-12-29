package com.gitjoop.core.sample;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import com.gitjoop.core.describe.DescriptionCategory;
import com.gitjoop.core.format.DisplayText;
import com.gitjoop.core.format.LanguageTone;
import com.gitjoop.core.view.ChipView;
import com.gitjoop.core.view.HighlightSpan;
import com.gitjoop.core.view.OptionView;
import com.gitjoop.core.view.RepoArchiveView;
import com.gitjoop.core.view.RepoRowView;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

/** BE-071 W13 가짜 데이터 시나리오가 FE가 기대는 조건을 지키는지. */
class RepoArchiveSamplesTest {

    private final RepoArchiveSamples samples = new RepoArchiveSamples();

    private static boolean marked(List<HighlightSpan> spans) {
        return spans.stream().anyMatch(HighlightSpan::mark);
    }

    @Test
    void repos는_검색어_없이_여러_페이지이고_강조가_없다() {
        RepoArchiveView v = samples.repoArchive("repos");

        assertThat(v.query()).isEmpty();
        assertThat(v.rows()).isNotEmpty().allSatisfy(r -> {
            assertThat(r.hit()).isNull();
            assertThat(marked(r.owner()) || marked(r.name()) || marked(r.summary()))
                    .isFalse();
        });
        assertThat(v.pager()).isNotNull();
        assertThat(v.pager().pages()).hasSizeGreaterThan(1);
        assertThat(v.empty()).isFalse();
        assertThat(v.archiveEmpty()).isFalse();
    }

    @Test
    void search는_검색어가_있고_hit_있는_줄과_없는_줄_모두_mark_조각을_가진다() {
        RepoArchiveView v = samples.repoArchive("search");

        assertThat(v.query()).isNotBlank();
        assertThat(v.rows()).anySatisfy(r -> {
            assertThat(r.hit()).isNotNull();
            assertThat(marked(r.hit().spans())).isTrue();
        });
        assertThat(v.rows()).anySatisfy(r -> assertThat(r.hit()).isNull());
        assertThat(v.rows()).allSatisfy(r -> assertThat(marked(r.summary())).isTrue());
        assertThat(v.empty()).isFalse();
    }

    @Test
    void search는_관련도순이고_소개_글에서_걸린_줄이_맨_아래에_있다() {
        RepoArchiveView v = samples.repoArchive("search");

        assertThat(v.sort()).isEqualTo("relevance");
        assertThat(v.countLabel()).isEqualTo("저장소 " + v.rows().size() + "개");
        assertThat(v.rows())
                .extracting(r -> r.hit() == null ? null : r.hit().label())
                .containsExactly(null, "저장소 설명", "소개 글");
    }

    @Test
    void 정렬_선택지는_기본_정렬의_값이_빈_글자이고_검색어가_있을_때만_관련도순이_있다() {
        for (String scenario : RepoArchiveSamples.SCENARIOS) {
            RepoArchiveView v = samples.repoArchive(scenario);
            assertThat(v.sorts())
                    .as(scenario)
                    .extracting(OptionView::value, OptionView::label)
                    .containsExactlyElementsOf(
                            v.query().isEmpty()
                                    ? List.of(tuple("", "최근 소개순"), tuple("stars", "별 많은 순"), tuple("name", "이름순"))
                                    : List.of(
                                            tuple("", "관련도순"),
                                            tuple("recent", "최근 소개순"),
                                            tuple("stars", "별 많은 순"),
                                            tuple("name", "이름순")));
            assertThat(v.sorts()).as(scenario).filteredOn(OptionView::selected).hasSize(1);
        }
    }

    @Test
    void empty_result는_검색어가_있고_줄이_없으며_아카이브는_비지_않았다() {
        RepoArchiveView v = samples.repoArchive("empty-result");

        assertThat(v.query()).isNotBlank();
        assertThat(v.rows()).isEmpty();
        assertThat(v.pager()).isNull();
        assertThat(v.empty()).isTrue();
        assertThat(v.archiveEmpty()).isFalse();
    }

    @Test
    void empty_archive는_아카이브가_비었고_칩은_전체_하나다() {
        RepoArchiveView v = samples.repoArchive("empty-archive");

        assertThat(v.rows()).isEmpty();
        assertThat(v.pager()).isNull();
        assertThat(v.empty()).isTrue();
        assertThat(v.archiveEmpty()).isTrue();
        assertThat(v.categories())
                .singleElement()
                .satisfies(c -> assertThat(c.countLabel()).isEqualTo("0"));
    }

    @Test
    void no_description은_분류_없는_줄과_한_문장_언어_별_없는_줄이_있다() {
        RepoArchiveView v = samples.repoArchive("no-description");

        assertThat(v.rows()).anySatisfy(r -> assertThat(r.categoryLabel()).isNotNull());
        assertThat(v.rows()).filteredOn(r -> r.categoryLabel() == null).hasSizeGreaterThanOrEqualTo(1);
        assertThat(v.rows()).anySatisfy(r -> {
            assertThat(r.categoryLabel()).isNull();
            assertThat(r.summary()).isEmpty();
            assertThat(r.language()).isNull();
            assertThat(r.starsLabel()).isNull();
        });
        assertThat(v.rows()).extracting(RepoRowView::hit).containsOnlyNulls();
    }

    @Test
    void categories는_분류_8개가_한_줄씩이고_분류_없는_줄이_하나다() {
        RepoArchiveView v = samples.repoArchive("categories");

        assertThat(v.countLabel()).isEqualTo("저장소 9개");
        assertThat(v.rows())
                .extracting(r -> r.tile().category(), RepoRowView::categoryLabel)
                .containsExactly(
                        tuple("ai-llm", "AI·LLM"),
                        tuple("docs", "문서·글"),
                        tuple("media", "사진·미디어"),
                        tuple("dev-tools", "개발 도구"),
                        tuple("automation", "자동화"),
                        tuple("security", "보안·암호"),
                        tuple("collab", "협업"),
                        tuple("other", "기타"),
                        tuple("other", null));
        assertThat(v.categories())
                .extracting(ChipView::countLabel)
                .containsExactly("9", "1", "1", "1", "1", "1", "1", "1", "1");
        assertThat(v.pager()).isNull();
    }

    @Test
    void 모든_시나리오에서_타일의_분류는_그_줄의_분류_글자와_맞는다() {
        for (String scenario : RepoArchiveSamples.SCENARIOS) {
            assertThat(samples.repoArchive(scenario).rows()).as(scenario).allSatisfy(r -> {
                DescriptionCategory category = Arrays.stream(DescriptionCategory.values())
                        .filter(c -> DisplayText.categoryLabel(c).equals(r.categoryLabel()))
                        .findFirst()
                        .orElse(DescriptionCategory.OTHER);
                assertThat(r.tile().category()).isEqualTo(DisplayText.categoryCode(category));
            });
        }
    }

    @Test
    void 언어가_있는_줄만_언어_점이_있다() {
        for (String scenario : RepoArchiveSamples.SCENARIOS) {
            assertThat(samples.repoArchive(scenario).rows())
                    .as(scenario)
                    .allSatisfy(r -> assertThat(r.languageTone()).isEqualTo(LanguageTone.of(r.language())));
        }
    }

    @Test
    void 모르는_시나리오는_예외다() {
        assertThat(RepoArchiveSamples.SCENARIOS)
                .containsExactly("repos", "search", "empty-result", "empty-archive", "no-description", "categories");
        assertThatThrownBy(() -> samples.repoArchive("nope")).isInstanceOf(IllegalArgumentException.class);
    }
}
