package com.gitjoop.core.intro;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

/** BE-043 자세한 분석 저장 형식 detail_doc (02-architecture.md §6.6 ④). */
class DetailDocJsonTest {

    static final DetailDoc DOC = new DetailDoc(
            DetailDoc.BLOCKS,
            List.of(
                    DetailDoc.Section.of("어떤 프로젝트인가요", List.of("**Strata**는 \"도구\"예요", "<b>x</b>"), null),
                    new DetailDoc.Section(
                            "봇에게 일을 맡겨요",
                            List.of(
                                    new DetailDoc.Code("a\n  **b** `c`"),
                                    new DetailDoc.Flow(List.of(new DetailDoc.FlowStep("설치", ""))),
                                    new DetailDoc.Paragraph("뒤"),
                                    new DetailDoc.Items(List.of("하나", "둘")),
                                    new DetailDoc.Columns(
                                            false,
                                            "위",
                                            List.of(
                                                    new DetailDoc.Column("전", List.of("느림")),
                                                    new DetailDoc.Column("후", List.of())),
                                            null),
                                    new DetailDoc.Columns(
                                            true, null, List.of(new DetailDoc.Column("x", List.of("y"))), "아래"),
                                    new DetailDoc.Release("v1", LocalDate.of(2026, 12, 23), List.of("고침")),
                                    new DetailDoc.Release(null, null, List.of("고침"))))));

    @Test
    void 쓴_것을_읽으면_같다() {
        assertThat(DetailDocJson.read(DetailDocJson.write(DOC))).contains(DOC);
    }

