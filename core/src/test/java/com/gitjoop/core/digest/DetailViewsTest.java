package com.gitjoop.core.digest;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.core.view.DetailBlockView;
import com.gitjoop.core.view.DetailColumnView;
import com.gitjoop.core.view.DetailColumnsView;
import com.gitjoop.core.view.DetailSectionView;
import com.gitjoop.core.view.DetailView;
import com.gitjoop.core.view.FlowStepView;
import com.gitjoop.core.view.InlineKind;
import com.gitjoop.core.view.InlineSpan;
import com.gitjoop.core.view.ParagraphView;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** BE-122 자세한 분석의 화면 값 (02-architecture.md §6.3 "DTO 약속", §6.6 ④·⑤). */
class DetailViewsTest {

    private static final LocalDate DAY = LocalDate.of(2026, 12, 25);

    private static DetailView read(String json) {
        DetailView view = DetailViews.read(json, "o--r", DAY);
        assertThat(view).isNotNull();
        return view;
    }

    private static ParagraphView plain(String text) {
        return new ParagraphView(List.of(new InlineSpan(InlineKind.TEXT, text)));
    }

    private static DetailBlockView text(String text) {
        return new DetailBlockView(plain(text), null, List.of(), List.of(), null, null);
    }

    @Test
    void 버전_1은_옛_값이_그대로이고_같은_글이_블록에도_순서대로_있다() {
        DetailView view = read("""
                {"version":1,"sections":[
                  {"title":"소개","paragraphs":["하나","둘"],"flow":[{"name":"설치","description":"끝"}]},
                  {"title":"알아 둘 점","paragraphs":["셋"],"flow":null}]}""");

        List<FlowStepView> flow = List.of(new FlowStepView("1", "설치", List.of(new InlineSpan(InlineKind.TEXT, "끝"))));
        assertThat(view.version()).isEqualTo(1);
        assertThat(view.firstParagraphOnly()).isFalse();
        assertThat(view.sections())
                .containsExactly(
                        new DetailSectionView(
                                "o--r:1",
                                "1",
                                "소개",
                                List.of(plain("하나"), plain("둘")),
                                flow,
                                List.of(
                                        text("하나"),
                                        text("둘"),
                                        new DetailBlockView(null, null, List.of(), flow, null, null))),
                        new DetailSectionView(
                                "o--r:2", "2", "알아 둘 점", List.of(plain("셋")), List.of(), List.of(text("셋"))));
    }

    @Test
    void 버전_2는_블록_순서가_그대로이고_예시_상자는_줄바꿈과_공백과_표시를_글자_그대로_둔다() {
        DetailView view = read("""
                {"version":2,"sections":[{"title":"쓰기","blocks":[
                  {"type":"paragraph","text":"앞"},
                  {"type":"code","text":"  $ run **x**\\n\\n    `y`"},
                  {"type":"paragraph","text":"뒤"}]}]}""");

        assertThat(view.version()).isEqualTo(2);
        assertThat(view.firstParagraphOnly()).isTrue();
        assertThat(view.sections().getFirst().blocks())
                .containsExactly(
                        text("앞"),
                        new DetailBlockView(null, null, List.of(), List.of(), null, "  $ run **x**\n\n    `y`"),
                        text("뒤"));
    }

    @Test
    void 버전_2의_목록과_버전_줄과_나란히_놓는_그림은_꾸밈_조각으로_나뉜다() {
        List<DetailBlockView> blocks = read("""
                {"version":2,"sections":[{"title":"t","blocks":[
                  {"type":"list","items":["**굵게**","둘"]},
                  {"type":"release","version":"v1.4.320","date":"2026-12-23","items":["고침"]},
                  {"type":"release","version":"v1.0","date":"2025-12-23","items":["고침"]},
                  {"type":"columns","style":"link","caption":"위","columns":[
                    {"name":"**a**","lines":["`x`"]},{"name":"b","lines":[]},{"name":"c","lines":[]}],"result":"아래"},
                  {"type":"columns","style":"compare","caption":null,"columns":[
                    {"name":"a","lines":[]},{"name":"b","lines":[]}],"result":null}]}]}""").sections().getFirst().blocks();

        ParagraphView bold = new ParagraphView(List.of(new InlineSpan(InlineKind.BOLD, "굵게")));
        ParagraphView code = new ParagraphView(List.of(new InlineSpan(InlineKind.CODE, "x")));
        assertThat(blocks.get(0))
                .isEqualTo(new DetailBlockView(null, null, List.of(bold, plain("둘")), List.of(), null, null));
        assertThat(blocks.get(1))
                .isEqualTo(new DetailBlockView(null, "v1.4.320 (12/23)", List.of(plain("고침")), List.of(), null, null));
        assertThat(blocks.get(2).releaseLabel()).isEqualTo("v1.0 (2025/12/23)");
        assertThat(blocks.get(3).columns())
                .isEqualTo(new DetailColumnsView(
                        true,
                        plain("위"),
                        List.of(
                                new DetailColumnView("**a**", List.of(code)),
                                new DetailColumnView("b", List.of()),
                                new DetailColumnView("c", List.of())),
                        plain("아래")));
        assertThat(blocks.get(3).columns().three()).isTrue();
        DetailColumnsView compared = blocks.get(4).columns();
        assertThat(compared.linked()).isFalse();
        assertThat(compared.three()).isFalse();
        assertThat(compared.caption()).isNull();
        assertThat(compared.result()).isNull();
    }

    @Test
    void 블록의_불리언은_있는_칸만_참이다() {
        List<DetailBlockView> blocks = read("""
                {"version":2,"sections":[{"title":"t","blocks":[
                  {"type":"paragraph","text":"a"},
                  {"type":"release","version":"v1","date":null,"items":["a"]},
                  {"type":"list","items":["a"]},
                  {"type":"flow","steps":[{"name":"a","description":"b"}]},
                  {"type":"columns","style":"link","columns":[{"name":"a","lines":[]}]},
                  {"type":"code","text":"a"}]}]}""").sections().getFirst().blocks();

        assertThat(blocks)
                .extracting(b -> List.of(
                        b.hasText(), b.hasReleaseLabel(), b.hasItems(), b.hasSteps(), b.hasColumns(), b.hasCode()))
                .containsExactly(
                        List.of(true, false, false, false, false, false),
                        List.of(false, true, true, false, false, false),
                        List.of(false, false, true, false, false, false),
                        List.of(false, false, false, true, false, false),
                        List.of(false, false, false, false, true, false),
                        List.of(false, false, false, false, false, true));
    }

    @ParameterizedTest
    @ValueSource(strings = {"{", "[]", "{\"version\":3,\"sections\":[]}", "{\"version\":2,\"sections\":[]}"})
    void 읽을_수_없거나_비면_없다(String json) {
        assertThat(DetailViews.read(json, "o--r", DAY)).isNull();
    }
}
