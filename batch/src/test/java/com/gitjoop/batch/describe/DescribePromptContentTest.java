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
}
