package com.gitjoop.batch.analyze;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.core.intro.DetailDoc;
import com.gitjoop.core.intro.DetailDocJson;
import java.time.LocalDate;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** BE-043·BE-123 자세한 분석 응답 읽기·정리 (02-architecture.md §6.6 ③). */
class AnalysisOutputTest {

    static final boolean CHANGED = true;
    static final boolean UNCHANGED = false;

    static String response(String detail) {
        return """
                {"hook":"제목","oneLiner":"한 줄","easyExplanation":"쉽게","reason":null,"detail":%s}""".formatted(detail);
    }

    static String detail(String overview, String sections, String extras, String recent, String notes) {
        return """
                {"overview":%s,"sections":%s,"extras":%s,"recentChanges":%s,"who":[],"notes":%s}""".formatted(overview, sections, extras, recent, notes);
    }

    static String withWho(String detail, String who) {
        return detail.replace("\"who\":[]", "\"who\":" + who);
    }

    static final String OVERVIEW = "[\"소개\"]";

    /** 기능 소제목 하나에 블록만 넣은 detail. */
    static String blocks(String blocks) {
        return detail(OVERVIEW, "[{\"title\":\"기능\",\"blocks\":[" + blocks + "]}]", "[]", "[]", "[]");
    }

    static DetailDoc doc(String detail, boolean hasChanges) {
        AnalysisOutput.Read read = AnalysisOutput.read(response(detail));
        assertThat(read.failure()).isNull();
        return read.output().detailWithin(hasChanges);
    }

    /** 기능 소제목의 블록. 소제목이 버려졌으면 빈 목록. */
    static List<DetailDoc.Block> featureBlocks(String blocks) {
        return doc(blocks(blocks), CHANGED).sections().stream()
                .filter(section -> section.title().equals("기능"))
                .flatMap(section -> section.blocks().stream())
                .toList();
    }

    static List<String> titles(DetailDoc doc) {
        return doc.sections().stream().map(DetailDoc.Section::title).toList();
    }

    static String failure(String detail) {
        return AnalysisOutput.read(response(detail)).failure();
    }

    static final String FULL = detail(
            OVERVIEW,
            "[{\"title\":\"  봇에게\\n맡겨요 \",\"blocks\":[{\"type\":\"paragraph\",\"text\":\"가\"}]},"
                    + "{\"title\":\"둘째\",\"blocks\":[{\"type\":\"list\",\"items\":[\"나\"]}]}]",
            "[\"작은 기능\"]",
            "[{\"version\":\"v2\",\"date\":\"2026-12-23\",\"items\":[\"새 버전\"]}]",
            "[\"베타\"]");

    // ── 소제목 ─────────────────────────────────────────────

    @Test
    void 소제목_이름과_순서는_첫_소제목_기능_이런_것도_돼요_최근에_바뀐_점_알아_둘_점이고_버전은_2다() {
        DetailDoc doc = doc(FULL, CHANGED);

        assertThat(doc.version()).isEqualTo(2);
        assertThat(titles(doc)).containsExactly("어떤 프로젝트인가요", "봇에게 맡겨요", "둘째", "이런 것도 돼요", "최근에 바뀐 점", "알아 둘 점");
        assertThat(doc.sections())
                .extracting(DetailDoc.Section::blocks)
                .containsExactly(
                        List.of(new DetailDoc.Paragraph("소개")),
                        List.of(new DetailDoc.Paragraph("가")),
                        List.of(new DetailDoc.Items(List.of("나"))),
                        List.of(new DetailDoc.Items(List.of("작은 기능"))),
                        List.of(new DetailDoc.Release("v2", LocalDate.of(2026, 12, 23), List.of("새 버전"))),
                        List.of(new DetailDoc.Items(List.of("베타"))));
    }

