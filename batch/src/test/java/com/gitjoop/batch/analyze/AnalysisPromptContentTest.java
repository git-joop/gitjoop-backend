package com.gitjoop.batch.analyze;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.batch.describe.DescribePrompt;
import com.gitjoop.batch.llm.PromptParts;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/** BE-101: AI 글은 어떤 프로젝트인지만 쓰고, 글자 그대로 보여 주는 칸에는 꾸밈 기호를 쓰지 않는다 (04-ui-design.md §8.5). */
class AnalysisPromptContentTest {

    @Test
    void 쓰지_않는_것_규칙은_두_프롬프트에_한_번씩_있다() {
        assertThat(PromptParts.CONTENT_RULE)
                .startsWith("## 쓰지 않는 것\n")
                .contains("설치 방법, 지원 OS·플랫폼, 다운로드 파일 형식, 요구 버전, 따라 하는 사용 순서는 입력에 있어도 쓰지 마.");
        assertThat(AnalysisPrompt.SYSTEM_PROMPT).containsOnlyOnce("## 쓰지 않는 것");
        assertThat(AnalysisPrompt.RETURN_SYSTEM_PROMPT).containsOnlyOnce("## 쓰지 않는 것");
    }

    @Test
    void 소제목_예시와_흐름은_기능과_동작_순서만_말한다() {
        assertThat(AnalysisPrompt.SYSTEM_PROMPT)
                .doesNotContain("어떻게 쓰나요", "누가 쓰나요", "쓰는 순서")
                .contains("무엇을 할 수 있나요", "어떻게 동작하나요", "한 문단에 3개 이하");
        assertThat(AnalysisPrompt.JSON_SCHEMA).doesNotContain("쓰는 순서");
    }

    @Test
    void 글자_그대로_보여_주는_칸에는_꾸밈_기호를_쓰지_말라고_한다() {
        assertThat(AnalysisPrompt.SYSTEM_PROMPT)
                .contains("## 필드\n- hook, oneLiner, easyExplanation, reason은 글자 그대로 보여 줘. **나 ` 같은 꾸밈 기호를 쓰지 마.\n");
        assertThat(AnalysisPrompt.RETURN_SYSTEM_PROMPT)
                .contains("## 필드\n- hook, reason은 글자 그대로 보여 줘. **나 ` 같은 꾸밈 기호를 쓰지 마.\n");
    }

    /** 새 OS·플랫폼 지원 추가는 고정 정보가 아니라 소식이라 변화 칸에만 예외로 쓴다 (gitjoop-docs#282). */
    @Test
    void 새_OS_지원_추가는_변화_칸에만_쓰라고_한다() {
        String news = "위 변화에 새 OS·플랫폼 지원 추가(예: \"Windows 지원 추가\")가 있으면 소식이니 여기에 써. 원래 지원하던 OS를 늘어놓지는 마.";

        assertThat(AnalysisPrompt.SYSTEM_PROMPT.split(Pattern.quote(news), -1)).hasSize(3);
        assertThat(AnalysisPrompt.SYSTEM_PROMPT)
                .contains("스타 수만으로 이유를 지어내지 마. " + news + "\n", "가운데 소제목에 써. " + news + "\n");
        assertThat(AnalysisPrompt.RETURN_SYSTEM_PROMPT)
                .containsOnlyOnce(news)
                .contains("스타 수만으로 이유를 지어내지 마. " + news + "\n");
        assertThat(PromptParts.CONTENT_RULE).doesNotContain(news);
        assertThat(DescribePrompt.DESCRIBE_SYSTEM_PROMPT).doesNotContain(news);
        assertThat(DescribePrompt.JUDGE_SYSTEM_PROMPT).doesNotContain(news);
    }
}
