package com.gitjoop.batch.describe;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.batch.llm.PromptParts;
import java.util.List;
import org.junit.jupiter.api.Test;

/** BE-101: 레포 설명도 어떤 프로젝트인지만 쓰고, 바뀜 판단은 쓰지 않는 내용의 변화를 영향 없음으로 본다 (04-ui-design.md §8.5). */
class DescribePromptContentTest {

    @Test
    void 레포_설명_프롬프트에만_쓰지_않는_것_규칙이_한_번_있다() {
        assertThat(DescribePrompt.DESCRIBE_SYSTEM_PROMPT).containsOnlyOnce("## 쓰지 않는 것");
        assertThat(DescribePrompt.JUDGE_SYSTEM_PROMPT).doesNotContain("## 쓰지 않는 것");
    }

    @Test
    void 레포_설명_프롬프트와_스키마의_흐름은_동작_순서만_말한다() {
        assertThat(DescribePrompt.DESCRIBE_SYSTEM_PROMPT)
                .doesNotContain("쓰는 순서")
                .contains("한 문단에 3개 이하", "summary, features, changeNote, 단계 name에는 꾸밈을 쓰지 마.");
        assertThat(DescribePrompt.DESCRIBE_SCHEMA)
                .doesNotContain("쓰는 순서")
                .contains("\"동작 순서 3~5단계. 입력에 동작 순서가 없으면 null\"");
    }

    /** BE-108: 무엇을·어떻게 칸도 목록은 대표만 쓰고, 공통 규칙 조각은 판단 프롬프트에 넣지 않는다. */
    @Test
    void 레포_설명_프롬프트에만_공통_규칙_조각_넷과_목록_규칙이_있다() {
        String list = "목록은 대표만, 한 문장에 이름 4개까지(목록과 숫자).\n";
        assertThat(DescribePrompt.DESCRIBE_SYSTEM_PROMPT)
                .contains("- what: \"무엇을 하나요\"의 문단 1~2개. " + list, "- how: \"어떻게 동작하나요\". " + list)
                .contains("\"오늘\", \"최근\", \"이번에\", \"요즘\" 같은 시점 표현은 쓰지 마.");
        for (String rule : List.of(
                PromptParts.READER_RULE, PromptParts.SOURCE_RULE, PromptParts.LIST_RULE, PromptParts.KIND_RULE)) {
            assertThat(DescribePrompt.DESCRIBE_SYSTEM_PROMPT).containsOnlyOnce(rule);
            assertThat(DescribePrompt.JUDGE_SYSTEM_PROMPT).doesNotContain(rule);
        }
    }

    @Test
    void 바뀜_판단은_설치와_지원_OS만_달라진_변화를_영향_없음으로_본다() {
        assertThat(DescribePrompt.JUDGE_SYSTEM_PROMPT)
                .doesNotContain("설치 명령의 버전")
                .contains("설치 방법, 지원 OS·플랫폼, 다운로드 파일, 요구 버전, 사용 순서만 달라진 변화도", "맞는 사람이 달라지는 제약만 영향 있음(true)");
    }

    static final List<String> FOREIGN_LETTER_LINES = List.of(
            "- 한자·가나·키릴 문자처럼 한글도 영문도 아닌 외국어 글자는 모든 칸에 쓰지 마.",
            "  - 서비스·회사 이름은 널리 쓰는 한글 이름이나 입력에 있는 영문 이름으로 써. 이때만 입력에 없는 한글 이름을 써도 돼. 원문을 괄호로 붙이지 마. 예: \"B站\" → \"빌리빌리\", \"雪球\" → \"쉐추\"",
            "  - 메뉴 이름이나 문구는 뜻을 한국어로 옮겨.",
            "  - 한글 이름도 영문 이름도 모르면 지어내지 말고 원문 글자를 그대로 둬.",
            "  - 실제로 입력하는 명령, 파일 이름, 릴리스 태그, 코드는 그대로 둬.");

    /** BE-138(DEC-55): 외국어 글자 규칙은 레포 설명 요청에만 있고 바뀜 판단 요청에는 없다 (04-ui-design.md §8.5). */
    @Test
    void BE_138_레포_설명_요청에만_외국어_글자_규칙_다섯_줄이_한_번씩_있다() {
        DescribePrompt prompt = new DescribePrompt(1_000);
        String describe = prompt.describe(
                        new DescribeInput("octo/cat", null, List.of(), null, null, null, "# README", null, null))
                .systemPrompt();
        String judge =
                prompt.judge("octo/cat", "+새 줄", DescribePromptClipTest.CURRENT).systemPrompt();

        for (String line : FOREIGN_LETTER_LINES) {
            assertThat(describe).containsOnlyOnce("\n" + line + "\n");
            assertThat(judge).doesNotContain(line.strip());
        }
        assertThat(describe)
                .containsOnlyOnce("확인할 수 있게 됐어요.\"\n" + String.join("\n", FOREIGN_LETTER_LINES) + "\n"
                        + String.join("\n", RepoWordPromptTest.STORAGE_WORD_LINES) + "\n\n## 자료 사정\n");
        assertThat(judge).doesNotContain("외국어 글자", "B站");
    }

    /** BE-143: 레포 설명은 흐름 단계 설명까지 모든 문장을 "~요"로 끝내라고 한다 (01-backend-setup.md §5.1 "문장 끝"). */
    @Test
    void BE_143_레포_설명_프롬프트의_목소리와_흐름에_문장_끝_규칙이_한_번씩_있다() {
        String voice = """
                - 짧은 해요체로 써. summary부터 changeNote까지 모든 문장을 "~요"로 끝내. 예: "회의록을 AI가 대신 정리해 줘요." (합니다체·반말 금지)
                  - flow 단계의 description처럼 짧은 칸도 같아. 예: "작업 창을 엽니다." → "작업 창을 열어요." 명사구로 쓰는 features와 단계 name만 빼고.
                """;

        assertThat(DescribePrompt.DESCRIBE_SYSTEM_PROMPT)
                .containsOnlyOnce("## 목소리\n" + voice)
                .containsOnlyOnce("짧은 해요체로 써.")
                .containsOnlyOnce(
                        "(설치 → 실행 같은 설명서 단계)는 쓰지 마. 단계마다 짧은 name과 \"~요\"로 끝나는 한 줄 description. 동작 순서가 없으면(링크 모음 등) null.\n")
                .doesNotContain(
                        "- 짧은 해요체로 써. 예: \"회의록을 AI가 대신 정리해 줘요.\" (합니다체·반말 금지)", "단계마다 짧은 name과 한 줄 description.");
    }
}