    @Test
    void 버전_2로_모든_블록을_순서대로_쓰고_없는_글자는_null이다() {
        assertThat(DetailDocJson.write(DOC)).isEqualTo("""
                {"version":2,"sections":[\
                {"title":"어떤 프로젝트인가요","blocks":[\
                {"type":"paragraph","text":"**Strata**는 \\"도구\\"예요"},{"type":"paragraph","text":"<b>x</b>"}]},\
                {"title":"봇에게 일을 맡겨요","blocks":[\
                {"type":"code","text":"a\\n  **b** `c`"},\
                {"type":"flow","steps":[{"name":"설치","description":""}]},\
                {"type":"paragraph","text":"뒤"},\
                {"type":"list","items":["하나","둘"]},\
                {"type":"columns","style":"compare","caption":"위",\
                "columns":[{"name":"전","lines":["느림"]},{"name":"후","lines":[]}],"result":null},\
                {"type":"columns","style":"link","caption":null,"columns":[{"name":"x","lines":["y"]}],"result":"아래"},\
                {"type":"release","version":"v1","date":"2026-12-23","items":["고침"]},\
                {"type":"release","version":null,"date":null,"items":["고침"]}]}]}""");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(
            strings = {
                " ",
                "{",
                "[]",
                "\"문자열\"",
                "{\"version\":3,\"sections\":[]}",
                "{\"version\":0,\"sections\":[]}",
                "{\"version\":2}",
                "{\"version\":2,\"sections\":[1]}",
                "{\"version\":2,\"sections\":[{\"title\":\"t\",\"paragraphs\":[\"가\"],\"flow\":null}]}",
                "{\"version\":2,\"sections\":[{\"title\":\"t\",\"blocks\":[null]}]}",
                "{\"version\":2,\"sections\":[{\"title\":\"t\",\"blocks\":[{\"text\":\"가\"}]}]}",
                "{\"version\":2,\"sections\":[{\"title\":\"t\",\"blocks\":[{\"type\":\"image\",\"text\":\"가\"}]}]}",
                "{\"version\":2,\"sections\":[{\"title\":\"t\",\"blocks\":[{\"type\":\"list\",\"items\":[1]}]}]}",
                "{\"version\":2,\"sections\":[{\"title\":\"t\",\"blocks\":[{\"type\":\"columns\",\"style\":\"grid\",\"columns\":[]}]}]}",
                "{\"version\":2,\"sections\":[{\"title\":\"t\",\"blocks\":[{\"type\":\"release\",\"date\":1,\"items\":[]}]}]}",
                "{\"version\":\"1\",\"sections\":[]}",
                "{\"sections\":[]}",
                "{\"version\":1}",
                "{\"version\":1,\"sections\":{}}",
                "{\"version\":1,\"sections\":[{\"paragraphs\":[],\"flow\":null}]}",
                "{\"version\":1,\"sections\":[{\"title\":\"t\",\"paragraphs\":[1],\"flow\":null}]}",
                "{\"version\":1,\"sections\":[{\"title\":\"t\",\"paragraphs\":[],\"flow\":\"x\"}]}",
                "{\"version\":1,\"sections\":[{\"title\":\"t\",\"paragraphs\":[],\"flow\":[{\"name\":\"n\"}]}]}"
            })
    void 읽을_수_없으면_빈_값이다(String json) {
        assertThat(DetailDocJson.read(json)).isEmpty();
    }

    @Test
    void 소제목이_없는_버전_1은_빈_문서다() {
        assertThat(DetailDocJson.read("{\"version\":1,\"sections\":[]}"))
                .contains(new DetailDoc(DetailDoc.PARAGRAPHS_AND_FLOW, List.of()));
    }

    /** BE-122: 전에 저장된 글자를 그대로 적어 두고 읽는다. */
    @Test
    void 저장된_버전_1은_문단_블록들_뒤에_흐름_블록으로_읽는다() {
        String stored =
                "{\"version\":1,\"sections\":[{\"title\":\"**소개**\",\"paragraphs\":[\" 앞 공백 `a`\",\"둘째\\n줄\"],\"flow\":[{\"name\":\"설치\",\"description\":\"**b**\"},{\"name\":\"실행\",\"description\":\"\"}]},{\"title\":\"알아 둘 점\",\"paragraphs\":[\"가\"],\"flow\":null}]}";

        assertThat(DetailDocJson.read(stored))
                .contains(new DetailDoc(
                        1,
                        List.of(
                                new DetailDoc.Section(
                                        "**소개**",
                                        List.of(
                                                new DetailDoc.Paragraph(" 앞 공백 `a`"),
                                                new DetailDoc.Paragraph("둘째\n줄"),
                                                new DetailDoc.Flow(List.of(
                                                        new DetailDoc.FlowStep("설치", "**b**"),
                                                        new DetailDoc.FlowStep("실행", ""))))),
                                new DetailDoc.Section("알아 둘 점", List.of(new DetailDoc.Paragraph("가"))))));
    }

    @Test
    void 버전_2는_모든_블록을_저장된_순서대로_읽는다() {
        String stored = """
                {"version":2,"sections":[{"title":"제목","blocks":[
                  {"type":"paragraph","text":"앞"},
                  {"type":"code","text":"a\\n  **b** `c`"},
                  {"type":"paragraph","text":"뒤"},
                  {"type":"list","items":["하나","둘"]},
                  {"type":"flow","steps":[{"name":"n","description":"d"}]},
                  {"type":"columns","style":"compare","caption":"위",
                   "columns":[{"name":"전","lines":["느림"]},{"name":"후","lines":["빠름"]}],"result":null},
                  {"type":"columns","style":"link","caption":null,"columns":[{"name":"x","lines":[]}],"result":"아래"},
                  {"type":"release","version":"v1","date":"2026-12-23","items":["고침"]},
                  {"type":"release","version":null,"date":null,"items":["고침"]},
                  {"type":"release","version":"v0","date":"어제","items":["고침"]}]}]}""";

        DetailDoc doc = DetailDocJson.read(stored).orElseThrow();

        assertThat(doc.version()).isEqualTo(2);
        assertThat(doc.sections())
                .containsExactly(new DetailDoc.Section(
                        "제목",
                        List.of(
                                new DetailDoc.Paragraph("앞"),
                                new DetailDoc.Code("a\n  **b** `c`"),
                                new DetailDoc.Paragraph("뒤"),
                                new DetailDoc.Items(List.of("하나", "둘")),
                                new DetailDoc.Flow(List.of(new DetailDoc.FlowStep("n", "d"))),
                                new DetailDoc.Columns(
                                        false,
                                        "위",
                                        List.of(
                                                new DetailDoc.Column("전", List.of("느림")),
                                                new DetailDoc.Column("후", List.of("빠름"))),
                                        null),
                                new DetailDoc.Columns(true, null, List.of(new DetailDoc.Column("x", List.of())), "아래"),
                                new DetailDoc.Release("v1", LocalDate.of(2026, 12, 23), List.of("고침")),
                                new DetailDoc.Release(null, null, List.of("고침")),
                                new DetailDoc.Release("v0", null, List.of("고침")))));
    }

    @Test
    void 버전_2가_아니면_쓰지_않는다() {
        for (DetailDoc doc : List.of(
                new DetailDoc(DetailDoc.PARAGRAPHS_AND_FLOW, List.of()),
                new DetailDoc(1, List.of(DetailDoc.Section.of("t", List.of("가"), null))),
                new DetailDoc(3, List.of()))) {
            assertThatThrownBy(() -> DetailDocJson.write(doc)).isInstanceOf(IllegalArgumentException.class);
        }
    }
}
