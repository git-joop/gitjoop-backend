package com.gitjoop.batch.analyze;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.core.intro.DetailDoc;
import com.gitjoop.core.intro.DetailDocJson;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** BE-043 자세한 분석 응답 읽기·정리 (02-architecture.md §6.6 ③). */
class AnalysisOutputTest {

    static final boolean CHANGED = true;
    static final boolean UNCHANGED = false;

    static String response(String detail) {
        return """
                {"hook":"제목","oneLiner":"한 줄","easyExplanation":"쉽게","reason":null,"evidenceIds":[],"detail":%s}""".formatted(detail);
    }

    static String detail(String overview, String sections, String recent, String notes) {
        return """
                {"overview":%s,"sections":%s,"recentChanges":%s,"notes":%s}""".formatted(overview, sections, recent, notes);
    }

    static final String OVERVIEW = "{\"paragraphs\":[\"소개\"],\"flow\":null}";

    static DetailDoc doc(String detail, boolean hasChanges) {
        AnalysisOutput.Read read = AnalysisOutput.read(response(detail));
        assertThat(read.failure()).isNull();
        return read.output().detailWithin(hasChanges);
    }

    static List<String> titles(DetailDoc doc) {
        return doc.sections().stream().map(DetailDoc.Section::title).toList();
    }

    static String failure(String detail) {
        return AnalysisOutput.read(response(detail)).failure();
    }

    @Test
    void 소제목_이름과_순서는_첫_소제목_가운데_최근에_바뀐_점_알아_둘_점이다() {
        String d = detail(
                OVERVIEW,
                "[{\"title\":\"  어떻게 쓰나요 \",\"paragraphs\":[\"가\"],\"flow\":null},"
                        + "{\"title\":\"누가 쓰나요\",\"paragraphs\":[\"나\"],\"flow\":null}]",
                "{\"paragraphs\":[\"새 버전\"]}",
                "{\"paragraphs\":[\"베타\"]}");

        assertThat(titles(doc(d, CHANGED))).containsExactly("어떤 프로젝트인가요", "어떻게 쓰나요", "누가 쓰나요", "최근에 바뀐 점", "알아 둘 점");
    }

    @Test
    void 변화가_없으면_최근에_바뀐_점을_빼고_나머지는_같다() {
        String d = detail(
                OVERVIEW,
                "[{\"title\":\"어떻게 쓰나요\",\"paragraphs\":[\"가\"],\"flow\":null}]",
                "{\"paragraphs\":[\"새 버전\"]}",
                "{\"paragraphs\":[\"베타\"]}");

        DetailDoc changed = doc(d, CHANGED);
        DetailDoc unchanged = doc(d, UNCHANGED);

        assertThat(titles(unchanged)).containsExactly("어떤 프로젝트인가요", "어떻게 쓰나요", "알아 둘 점");
        assertThat(unchanged.sections())
                .containsExactlyElementsOf(changed.sections().stream()
                        .filter(s -> !s.title().equals("최근에 바뀐 점"))
                        .toList());
    }

    @Test
    void recentChanges와_notes가_null이면_넣지_않는다() {
        assertThat(titles(doc(detail(OVERVIEW, "[]", "null", "null"), CHANGED))).containsExactly("어떤 프로젝트인가요");
    }

    @Test
    void 문단_정리_공백만_버리고_빈_줄로_나누고_줄바꿈은_공백_하나로() {
        String paragraphs = "[\"  \", \"가\\n\\n나\", \"가\\n나\", \"다\\r\\n  \\r\\n라\", \"마\\r\\n바\", \"  사  \", \"\"]";
        String d = detail("{\"paragraphs\":" + paragraphs + ",\"flow\":null}", "[]", "null", "null");

        assertThat(doc(d, CHANGED).sections().getFirst())
                .isEqualTo(DetailDoc.Section.of("어떤 프로젝트인가요", List.of("가", "나", "가 나", "다", "라", "마 바", "사"), null));
    }

    @Test
    void 문단과_단계가_모두_없는_가운데_최근_알아_둘_점_소제목은_버린다() {
        String d = detail(
                OVERVIEW,
                "[{\"title\":\"빈 소제목\",\"paragraphs\":[\" \"],\"flow\":[{\"name\":\" \",\"description\":\"\"}]},"
                        + "{\"title\":\"남는 소제목\",\"paragraphs\":[\"가\"],\"flow\":null}]",
                "{\"paragraphs\":[]}",
                "{\"paragraphs\":[\"\\n\\n\"]}");

        assertThat(titles(doc(d, CHANGED))).containsExactly("어떤 프로젝트인가요", "남는 소제목");
    }

    @Test
    void 가운데_소제목_title이_비면_더_알아보기다() {
        String d = detail(OVERVIEW, "[{\"title\":\" \",\"paragraphs\":[\"가\"],\"flow\":null}]", "null", "null");

        assertThat(titles(doc(d, CHANGED))).containsExactly("어떤 프로젝트인가요", "더 알아보기");
    }

