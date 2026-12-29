package com.gitjoop.batch.detail;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.List;
import java.util.function.IntFunction;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.parallel.Execution;
import org.junit.jupiter.api.parallel.ExecutionMode;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

/** BE-129, BE-132: 소제목 찾기. 02-architecture.md §2.5 "긴 README의 뒤쪽" ①의 표와 규칙을 확인한다. */
@Execution(ExecutionMode.CONCURRENT)
class DocumentOutlineTest {

    /** 구역마다 {@code 단계 소제목}. 첫 소제목 앞 글은 {@code 0 }이다. */
    static List<String> outline(String text) {
        List<DocumentOutline.Section> sections = DocumentOutline.of(text).sections();
        assertTiles(text, sections);
        return sections.stream().map(s -> (s.level() + " " + s.title()).strip()).toList();
    }

    /** 구역은 글 전체를 빈틈도 겹침도 없이 나눈다. */
    static void assertTiles(String text, List<DocumentOutline.Section> sections) {
        int end = 0;
        for (DocumentOutline.Section section : sections) {
            assertThat(section.start()).isEqualTo(end);
            assertThat(section.bodyStart()).isBetween(section.start(), section.end());
            end = section.end();
        }
        assertThat(end).isEqualTo(text.length());
    }

    static List<String> bodies(String text) {
        return DocumentOutline.of(text).sections().stream()
                .map(s -> text.substring(s.bodyStart(), s.end()))
                .toList();
    }

    static List<String> hidden(String text) {
        return DocumentOutline.of(text).hidden().stream()
                .map(span -> text.substring(span.start(), span.end()))
                .toList();
    }

    // ── 모양과 단계 ──────────────────────────────────────────

