package com.gitjoop.batch.describe;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.batch.analyze.AnalysisInput;
import com.gitjoop.batch.analyze.AnalysisPrompt;
import com.gitjoop.batch.analyze.ReturnInput;
import com.gitjoop.batch.detail.ChangelogEntries;
import com.gitjoop.batch.llm.LlmRequest;
import com.gitjoop.batch.llm.PromptParts;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/** BE-140(DEC-56): AI에 보내는 네 요청이 "저장소"라고 쓰게 하고, 지침 자신도 "저장소"라고 쓴다 (04-ui-design.md §8.5). */
public class RepoWordPromptTest {

    public static final List<String> STORAGE_WORD_LINES = List.of(
            "- \"레포\"라고 쓰지 말고 \"저장소\"라고 써. \"모노레포\" 같은 기술 용어와 owner/name 꼴의 이름, 명령은 그대로 둬.",
            "  - 한 문장에 \"저장소\"를 되풀이하지 마. \"이 도구\", \"이 앱\", \"이 스킬 모음\"처럼 종류로 말하는 편이 자연스러우면 그렇게 써.",
            "  - 데이터를 저장하는 곳으로 읽힐 수 있으면 \"GitHub 저장소\"라고 쓰거나 다른 말로 풀어 써. 예: \"올리면 이 저장소로 동기화돼요\" → \"올리면 GitHub 저장소로 동기화돼요\"");

    static final String JUDGE_REASON_LINE = "- reason: 판단 이유 한 줄. 해요체로. \"레포\"가 아니라 \"저장소\"라고 써.";

    private static final int MAX_INPUT_CHARS = 1_000;
    private static final String LONG_README = "가".repeat(998) + "\n\n## License\n\nMIT\n";
    private static final LocalDate RUN_DATE = LocalDate.of(2026, 12, 13);
    private static final AnalysisInput.ReleaseNote RELEASE =
            new AnalysisInput.ReleaseNote("v1", "첫 릴리스", Instant.parse("2026-12-10T00:00:00Z"), "릴리스 글");

    private static final Pattern OUTSIDE_TEXT = Pattern.compile("<(\\w+)[^>\\n]*>\\n.*?\\n</\\1>", Pattern.DOTALL);

    private final AnalysisPrompt analysis = new AnalysisPrompt(MAX_INPUT_CHARS);
    private final DescribePrompt describe = new DescribePrompt(MAX_INPUT_CHARS);

    private final LlmRequest fullIntro = analysis.request(intro(true));
    private final LlmRequest firstIntro = analysis.request(intro(false));
    private final LlmRequest returnIntro = analysis.request(returned(true));
    private final LlmRequest returnWithoutDescription = analysis.request(returned(false));
    private final LlmRequest rewrite = describe.describe(describeInput(true));
    private final LlmRequest firstDescription = describe.describe(describeInput(false));
    private final LlmRequest judge = describe.judge("octo/cat", "+새 줄", DescribePromptClipTest.CURRENT);

    @Test
    void 세_글쓰기_요청에_저장소라고_쓰는_규칙이_한_번씩_있고_판단_요청에는_reason_줄만_있다() {
        for (LlmRequest request : List.of(fullIntro, returnIntro, rewrite)) {
            for (String line : STORAGE_WORD_LINES) {
                assertThat(request.systemPrompt()).containsOnlyOnce("\n" + line + "\n");
            }
            assertThat(request.systemPrompt()).doesNotContain(JUDGE_REASON_LINE);
        }
        assertThat(PromptParts.READER_RULE).endsWith("\n" + String.join("\n", STORAGE_WORD_LINES) + "\n");
        assertThat(judge.systemPrompt()).containsOnlyOnce("\n" + JUDGE_REASON_LINE + "\n");
        for (String line : STORAGE_WORD_LINES) {
            assertThat(judge.systemPrompt()).doesNotContain(line.strip());
        }
    }

    @Test
    void 지침과_스키마와_사용자_메시지는_규칙_줄을_빼면_레포라고_쓰지_않는다() {
        for (LlmRequest request : List.of(
                fullIntro, firstIntro, returnIntro, returnWithoutDescription, rewrite, firstDescription, judge)) {
            assertThat(withoutRuleLines(request.systemPrompt())).doesNotContain("레포");
            assertThat(withoutRuleLines(request.jsonSchema())).doesNotContain("레포");
            assertThat(withoutOutsideText(request.userPrompt())).doesNotContain("레포");
        }
    }

    @Test
    void 규칙_줄과_바깥_글이_아닌_자리의_레포는_잡는다() {
        assertThat(withoutRuleLines("모노레포\n" + JUDGE_REASON_LINE + "\n이 레포는")).contains("레포");
        assertThat(withoutOutsideText("## 레포 문서\n<readme>\n글\n</readme>\n")).contains("레포");
        assertThat(withoutOutsideText("## 문서\n<repo_doc path=\"a.md\">\n레포\n</repo_doc>\n"))
                .doesNotContain("레포");
    }