    @Test
    void 변화가_없으면_최근에_바뀐_점을_빼고_나머지는_같다() {
        DetailDoc changed = doc(FULL, CHANGED);
        DetailDoc unchanged = doc(FULL, UNCHANGED);

        assertThat(titles(unchanged)).containsExactly("어떤 프로젝트인가요", "봇에게 맡겨요", "둘째", "이런 것도 돼요", "알아 둘 점");
        assertThat(unchanged.sections())
                .containsExactlyElementsOf(changed.sections().stream()
                        .filter(s -> !s.title().equals("최근에 바뀐 점"))
                        .toList());
    }

    // ── 누구에게 맞나요 (BE-131, 02-architecture.md §6.6) ──

    @Test
    void BE_131_누구에게_맞나요는_최근에_바뀐_점과_알아_둘_점_사이이고_문단으로_저장된다() {
        DetailDoc doc = doc(withWho(FULL, "[\" 운영하는\\n팀에 맞아요 \",\"\",\"둘째\\n\\n셋째\"]"), CHANGED);

        assertThat(doc.version()).isEqualTo(2);
        assertThat(titles(doc))
                .containsExactly("어떤 프로젝트인가요", "봇에게 맡겨요", "둘째", "이런 것도 돼요", "최근에 바뀐 점", "누구에게 맞나요", "알아 둘 점");
        assertThat(doc.sections().get(5).blocks())
                .containsExactly(
                        new DetailDoc.Paragraph("운영하는 팀에 맞아요"),
                        new DetailDoc.Paragraph("둘째"),
                        new DetailDoc.Paragraph("셋째"));
        assertThat(DetailDocJson.read(DetailDocJson.write(doc))).contains(doc);
    }

    @Test
    void BE_131_알아_둘_점이_비면_누구에게_맞나요가_맨_끝이고_변화가_없어도_남는다() {
        String noNotes = withWho(detail(OVERVIEW, "[]", "[]", "[]", "[]"), "[\"팀에 맞아요\"]");

        assertThat(titles(doc(noNotes, CHANGED))).containsExactly("어떤 프로젝트인가요", "누구에게 맞나요");
        assertThat(titles(doc(withWho(FULL, "[\"팀에 맞아요\"]"), UNCHANGED)))
                .containsExactly("어떤 프로젝트인가요", "봇에게 맡겨요", "둘째", "이런 것도 돼요", "누구에게 맞나요", "알아 둘 점");
    }

    @Test
    void 빈_배열이나_공백뿐인_소제목은_넣지_않는다() {
        assertThat(titles(doc(detail(OVERVIEW, "[]", "[]", "[]", "[]"), CHANGED)))
                .containsExactly("어떤 프로젝트인가요");
        assertThat(titles(doc(
                        detail(
                                OVERVIEW,
                                "[{\"title\":\"빈 소제목\",\"blocks\":[]},"
                                        + "{\"title\":\"남는 소제목\",\"blocks\":[{\"type\":\"paragraph\",\"text\":\"가\"}]}]",
                                "[\" \"]",
                                "[{\"version\":\"v1\",\"date\":\"\",\"items\":[\" \"]}]",
                                "[\"\\n\\n\"]"),
                        CHANGED)))
                .containsExactly("어떤 프로젝트인가요", "남는 소제목");
    }

    @Test
    void 기능_소제목_title이_비면_더_알아보기다() {
        String d = detail(
                OVERVIEW, "[{\"title\":\" \",\"blocks\":[{\"type\":\"paragraph\",\"text\":\"가\"}]}]", "[]", "[]", "[]");

        assertThat(titles(doc(d, CHANGED))).containsExactly("어떤 프로젝트인가요", "더 알아보기");
    }

    // ── 블록 ───────────────────────────────────────────────