    @Test
    void 단계는_앞뒤_공백을_지우고_두_칸이_빈_단계는_버리며_모두_비면_흐름은_null로_저장된다() {
        String d = detail(
                "{\"paragraphs\":[\"소개\"],\"flow\":["
                        + "{\"name\":\" 설치 \",\"description\":\" `pip install x` \"},"
                        + "{\"name\":\" \",\"description\":\"\"},"
                        + "{\"name\":\"\",\"description\":\"설명만\"}]}",
                "[{\"title\":\"t\",\"paragraphs\":[\"가\"],\"flow\":[{\"name\":\"\",\"description\":\"  \"}]}]",
                "null",
                "null");

        DetailDoc doc = doc(d, CHANGED);

        assertThat(doc.sections().get(0).blocks())
                .containsExactly(
                        new DetailDoc.Paragraph("소개"),
                        new DetailDoc.Flow(List.of(
                                new DetailDoc.FlowStep("설치", "`pip install x`"), new DetailDoc.FlowStep("", "설명만"))));
        assertThat(doc.sections().get(1).blocks()).containsExactly(new DetailDoc.Paragraph("가"));
        assertThat(DetailDocJson.write(doc)).contains("{\"title\":\"t\",\"paragraphs\":[\"가\"],\"flow\":null}");
    }

    @Test
    void 첫_소제목은_단계만_있어도_된다() {
        String d =
                detail("{\"paragraphs\":[],\"flow\":[{\"name\":\"설치\",\"description\":\"\"}]}", "[]", "null", "null");

        assertThat(doc(d, CHANGED).sections().getFirst())
                .isEqualTo(DetailDoc.Section.of("어떤 프로젝트인가요", List.of(), List.of(new DetailDoc.FlowStep("설치", ""))));
    }

    @Test
    void 꾸밈_표시와_HTML_모양_글자는_그대로_둔다() {
        String d = detail(
                "{\"paragraphs\":[\"**v2** <script>x</script> `a`\"],\"flow\":null}",
                "[{\"title\":\"**굵은** 제목\",\"paragraphs\":[\"<b>가</b>\"],\"flow\":null}]",
                "null",
                "null");

        DetailDoc doc = doc(d, CHANGED);

        assertThat(doc.sections().get(0).blocks())
                .containsExactly(new DetailDoc.Paragraph("**v2** <script>x</script> `a`"));
        assertThat(doc.sections().get(1).title()).isEqualTo("**굵은** 제목");
        assertThat(DetailDocJson.read(DetailDocJson.write(doc))).contains(doc);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '\'', textBlock = """
            "줄글"                                                                                                       | detail
            null                                                                                                         | detail
            []                                                                                                           | detail
            {"sections":[],"recentChanges":null,"notes":null}                                                            | detail.overview
            {"overview":null,"sections":[],"recentChanges":null,"notes":null}                                            | detail.overview
            {"overview":{"paragraphs":[],"flow":null},"sections":[],"recentChanges":null,"notes":null}                   | detail.overview
            {"overview":{"paragraphs":[" "],"flow":[]},"sections":[],"recentChanges":null,"notes":null}                  | detail.overview
            {"overview":{"paragraphs":"글","flow":null},"sections":[],"recentChanges":null,"notes":null}                 | detail.overview.paragraphs
            {"overview":{"paragraphs":[1],"flow":null},"sections":[],"recentChanges":null,"notes":null}                  | detail.overview.paragraphs
            {"overview":{"paragraphs":["가"],"flow":"x"},"sections":[],"recentChanges":null,"notes":null}                | detail.overview.flow
            {"overview":{"paragraphs":["가"]},"sections":[],"recentChanges":null,"notes":null}                           | detail.overview.flow
            {"overview":{"paragraphs":["가"],"flow":[{"name":"n"}]},"sections":[],"recentChanges":null,"notes":null}     | detail.overview.flow[0].description
            {"overview":{"paragraphs":["가"],"flow":null},"sections":{},"recentChanges":null,"notes":null}               | detail.sections
            {"overview":{"paragraphs":["가"],"flow":null},"sections":[{"title":"a","paragraphs":["b"],"flow":null},{"paragraphs":["b"],"flow":null}],"recentChanges":null,"notes":null} | detail.sections[1].title
            {"overview":{"paragraphs":["가"],"flow":null},"sections":[{"title":"a","paragraphs":["b"],"flow":{}}],"recentChanges":null,"notes":null} | detail.sections[0].flow
            {"overview":{"paragraphs":["가"],"flow":null},"sections":[],"recentChanges":"x","notes":null}                | detail.recentChanges
            {"overview":{"paragraphs":["가"],"flow":null},"sections":[],"recentChanges":{"paragraphs":[null]},"notes":null} | detail.recentChanges.paragraphs
            {"overview":{"paragraphs":["가"],"flow":null},"sections":[],"recentChanges":null,"notes":"x"}                | detail.notes
            {"overview":{"paragraphs":["가"],"flow":null},"sections":[],"recentChanges":null}                            | detail.notes
            """)
    void detail_형식이_틀리면_처음_걸린_칸_경로로_실패한다(String detail, String path) {
        assertThat(failure(detail)).isEqualTo("detail 형식이 아님 (" + path + ")");
    }

    @Test
    void detail이_없으면_detail_형식_오류다() {
        assertThat(AnalysisOutput.read("""
                {"hook":"제목","oneLiner":"한 줄","easyExplanation":"쉽게","reason":null,"evidenceIds":[]}""").failure()).isEqualTo("detail 형식이 아님 (detail)");
    }
}