    @Test
    void 저장_기능으로_읽힐_수_있는_문장은_프로젝트라고_쓴다() {
        assertThat(fullIntro.systemPrompt())
                .containsOnlyOnce("그 안에서 이 프로젝트가 하는 일은 입력과 맞아야 해")
                .containsOnlyOnce("- hook: 이 프로젝트가 무엇을 해 주는지 말하는 한 줄 제목.")
                .containsOnlyOnce("제목만 읽어도 어떤 프로젝트인지 알 수 있게 써")
                .containsOnlyOnce("이 프로젝트를 쓰는 장면 하나를 그려")
                .containsOnlyOnce("title은 프로젝트에 맞게 정해")
                .containsOnlyOnce("어느 프로젝트에나 붙는 이름보다 이 프로젝트의 기능을 말하는 이름이 좋아");
        assertThat(fullIntro.jsonSchema()).containsOnlyOnce("이 프로젝트가 무엇을 해 주는지 말하는 한 줄 제목");
        assertThat(returnIntro.systemPrompt()).containsOnlyOnce("이때만 지금 저장소 설명으로 이 프로젝트가 무엇을 해 주는지 써");
        for (LlmRequest request : List.of(fullIntro, returnIntro, rewrite)) {
            assertThat(request.systemPrompt())
                    .containsOnlyOnce("이 프로젝트가 무엇이고 어떤 기능을 어떻게 제공하는지만 써")
                    .containsOnlyOnce("그 프로젝트만 쓰는 용어");
        }
        for (LlmRequest request : List.of(fullIntro, returnIntro)) {
            assertThat(request.systemPrompt()).containsOnlyOnce("그 프로젝트를 만드는 쪽의 일");
        }
        assertThat(rewrite.systemPrompt()).containsOnlyOnce("소개한 저장소마다 날짜와 상관없이 읽히는 설명(저장소 설명)을 웹 아카이브에 둬");
        assertThat(judge.systemPrompt()).containsOnlyOnce("소개한 저장소마다 README를 바탕으로 쓴 설명(저장소 설명)을 웹 아카이브에 둬");
    }

    @Test
    void 지침이_가리키는_절_이름은_사용자_메시지의_절_이름과_같다() {
        assertSections(
                fullIntro,
                "저장소 문서",
                "README",
                "README 뒤쪽에서 골라낸 부분",
                "README 바뀐 부분",
                "CHANGELOG 추가분",
                "CHANGELOG 최근 항목",
                "릴리스 노트",
                "자세한 분석의 \"최근에 바뀐 점\"");
        assertSections(returnIntro, "지금 저장소 설명", "README 바뀐 부분", "CHANGELOG 추가분", "릴리스 노트", "근거 ID로 쓸 수 있는 값");
        assertSections(rewrite, "지금 저장소 설명", "README", "README 바뀐 부분");
        assertSections(judge, "지금 저장소 설명", "README 바뀐 부분");

        assertThat(sections(fullIntro)).contains("저장소 기본 정보", "저장소 문서 (1개)");
        assertThat(sections(returnIntro)).contains("저장소 기본 정보", "지금 저장소 설명 (JSON)");
        assertThat(sections(rewrite)).contains("저장소 기본 정보", "지금 저장소 설명 (JSON)");
        assertThat(sections(judge)).contains("저장소", "지금 저장소 설명 (JSON)");
        assertThat(PromptParts.KIND_RULE).startsWith("## 저장소 종류별\n");
    }

    private static void assertSections(LlmRequest request, String... names) {
        for (String name : names) {
            assertThat(request.systemPrompt()).contains(name);
            assertThat(sections(request)).as(name).anyMatch(s -> s.equals(name) || s.startsWith(name + " ("));
        }
    }

    private static List<String> sections(LlmRequest request) {
        return withoutOutsideText(request.userPrompt())
                .lines()
                .filter(line -> line.startsWith("## "))
                .map(line -> line.substring(3))
                .toList();
    }

    private static String withoutRuleLines(String text) {
        String rest = text.replace(JUDGE_REASON_LINE, "");
        for (String line : STORAGE_WORD_LINES) {
            rest = rest.replace(line, "");
        }
        return rest.replace("모노레포", "");
    }

    private static String withoutOutsideText(String userPrompt) {
        return OUTSIDE_TEXT.matcher(userPrompt).replaceAll("");
    }

    private static AnalysisInput intro(boolean full) {
        return new AnalysisInput(
                "octo/cat",
                RUN_DATE,
                2,
                full ? 4 : null,
                full ? "설명" : null,
                full ? "Rust" : null,
                full ? 10 : null,
                full ? 20_000 : null,
                full ? Instant.parse("2026-12-01T00:00:00Z") : null,
                full ? LONG_README : null,
                full ? List.of(new AnalysisInput.RepoDoc("docs/a.md", "문서 글")) : List.of(),
                full,
                full ? "+새 줄" : null,
                full ? "+추가" : null,
                full ? List.of(new ChangelogEntries.Entry("1.0", LocalDate.of(2026, 12, 12), "항목 글")) : List.of(),
                full ? List.of(RELEASE) : List.of());
    }

    private static ReturnInput returned(boolean full) {
        return new ReturnInput(
                "octo/cat",
                RUN_DATE,
                2,
                10,
                20_000,
                LocalDate.of(2026, 12, 1),
                full ? DescribePromptClipTest.CURRENT : null,
                null,
                full ? "+새 줄" : null,
                full ? "+추가" : null,
                full ? List.of(RELEASE) : List.of());
    }

    private static DescribeInput describeInput(boolean rewrite) {
        return new DescribeInput(
                "octo/cat",
                rewrite ? "설명" : null,
                rewrite ? List.of("cat") : List.of(),
                rewrite ? "Rust" : null,
                rewrite ? "MIT License" : null,
                rewrite ? "MIT" : null,
                rewrite ? LONG_README : "",
                rewrite ? DescribePromptClipTest.CURRENT : null,
                rewrite ? "+새 줄" : null);
    }
}
