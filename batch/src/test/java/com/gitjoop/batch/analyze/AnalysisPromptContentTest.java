package com.gitjoop.batch.analyze;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.batch.describe.DescribePrompt;
import com.gitjoop.batch.llm.PromptParts;
import java.util.List;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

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
                .contains(
                        "## 필드\n- hook, label, oneLiner, easyExplanation, reason은 글자 그대로 보여 줘. **나 ` 같은 꾸밈 기호를 쓰지 마.\n");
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

    /** DEC-42: 제목은 무엇을 해 주는 레포인지(돌아온 소개는 바뀐 점)를 말하고 순위·나이는 쓰지 않는다. */
    @Test
    void 제목은_무엇을_해_주는_레포인지_쓰고_순위와_나이는_쓰지_말라고_한다() {
        String osTitle = "바뀐 점이 새 OS·플랫폼 지원 추가뿐이면 그것을 제목에 써도 돼.";

        assertThat(AnalysisPrompt.SYSTEM_PROMPT)
                .contains("- hook: 무엇을 해 주는 레포인지 말하는 한 줄 제목.")
                .doesNotContain("순위·순위 변화, 생성일로 본 나이", "그날 달라진 사실", "맥락을 먼저 보여 줘", osTitle);
        assertThat(AnalysisPrompt.RETURN_SYSTEM_PROMPT).contains("- hook: 그동안 바뀐 점을 말하는 한 줄 제목.", osTitle);
        for (String prompt : List.of(AnalysisPrompt.SYSTEM_PROMPT, AnalysisPrompt.RETURN_SYSTEM_PROMPT)) {
            assertThat(prompt)
                    .containsOnlyOnce("순위, 순위 변화, 레포의 나이는 쓰지 마")
                    .doesNotContain("신인", "년 차", "생긴 지", "계단", "1위로", "3위로", "탑10에 돌아왔어요");
        }
        assertThat(AnalysisPrompt.JSON_SCHEMA).contains("\"무엇을 해 주는 레포인지 말하는 한 줄 제목. 순위·나이는 쓰지 않음\"");
        assertThat(AnalysisPrompt.RETURN_JSON_SCHEMA).contains("\"그동안 바뀐 점을 말하는 한 줄 제목. 순위·나이는 쓰지 않음\"");
    }

    /** BE-102(DEC-43): 새 소개만 목차 이름과 두 문단 쉬운 설명을 요청한다 (04-ui-design.md §8.2). */
    @Test
    void 새_소개만_목차_이름과_두_문단_쉬운_설명을_요청한다() {
        assertThat(AnalysisPrompt.SYSTEM_PROMPT)
                .contains(
                        "- label: 웹 목차에 쓰는 짧은 이름. 명사로 끝나는 20자 이하.",
                        "  - 문장으로 쓰지 마. 레포 이름, 순위, 나이도 쓰지 마.\n",
                        "- easyExplanation: 일상적인 사용 장면으로 풀어 쓴 설명. 빈 줄 하나로 나눈 두 문단으로 써.\n",
                        "  - 나누되 줄이지 마. 두 문단에 맞추려고 기능이나 예시를 빼지 마.\n")
                .doesNotContain("2~4문장");
        JsonNode schema = JsonMapper.builder().build().readTree(AnalysisPrompt.JSON_SCHEMA);
        assertThat(schema.get("required").values())
                .extracting(JsonNode::asString)
                .containsExactly("hook", "label", "oneLiner", "easyExplanation", "reason", "evidenceIds", "detail");
        JsonNode properties = schema.get("properties");
        assertThat(properties.get("label").get("type").asString()).isEqualTo("string");
        assertThat(properties.get("label").get("description").asString()).isEqualTo("웹 목차에 쓰는 짧은 이름. 명사로 끝나는 20자 이하");
        assertThat(properties.get("easyExplanation").get("description").asString())
                .isEqualTo("일상적인 사용 장면으로 풀어 쓴 설명. 빈 줄로 나눈 두 문단");
        assertThat(AnalysisPrompt.RETURN_SYSTEM_PROMPT + AnalysisPrompt.RETURN_JSON_SCHEMA)
                .doesNotContain("label", "easyExplanation");
    }
}
