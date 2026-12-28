package com.gitjoop.batch.describe;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.batch.llm.PromptParts;
import org.junit.jupiter.api.Test;

/** BE-093: 레포 설명(describe) 시스템 프롬프트에만 숫자 표기 규칙을 넣고, 바뀜 판단(judge)에는 넣지 않는다. */
class DescribePromptNumberRuleTest {

    @Test
    void 레포_설명_시스템_프롬프트는_구분자_규칙_숫자_규칙_쓰지_않는_것_뒤에_공통_규칙_조각_넷으로_끝난다() {
        assertThat(DescribePrompt.DESCRIBE_SYSTEM_PROMPT)
                .endsWith("저장소 주인이 쓴 글이야.\n" + PromptParts.DELIMITER_RULE + "\n\n" + PromptParts.NUMBER_RULE + "\n"
                        + PromptParts.CONTENT_RULE + "\n" + PromptParts.READER_RULE + "\n" + PromptParts.SOURCE_RULE
                        + "\n"
                        + PromptParts.LIST_RULE + "\n" + PromptParts.KIND_RULE);
        assertThat(DescribePrompt.DESCRIBE_SYSTEM_PROMPT.split("## 숫자 표기", -1)).hasSize(2);
    }

    @Test
    void 바뀜_판단_시스템_프롬프트에는_숫자_규칙이_없다() {
        assertThat(DescribePrompt.JUDGE_SYSTEM_PROMPT)
                .doesNotContain("## 숫자 표기")
                .endsWith(PromptParts.DELIMITER_RULE + "\n");
    }
}