    @Test
    void 블록은_보낸_순서대로_남는다() {
        assertThat(featureBlocks("""
                {"type":"code","text":"$ x"},
                {"type":"paragraph","text":"앞"},
                {"type":"columns","style":"link","caption":" 위 ","columns":[{"name":" a ","lines":[" b ",""]}],"result":"아래"},
                {"type":"paragraph","text":"뒤"},
                {"type":"flow","steps":[{"name":"n","description":"d"}]},
                {"type":"list","items":["하나"," ","둘"]}"""))
                .containsExactly(
                        new DetailDoc.Code("$ x"),
                        new DetailDoc.Paragraph("앞"),
                        new DetailDoc.Columns(true, "위", List.of(new DetailDoc.Column("a", List.of("b"))), "아래"),
                        new DetailDoc.Paragraph("뒤"),
                        new DetailDoc.Flow(List.of(new DetailDoc.FlowStep("n", "d"))),
                        new DetailDoc.Items(List.of("하나", "둘")));
    }

    @Test
    void 문단만_빈_줄에서_나누고_다른_글의_줄바꿈은_공백_하나가_된다() {
        String d = detail(
                "[\"  \", \"가\\n\\n나\", \"가\\n나\", \"다\\r\\n  \\r\\n라\", \"마 \\r\\n  바\", \"  사  \", \"\"]",
                "[{\"title\":\"기능\",\"blocks\":[{\"type\":\"paragraph\",\"text\":\"a\\n\\n\\nb\\nc\"},"
                        + "{\"type\":\"list\",\"items\":[\"d\\n\\ne\"]}]}]",
                "[]",
                "[]",
                "[]");

        DetailDoc doc = doc(d, CHANGED);

        assertThat(doc.sections().getFirst())
                .isEqualTo(DetailDoc.Section.of("어떤 프로젝트인가요", List.of("가", "나", "가 나", "다", "라", "마 바", "사"), null));
        assertThat(doc.sections().get(1).blocks())
                .containsExactly(
                        new DetailDoc.Paragraph("a"),
                        new DetailDoc.Paragraph("b c"),
                        new DetailDoc.Items(List.of("d e")));
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "{\"type\":\"paragraph\",\"text\":\" \\n \"}",
                "{\"type\":\"list\",\"items\":[]}",
                "{\"type\":\"list\",\"items\":[\" \"]}",
                "{\"type\":\"flow\",\"steps\":[]}",
                "{\"type\":\"flow\",\"steps\":[{\"name\":\" \",\"description\":\"\"}]}",
                "{\"type\":\"columns\",\"style\":\"compare\",\"caption\":\"위\",\"columns\":[],\"result\":\"아래\"}",
                "{\"type\":\"columns\",\"style\":\"link\",\"caption\":\"위\",\"columns\":[{\"name\":\"\",\"lines\":[\" \"]}],\"result\":\"\"}",
                "{\"type\":\"code\",\"text\":\"\\n  \\n\"}",
                "{\"type\":\"code\",\"text\":\"```\\n```\"}"
            })
    void 남은_글이_없는_블록과_그런_블록뿐인_소제목은_버린다(String block) {
        assertThat(titles(doc(blocks(block), CHANGED))).containsExactly("어떤 프로젝트인가요");
    }

    @Test
    void 단계와_칸은_이름과_내용이_모두_빈_것만_버린다() {
        assertThat(featureBlocks("""
                {"type":"flow","steps":[{"name":" 설치 ","description":" `pip install x` "},
                  {"name":" ","description":""},{"name":"","description":"설명만"},{"name":"이름만","description":""}]},
                {"type":"columns","style":"compare","caption":" ","columns":[
                  {"name":"이름만","lines":[]},{"name":"","lines":["내용만"]},{"name":"","lines":[]}],"result":""}"""))
                .containsExactly(
                        new DetailDoc.Flow(List.of(
                                new DetailDoc.FlowStep("설치", "`pip install x`"),
                                new DetailDoc.FlowStep("", "설명만"),
                                new DetailDoc.FlowStep("이름만", ""))),
                        new DetailDoc.Columns(
                                false,
                                null,
                                List.of(
                                        new DetailDoc.Column("이름만", List.of()),
                                        new DetailDoc.Column("", List.of("내용만"))),
                                null));
    }

    /** 개수는 프롬프트로만 부탁하고 서버는 검사하지 않는다 (DEC-14, 02 §6.6 ①). */
    @ParameterizedTest
    @ValueSource(ints = {1, 4, 6})
    void 나란히_놓는_그림의_칸_수는_검사하지_않고_그대로_둔다(int count) {
        String columns = String.join(",", Collections.nCopies(count, "{\"name\":\"a\",\"lines\":[\"b\"]}"));

        assertThat(featureBlocks("{\"type\":\"columns\",\"style\":\"link\",\"caption\":\"\",\"columns\":[" + columns
                        + "],\"result\":\"\"}"))
                .singleElement()
                .isInstanceOfSatisfying(
                        DetailDoc.Columns.class, c -> assertThat(c.columns()).hasSize(count));
    }

    @Test
    void 예시_상자는_앞뒤_빈_줄과_울타리만_지우고_들여쓰기와_줄바꿈을_둔다() {
        assertThat(featureBlocks("""
                {"type":"code","text":"\\n  \\n  $ x\\n\\n    y  \\n\\n"},
                {"type":"code","text":"\\n```bash\\n$ x\\r\\n  y\\n```\\n"},
                {"type":"code","text":"```\\n끝 울타리 없음"},
                {"type":"code","text":"앞\\n```\\n안\\n```"}"""))
                .containsExactly(
                        new DetailDoc.Code("  $ x\n\n    y  "),
                        new DetailDoc.Code("$ x\n  y"),
                        new DetailDoc.Code("```\n끝 울타리 없음"),
                        new DetailDoc.Code("앞\n```\n안\n```"));
    }

    @Test
    void 종류와_모양은_대소문자를_가리지_않는다() {
        assertThat(featureBlocks("""
                {"type":"Paragraph","text":"가"},
                {"type":"COLUMNS","style":"Link","caption":"","columns":[{"name":"a","lines":[]}],"result":""}"""))
                .containsExactly(
                        new DetailDoc.Paragraph("가"),
                        new DetailDoc.Columns(true, null, List.of(new DetailDoc.Column("a", List.of())), null));
    }

    @Test
    void 최근에_바뀐_점의_날짜가_yyyy_MM_dd가_아니면_비우고_판_이름이_없으면_비운다() {
        String d = detail(OVERVIEW, "[]", "[]", """
                [{"version":" v3 ","date":" 2026-12-23 ","items":["가"," "]},
                 {"version":"","date":"","items":["나"]},
                 {"version":"v1","date":"12/23","items":["다"]},
                 {"version":"v0","date":"2026-02-30","items":["라"]}]""", "[]");

        assertThat(doc(d, CHANGED).sections().getLast().blocks())
                .containsExactly(
                        new DetailDoc.Release("v3", LocalDate.of(2026, 12, 23), List.of("가")),
                        new DetailDoc.Release(null, null, List.of("나")),
                        new DetailDoc.Release("v1", null, List.of("다")),
                        new DetailDoc.Release("v0", null, List.of("라")));
    }

    // ── 최근에 바뀐 점의 순서 (BE-125) ───────────────────────

    static DetailDoc.Release release(String version, String date, String... items) {
        return new DetailDoc.Release(version, date == null ? null : LocalDate.parse(date), List.of(items));
    }

    static List<DetailDoc.Block> recentChanges(String recent) {
        return doc(detail(OVERVIEW, "[]", "[]", recent, "[]"), CHANGED).sections().stream()
                .filter(section -> section.title().equals("최근에 바뀐 점"))
                .flatMap(section -> section.blocks().stream())
                .toList();
    }

    @Test
    void BE_125_최근에_바뀐_점은_버전_이름과_상관없이_날짜가_늦은_것부터다() {
        assertThat(recentChanges("""
                [{"version":"v3.11.0","date":"2026-07-06","items":["가"]},
                 {"version":"v9.0.0","date":"2026-06-30","items":["나"]},
                 {"version":"v3.11.1","date":"2026-08-08","items":["다"]}]"""))
                .containsExactly(
                        release("v3.11.1", "2026-08-08", "다"),
                        release("v3.11.0", "2026-07-06", "가"),
                        release("v9.0.0", "2026-06-30", "나"));
    }

    @Test
    void BE_125_날짜가_없거나_읽히지_않으면_보낸_순서대로_맨_뒤이고_글이_없는_버전은_빠진다() {
        assertThat(recentChanges("""
                [{"version":"없는 날짜","date":"2026-02-30","items":["가"]},
                 {"version":"v1","date":"2026-06-30","items":["나"]},
                 {"version":"빈 날짜","date":"","items":["다"]},
                 {"version":"글 없음","date":"2026-12-01","items":[" "]},
                 {"version":"한 자리","date":"2026-7-6","items":["라"]},
                 {"version":"날짜 없는 글 없음","date":"","items":[]},
                 {"version":"v2","date":" 2026-08-08 ","items":["마"]},
                 {"version":"a","date":"12/23","items":["바"]}]"""))
                .containsExactly(
                        release("v2", "2026-08-08", "마"),
                        release("v1", "2026-06-30", "나"),
                        release("없는 날짜", null, "가"),
                        release("빈 날짜", null, "다"),
                        release("한 자리", null, "라"),
                        release("a", null, "바"));
    }

    @Test
    void BE_125_날짜가_같으면_보낸_순서이고_같은_버전이_두_번_와도_모두_남으며_items_순서도_그대로다() {
        assertThat(recentChanges("""
                [{"version":"v1","date":"2026-07-06","items":["하","가","나"]},
                 {"version":"v2","date":"2026-07-06","items":["다"]},
                 {"version":"v3","date":"2026-08-08","items":["라"]},
                 {"version":"v1","date":"2026-07-06","items":["마"]},
                 {"version":"v1","date":"2026-07-06","items":["마"]}]"""))
                .containsExactly(
                        release("v3", "2026-08-08", "라"),
                        release("v1", "2026-07-06", "하", "가", "나"),
                        release("v2", "2026-07-06", "다"),
                        release("v1", "2026-07-06", "마"),
                        release("v1", "2026-07-06", "마"));
    }

    static final String OUT_OF_ORDER = detail(
            "[\"2026-01-01\",\"2026-03-03\",\"2026-02-02\"]",
            "[{\"title\":\"나\",\"blocks\":[{\"type\":\"list\",\"items\":[\"2026-01-01\",\"2026-02-02\"]},"
                    + "{\"type\":\"paragraph\",\"text\":\"2026-03-03\"}]},"
                    + "{\"title\":\"가\",\"blocks\":[{\"type\":\"code\",\"text\":\"x\"}]}]",
            "[\"2026-01-01\",\"2026-03-03\",\"2026-02-02\"]",
            "[{\"version\":\"v1\",\"date\":\"2026-01-01\",\"items\":[\"옛것\"]},"
                    + "{\"version\":\"v2\",\"date\":\"2026-02-02\",\"items\":[\"새것\"]}]",
            "[\"나\",\"다\",\"가\"]");

    @Test
    void BE_125_다른_소제목의_블록과_항목은_보낸_순서_그대로다() {
        DetailDoc doc = doc(OUT_OF_ORDER, CHANGED);

        assertThat(titles(doc)).containsExactly("어떤 프로젝트인가요", "나", "가", "이런 것도 돼요", "최근에 바뀐 점", "알아 둘 점");
        assertThat(doc.sections())
                .extracting(DetailDoc.Section::blocks)
                .containsExactly(
                        List.of(
                                new DetailDoc.Paragraph("2026-01-01"),
                                new DetailDoc.Paragraph("2026-03-03"),
                                new DetailDoc.Paragraph("2026-02-02")),
                        List.of(
                                new DetailDoc.Items(List.of("2026-01-01", "2026-02-02")),
                                new DetailDoc.Paragraph("2026-03-03")),
                        List.of(new DetailDoc.Code("x")),
                        List.of(new DetailDoc.Items(List.of("2026-01-01", "2026-03-03", "2026-02-02"))),
                        List.of(release("v2", "2026-02-02", "새것"), release("v1", "2026-01-01", "옛것")),
                        List.of(new DetailDoc.Items(List.of("나", "다", "가"))));
    }

    @Test
    void BE_125_변화가_없는_입력이면_순서가_섞인_최근에_바뀐_점도_저장하지_않는다() {
        DetailDoc doc = doc(OUT_OF_ORDER, UNCHANGED);

        assertThat(titles(doc)).containsExactly("어떤 프로젝트인가요", "나", "가", "이런 것도 돼요", "알아 둘 점");
        assertThat(DetailDocJson.write(doc)).doesNotContain("release", "옛것", "새것");
    }

    /** 저장된 글을 읽는 쪽(DetailDocJson)도 날짜로 읽는 글자와 날짜 없음으로 두는 글자가 같다. */
    @ParameterizedTest
    @ValueSource(
            strings = {"2026-07-06", "2028-02-29", "2026-02-29", "2026-02-30", "2026-7-6", "2026/07/06", "20260706", ""
            })
    void BE_125_날짜로_읽는_기준은_저장된_글을_읽는_쪽과_같다(String date) {
        DetailDoc read = DetailDocJson.read("""
                {"version":2,"sections":[{"title":"최근에 바뀐 점","blocks":[
                  {"type":"release","version":"v1","date":"%s","items":["가"]}]}]}""".formatted(date)).orElseThrow();

        assertThat(recentChanges("[{\"version\":\"v1\",\"date\":\"" + date + "\",\"items\":[\"가\"]}]"))
                .isEqualTo(read.sections().getFirst().blocks());
    }

    @Test
    void 꾸밈_표시와_HTML_모양_글자는_그대로_둔다() {
        String d = detail(
                "[\"**v2** <script>x</script> `a`\"]",
                "[{\"title\":\"**굵은** 제목\",\"blocks\":[{\"type\":\"paragraph\",\"text\":\"<b>가</b>\"}]}]",
                "[]",
                "[]",
                "[]");

        DetailDoc doc = doc(d, CHANGED);

        assertThat(doc.sections().get(0).blocks())
                .containsExactly(new DetailDoc.Paragraph("**v2** <script>x</script> `a`"));
        assertThat(doc.sections().get(1).title()).isEqualTo("**굵은** 제목");
        assertThat(DetailDocJson.read(DetailDocJson.write(doc))).contains(doc);
    }

    // ── 형식 오류 ──────────────────────────────────────────

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '\'', textBlock = """
            "줄글"                                                                                       | detail
            null                                                                                         | detail
            []                                                                                           | detail
            {"sections":[],"extras":[],"recentChanges":[],"notes":[]}                                    | detail.overview
            {"overview":null,"sections":[],"extras":[],"recentChanges":[],"notes":[]}                    | detail.overview
            {"overview":[],"sections":[],"extras":[],"recentChanges":[],"notes":[]}                      | detail.overview
            {"overview":[" "],"sections":[],"extras":[],"recentChanges":[],"notes":[]}                   | detail.overview
            {"overview":[1],"sections":[],"extras":[],"recentChanges":[],"notes":[]}                     | detail.overview
            {"overview":{"paragraphs":["가"],"flow":null},"sections":[],"recentChanges":null,"notes":null} | detail.overview
            {"overview":["가"],"sections":{},"extras":[],"recentChanges":[],"notes":[]}                  | detail.sections
            {"overview":["가"],"sections":["x"],"extras":[],"recentChanges":[],"notes":[]}               | detail.sections[0]
            {"overview":["가"],"sections":[{"title":"a","blocks":[]},{"blocks":[]}],"extras":[],"recentChanges":[],"notes":[]} | detail.sections[1].title
            {"overview":["가"],"sections":[{"title":"a"}],"extras":[],"recentChanges":[],"notes":[]}     | detail.sections[0].blocks
            {"overview":["가"],"sections":[],"recentChanges":[],"notes":[]}                              | detail.extras
            {"overview":["가"],"sections":[],"extras":[],"recentChanges":null,"notes":[]}                | detail.recentChanges
            {"overview":["가"],"sections":[],"extras":[],"recentChanges":[{"date":"","items":[]}],"notes":[]} | detail.recentChanges[0].version
            {"overview":["가"],"sections":[],"extras":[],"recentChanges":[{"version":"","items":[]}],"notes":[]} | detail.recentChanges[0].date
            {"overview":["가"],"sections":[],"extras":[],"recentChanges":[{"version":"","date":""}],"notes":[]} | detail.recentChanges[0].items
            {"overview":["가"],"sections":[],"extras":[],"recentChanges":[],"notes":[]}                  | detail.who
            {"overview":["가"],"sections":[],"extras":[],"recentChanges":[],"who":null,"notes":[]}       | detail.who
            {"overview":["가"],"sections":[],"extras":[],"recentChanges":[],"who":"글","notes":[]}       | detail.who
            {"overview":["가"],"sections":[],"extras":[],"recentChanges":[],"who":[1],"notes":[]}        | detail.who
            {"overview":["가"],"sections":[],"extras":[],"recentChanges":[],"who":[],"notes":"x"}        | detail.notes
            {"overview":["가"],"sections":[],"extras":[],"recentChanges":[],"who":[]}                    | detail.notes
            """)
    void detail_형식이_틀리면_처음_걸린_칸_경로로_실패한다(String detail, String path) {
        assertThat(failure(detail)).isEqualTo("detail 형식이 아님 (" + path + ")");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '\'', textBlock = """
            "글"                                                                              |
            {"text":"가"}                                                                     | .type
            {"type":"table","text":"가"}                                                      | .type
            {"type":"release","version":"","date":"","items":[]}                              | .type
            {"type":"paragraph"}                                                              | .text
            {"type":"paragraph","text":1}                                                     | .text
            {"type":"list"}                                                                   | .items
            {"type":"list","items":[1]}                                                       | .items
            {"type":"flow","steps":null}                                                      | .steps
            {"type":"flow","steps":["x"]}                                                     | .steps[0]
            {"type":"flow","steps":[{"name":"n","description":"d"},{"name":"n"}]}             | .steps[1].description
            {"type":"columns","caption":"","columns":[],"result":""}                          | .style
            {"type":"columns","style":"grid","caption":"","columns":[],"result":""}           | .style
            {"type":"columns","style":"link","caption":null,"columns":[],"result":""}         | .caption
            {"type":"columns","style":"link","caption":"","result":""}                        | .columns
            {"type":"columns","style":"link","caption":"","columns":[{"name":"a"}],"result":""} | .columns[0].lines
            {"type":"columns","style":"link","caption":"","columns":[]}                       | .result
            {"type":"code"}                                                                   | .text
            """)
    void 블록이_틀리면_몇_번째_블록의_어느_칸인지_알려_준다(String block, String path) {
        assertThat(failure(blocks("{\"type\":\"paragraph\",\"text\":\"앞\"}," + block)))
                .isEqualTo("detail 형식이 아님 (detail.sections[0].blocks[1]" + (path == null ? "" : path) + ")");
    }

    @Test
    void detail이_없으면_detail_형식_오류다() {
        assertThat(AnalysisOutput.read("""
                {"hook":"제목","oneLiner":"한 줄","easyExplanation":"쉽게","reason":null}""").failure()).isEqualTo("detail 형식이 아님 (detail)");
    }
}