    @Test
    void 우물정과_AsciiDoc_등호는_기호_개수가_단계다() {
        assertThat(outline("# 하나\n## 둘 ##\n###### 여섯\n== License\n====== 깊음 ======\n"))
                .containsExactly("1 하나", "2 둘", "6 여섯", "2 License", "6 깊음");
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "#제목",
                "####### 일곱",
                "= 문서 제목",
                "======= 일곱",
                "    # 코드",
                "\t# 코드",
                "글 # 아님",
                "==  ==",
                "##",
                "## "
            })
    void 소제목_모양이_아니면_찾지_않는다(String line) {
        assertThat(outline(line + "\n")).containsExactly("0");
    }

    @Test
    void 자리는_원래_글의_자리이고_본문은_소제목_다음_줄부터다() {
        String text = "앞글\r\n## 가 😀\r\n본문\r\n\r\n나\r\n---\r\n끝";

        assertThat(DocumentOutline.of(text).sections())
                .containsExactly(
                        new DocumentOutline.Section(0, 0, 4, 0, ""),
                        new DocumentOutline.Section(4, 13, 19, 2, "가 😀"),
                        new DocumentOutline.Section(19, 27, 28, 1, "나"));
        assertThat(bodies(text)).containsExactly("앞글\r\n", "본문\r\n\r\n", "끝");
    }

    @Test
    void 빈_글에는_구역이_없다() {
        assertThat(DocumentOutline.of("").sections()).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"=", "-", "~", "^", "\"", "#", "*", "+"})
    void 밑줄_소제목을_찾는다(String symbol) {
        assertThat(outline("License\n" + symbol.repeat(7) + "\n글\n")).containsExactly("1 License");
    }

    @Test
    void 밑줄_소제목의_단계는_그_글에서_처음_나온_차례다() {
        assertThat(outline("가\n---\n\n나\n===\n\n다\n~~~~\n\n라\n---\n\n마\n===\n"))
                .containsExactly("1 가", "2 나", "3 다", "1 라", "2 마");
    }

    @Test
    void 위아래_줄이_있는_rst_제목은_윗줄부터이고_밑줄만_있는_것과_다른_모양이다() {
        String text = "=======\n Title\n=======\n\nSecurity\n========\n글\n\n~~~~~~~\nLicense\n~~~~~~~\n글\n";

        assertThat(outline(text)).containsExactly("1 Title", "2 Security", "3 License");
        assertThat(bodies(text)).containsExactly("\n", "글\n\n", "글\n");
        assertThat(hidden(text)).isEmpty();
    }

    @Test
    void 앞_소제목의_밑줄_바로_아래_소제목도_찾고_겹치지_않는다() {
        assertThat(outline("AAA\n===\nBBB\n===\n글")).containsExactly("1 AAA", "1 BBB");
    }

    @ParameterizedTest
    @CsvSource({"=,true", "-,true", "~,false", "^,false", "*,false", "+,false"})
    void 제목보다_짧은_밑줄은_등호와_빼기만_된다(String symbol, boolean found) {
        assertThat(outline("Licenses\n" + symbol.repeat(7) + "\n")).containsExactly(found ? "1 Licenses" : "0");
        assertThat(outline("Licenses\n" + symbol.repeat(8) + "\n")).containsExactly("1 Licenses");
    }

    @ParameterizedTest
    @ValueSource(strings = {"두 줄\n문단", "| 표 |", "표 | 칸 |", "- 목록", "1. 목록", "> 인용", "<p>태그</p>", "***", "    코드", ""})
    void 문단_표_목록_인용_태그_아래의_줄은_밑줄이_아니다(String above) {
        assertThat(outline(above + "\n----------\n글\n")).containsExactly("0");
    }

    @Test
    void 우물정_소제목_아래의_가로줄은_소제목을_하나_더_만들지_않는다() {
        assertThat(outline("## License\n----------\n글\n")).containsExactly("2 License");
    }

    @Test
    void HTML_소제목은_여러_줄이어도_되고_숫자가_단계다() {
        assertThat(
                        outline(
                                "<div>\n<H2 align=\"center\">\n  <img src=\"a.png\">\n  Data &\n  privacy\n</H2>\n글\n<h6>끝</h6>"))
                .containsExactly("0", "2 Data & privacy", "6 끝");
    }

    @Test
    void HTML_소제목은_시작에서_1500자_안에_닫혀야_한다() {
        assertThat(outline("<h2>" + "x".repeat(1_491) + "</h2>")).hasSize(1).allMatch(s -> s.startsWith("2 x"));
        assertThat(outline("<h2>" + "x".repeat(1_492) + "</h2>")).containsExactly("0");
    }

    @Test
    void 닫히지_않은_HTML_소제목은_다음_소제목을_삼키지_않는다() {
        assertThat(outline("<h2>열림\n<h2>License</h2>\n<h3>다름</h2>\n")).containsExactly("0", "2 License");
    }

    @Test
    void summary는_가장_낮은_단계이고_details가_닫히면_앞_소제목으로_돌아간다() {
        String text = "## Privacy\n<details>\n<summary><h3>자세히</h3></summary>\n안\n</details>\n밖\n## 다음\n";

        assertThat(outline(text)).containsExactly("2 Privacy", "7 자세히", "2 Privacy", "2 다음");
        assertThat(bodies(text)).containsExactly("<details>\n", "\n안\n</details>", "\n밖\n", "");
    }

    @Test
    void 겹친_details는_바깥_summary로_돌아가고_안에서_소제목이_나오면_summary는_끝난다() {
        assertThat(outline("<summary>A</summary>a<summary>B</summary>b</details>a</details>밖"))
                .containsExactly("7 A", "7 B", "7 A", "0");
        assertThat(outline("<summary>A</summary>\n### 안\n글</details>\n밖")).containsExactly("7 A", "3 안");
    }

    @Test
    void 소제목의_글에서_태그_링크_주소_그림_꾸밈을_뺀다() {
        assertThat(outline("## **[Data](https://a.b/c)** ![로고](x.png) `use_it` <a name=\"x\"></a>  _now_ {#data}\n"))
                .containsExactly("2 Data use_it now");
        assertThat(outline("## [![배지](a.svg)](b) [License][l]\n")).containsExactly("2 License");
        assertThat(outline("## C#\n")).containsExactly("2 C#");
    }

    @ParameterizedTest
    @CsvSource({
        "Community &amp; Support,Community & Support",
        "A &amp;lt; B,A &lt; B",
        "Privacy&nbsp;Policy,Privacy Policy",
        "Privacy&#160;Policy,Privacy Policy",
        "&nbsp;Privacy &nbsp; Policy&nbsp;,Privacy Policy",
        "What&#39;s new,What's new",
        "What&#x2019;s new,What’s new",
        "A&#10;B,A B",
        "&lt;b&gt; tag,<b> tag",
        "A &#42;B&#42;,A *B*",
        "Pay in &dollar;1,Pay in $1",
        "**Q&amp;A** <b>[FAQ](x?a&amp;b)</b>,Q&A FAQ",
        "R&D &unknown; a&copy=b &;,R&D &unknown; a&copy=b &;"
    })
    void 소제목_이름의_문자_참조는_한_번만_글자로_바꾼다(String heading, String title) {
        assertThat(outline("## " + heading + "\n글\n")).containsExactly("2 " + title);
        assertThat(outline("<h3>" + heading + "</h3>\n글\n")).containsExactly("3 " + title);
        assertThat(outline(heading + "\n" + "=".repeat(60) + "\n글\n")).containsExactly("1 " + title);
    }

    @ParameterizedTest
    @CsvSource({
        "&#xD800;A,\uFFFDA",
        "A&#xDFFF;,A\uFFFD",
        "A&#55357;B,A\uFFFDB",
        "&#xD83D;&#xDE00;,\uFFFD\uFFFD",
        "A&#0;B,A\uFFFDB",
        "A&#x0;B,A\uFFFDB",
        "A&#x110000;B,A\uFFFDB",
        "&#x1F600; A,😀 A",
        "&#128512; 😀 &amp; 👨‍👩‍👧‍👦,😀 😀 & 👨‍👩‍👧‍👦",
        "&#xD7FF;&#xE000;,\uD7FF\uE000"
    })
    void 글자가_될_수_없는_문자_참조는_대체_문자가_된다(String heading, String title) {
        assertThat(outline("## " + heading + "\n글\n")).containsExactly("2 " + title);
    }

    @Test
    void 본문의_문자_참조는_그대로_둔다() {
        assertThat(bodies("## A &amp; B\nC &amp; D&nbsp;E\n")).containsExactly("C &amp; D&nbsp;E\n");
    }

    @Test
    void 글이_남지_않는_소제목도_앞_구역을_끝낸다() {
        assertThat(outline("## License\n글\n## ![로고](x.png)\n글\n")).containsExactly("2 License", "2");
    }

    // ── 울타리와 주석 ─────────────────────────────────────────

    @ParameterizedTest
    @ValueSource(
            strings = {
                "```bash\n# License\n<h2>A</h2>\nB\n===\n```\n",
                "~~~\n# License\n~~~\n",
                "````\n```\n# License\n````\n",
                "```\n# License\n`````\n",
                "- ```bash\n# License\n  ```\n",
                "<!--\n# License\n<h2>A</h2>\n-->\n"
            })
    void 닫힌_울타리와_여러_줄_주석_안에서는_찾지_않고_그_자리를_알려_준다(String block) {
        String text = "글\n" + block + "# 뒤\n";

        assertThat(outline(text)).containsExactly("0", "1 뒤");
        assertThat(hidden(text))
                .singleElement()
                .satisfies(span -> assertThat(span).contains("# License"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"```bash\n", "~~~\n", "````\n글\n```\n", "```\n글\n~~~\n", "```\n글\n```js\n", "<!-- 열림\n"})
    void 닫히지_않은_울타리와_주석_뒤의_소제목은_찾는다(String open) {
        assertThat(outline(open + "## License\n")).containsExactly("0", "2 License");
        assertThat(hidden(open + "## License\n")).isEmpty();
    }

    @Test
    void 울타리_안의_주석_기호와_주석_안의_울타리는_짝을_만들지_않는다() {
        assertThat(outline("```\n<!--\n```\n# 가\n<!--\n```\n-->\n# 나\n```\n# 다\n```\n"))
                .containsExactly("0", "1 가", "1 나");
    }

    @Test
    void 한_줄_안의_백틱_세_개는_울타리가_아니다() {
        assertThat(outline("```코드``` 글\n# License\n```코드```\n")).containsExactly("0", "1 License");
    }

    @Test
    void 물결_밑줄_소제목은_울타리로_보지_않는다() {
        assertThat(outline("Usage\n~~~~~\n글\n\nLicense\n~~~~~~~\n글\n")).containsExactly("1 Usage", "1 License");
    }

    // ── 처리 시간 ────────────────────────────────────────────

    static Stream<Arguments> hostileTexts() {
        return Stream.of(
                hostile("닫히지 않은 울타리", n -> "```js\n".repeat(n)),
                hostile("닫는 줄이 짧은 울타리", n -> "````` x\n".repeat(n) + "````\n"),
                hostile("닫히지 않은 물결 울타리", n -> "~~~ x\n".repeat(n)),
                hostile("닫히지 않은 주석", n -> "<!--\n".repeat(n)),
                hostile("한 줄의 닫히지 않은 주석", n -> "<!--".repeat(n)),
                hostile("닫힌 주석", n -> "<!-- a -->".repeat(n)),
                hostile("밑줄 소제목", n -> "가나\n---\n".repeat(n)),
                hostile("물결 밑줄 소제목", n -> "가나다라\n~~~~\n\n".repeat(n)),
                hostile("닫히지 않은 h2", n -> "<h2>".repeat(n)),
                hostile("꺾쇠가 닫히지 않은 h2", n -> "<h2 ".repeat(n)),
                hostile("닫힌 h2", n -> "<h2>a</h2>".repeat(n)),
                hostile("겹친 summary", n -> "<summary>a</summary>".repeat(n) + "</details>".repeat(n)),
                hostile("우물정 소제목", n -> "# a\n".repeat(n)),
                hostile("제목 속 대괄호", n -> "# " + "![[".repeat(n)),
                hostile("제목 속 소괄호", n -> "# " + "[a](".repeat(n)),
                hostile("제목 속 공백", n -> "# a" + " ".repeat(n) + "b"),
                hostile("제목 속 밑줄 문자", n -> "# a" + "_".repeat(n) + "b"),
                hostile("제목 속 우물정", n -> "# a" + " #".repeat(n) + "b"),
                hostile("제목 속 꺾쇠", n -> "# " + "<a ".repeat(n)),
                hostile("제목 속 문자 참조", n -> "# " + "&nbsp;".repeat(n)),
                hostile("제목 속 앰퍼샌드", n -> "# " + "&".repeat(n)),
                hostile("제목 속 닫히지 않은 문자 참조", n -> "# " + "&amp".repeat(n)),
                hostile("긴 가로줄", n -> "=".repeat(n) + "\n"),
                hostile("빈 줄", n -> "\n".repeat(n)),
                hostile("공백", n -> " ".repeat(n)));
    }

    static Arguments hostile(String name, IntFunction<String> text) {
        return Arguments.of(name, text);
    }

    /** 처음부터 다시 훑으면 40,000개에서 몇십 초가 걸리는 글들이다. 400,000개도 몇 초 안이어야 한다. */
    @ParameterizedTest(name = "{0}")
    @MethodSource("hostileTexts")
    @Timeout(60)
    void 짝이_없는_표시가_아주_많아도_길이에_비례해_끝난다(String name, IntFunction<String> hostile) {
        for (int count : new int[] {40_000, 400_000}) {
            String text = hostile.apply(count);
            long started = System.nanoTime();
            List<DocumentOutline.Section> sections = DocumentOutline.of(text).sections();
            Duration took = Duration.ofNanos(System.nanoTime() - started);
            assertThat(sections.getLast().end()).isEqualTo(text.length());
            assertThat(took).as("%s %d개", name, count).isLessThan(Duration.ofSeconds(5));
        }
    }
}
