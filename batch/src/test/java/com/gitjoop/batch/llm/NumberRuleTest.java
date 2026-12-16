package com.gitjoop.batch.llm;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** BE-093: AI 글 속 숫자 표기 문장(DEC-41, 04-ui-design.md §8.4). 프롬프트에 들어가는 글자 그대로 고정한다. */
class NumberRuleTest {

    @Test
    void 숫자_규칙_문장은_04_8_4의_규칙을_글자_그대로_담는다() {
        assertThat(PromptParts.NUMBER_RULE)
                .isEqualTo("## 숫자 표기\n"
                        + "- 숫자는 천 단위마다 쉼표를 찍어. 예: \"1,234개\"\n"
                        + "- 10,000 이상인 스타 수·개수는 k와 소수 첫째 자리로 써. 둘째 자리부터는 버리고,"
                        + " 첫째 자리가 0이어도 \".0\"을 붙이고, M은 쓰지 마. 예: \"45.2k\", \"10.0k\", \"1000.0k\"\n"
                        + "- 어림한 값은 앞에 \"약\"을 붙여. 예: \"약 1,200개\"\n"
                        + "- 버전은 숫자 뒤에 \"버전\"을 붙여. 예: \"2.0 버전\"."
                        + " 다만 릴리스 태그를 그대로 가리킬 때는 태그 글자를 바꾸지 마. 예: \"v2.0.1 릴리스\"\n"
                        + "- 몇 배인지는 퍼센트 대신 배수로 써. 예: \"3배\" (\"200% 늘었어요\" 말고)\n"
                        + "- 사용자 메시지에 \"글에 쓸 때는 45.2k\"처럼 서버 표기가 있으면 셈하지 말고 그 표기를 그대로 옮겨 써.\n");
    }
}
