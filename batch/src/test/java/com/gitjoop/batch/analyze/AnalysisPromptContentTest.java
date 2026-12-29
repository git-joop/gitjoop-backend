package com.gitjoop.batch.analyze;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.batch.describe.DescribePrompt;
import com.gitjoop.batch.describe.RepoWordPromptTest;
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
                        "## 필드\n- 독자는 hook → oneLiner → easyExplanation → reason → detail 순서로 이어 읽어. 같은 문장을 되풀이하지 마.\n",
                        "\n- hook, label, oneLiner, easyExplanation, reason은 글자 그대로 보여 줘. **나 ` 같은 꾸밈 기호를 쓰지 마.\n");
        assertThat(AnalysisPrompt.RETURN_SYSTEM_PROMPT)
                .contains("## 필드\n- hook, reason은 글자 그대로 보여 줘. **나 ` 같은 꾸밈 기호를 쓰지 마.\n");
    }

    /** 새 OS·플랫폼 지원 추가는 고정 정보가 아니라 소식이라 변화 칸에만 예외로 쓴다 (gitjoop-docs#282). */
    @Test
    void 새_OS_지원_추가는_변화_칸에만_쓰라고_한다() {
        String news = "위 변화에 새 OS·플랫폼 지원 추가(예: \"Windows 지원 추가\")가 있으면 소식이니 여기에 써. 원래 지원하던 OS를 늘어놓지는 마.";

        assertThat(AnalysisPrompt.SYSTEM_PROMPT.split(Pattern.quote(news), -1)).hasSize(2);
        assertThat(AnalysisPrompt.SYSTEM_PROMPT).contains("변화가 아니니 기능 소제목에 써. " + news + "\n");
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
                .contains("- hook: 이 프로젝트가 무엇을 해 주는지 말하는 한 줄 제목.")
                .doesNotContain("순위·순위 변화, 생성일로 본 나이", "그날 달라진 사실", "맥락을 먼저 보여 줘", osTitle);
        assertThat(AnalysisPrompt.RETURN_SYSTEM_PROMPT).contains("- hook: 그동안 바뀐 점을 말하는 한 줄 제목.", osTitle);
        for (String prompt : List.of(AnalysisPrompt.SYSTEM_PROMPT, AnalysisPrompt.RETURN_SYSTEM_PROMPT)) {
            assertThat(prompt)
                    .containsOnlyOnce("순위, 순위 변화, 저장소의 나이는 쓰지 마")
                    .doesNotContain("신인", "년 차", "생긴 지", "계단", "1위로", "3위로", "탑10에 돌아왔어요");
        }
        assertThat(AnalysisPrompt.JSON_SCHEMA).contains("\"이 프로젝트가 무엇을 해 주는지 말하는 한 줄 제목. 순위·나이는 쓰지 않음. 40자 이하\"");
        assertThat(AnalysisPrompt.RETURN_JSON_SCHEMA).contains("\"그동안 바뀐 점을 말하는 한 줄 제목. 순위·나이는 쓰지 않음. 40자 이하\"");
    }

    /** BE-102(DEC-43): 새 소개만 목차 이름과 두 문단 쉬운 설명을 요청한다 (04-ui-design.md §8.2). */
    @Test
    void 새_소개만_목차_이름과_두_문단_쉬운_설명을_요청한다() {
        assertThat(AnalysisPrompt.SYSTEM_PROMPT)
                .contains(
                        "- label: 웹 목차에 쓰는 짧은 이름. 명사로 끝나고, 띄어쓰기를 포함해 25자 이하.",
                        "  - 문장으로 쓰지 마. 저장소 이름, 순위, 나이도 쓰지 마.\n",
                        "- easyExplanation: 일상적인 사용 장면으로 풀어 쓴 설명. 빈 줄 하나로 나눈 두 문단으로 써.\n",
                        "  - 나누되 줄이지 마. 두 문단에 맞추려고 기능이나 예시를 빼지 마.\n")
                .doesNotContain("2~4문장");
        JsonNode schema = JsonMapper.builder().build().readTree(AnalysisPrompt.JSON_SCHEMA);
        assertThat(schema.get("required").values())
                .extracting(JsonNode::asString)
                .containsExactly("hook", "label", "oneLiner", "easyExplanation", "reason", "detail");
        JsonNode properties = schema.get("properties");
        assertThat(properties.get("label").get("type").asString()).isEqualTo("string");
        assertThat(properties.get("label").get("description").asString()).isEqualTo("웹 목차에 쓰는 짧은 이름. 명사로 끝나는 25자 이하");
        assertThat(properties.get("easyExplanation").get("description").asString())
                .isEqualTo("일상적인 사용 장면으로 풀어 쓴 설명. 빈 줄로 나눈 두 문단");
        assertThat(AnalysisPrompt.RETURN_SYSTEM_PROMPT.replace(PromptParts.READER_RULE, "")
                        + AnalysisPrompt.RETURN_JSON_SCHEMA)
                .doesNotContain("label", "easyExplanation");
    }

    static final String THIN_RELEASE =
            "  - 릴리스 노트 본문이 링크나 한 줄 안내뿐이면 근거로 쓰지 마." + " \"릴리스가 연달아 나왔어요\"처럼 횟수만 말하지 말고, 무엇이 바뀌었는지 쓸 수 없으면 null로 둬.\n";

    static final List<String> SHARED_RULES =
            List.of(PromptParts.READER_RULE, PromptParts.SOURCE_RULE, PromptParts.LIST_RULE);

    /** BE-108(DEC-46)·BE-123(DEC-51): 칸별 역할·길이·꼴이 다른 좋은 예·공통 규칙 조각 (04-ui-design.md §8.2·§8.5). */
    @Test
    void 새_소개_프롬프트에_칸별_역할과_길이와_좋은_예가_있다() {
        assertThat(AnalysisPrompt.SYSTEM_PROMPT)
                .contains(
                        "  hook은 무엇을 해 주는지, oneLiner는 무엇인지(종류와 만든 곳), easyExplanation은 쓰는 장면, reason은 비슷한 도구와 다른 점, detail.overview는 배경을 맡아.\n",
                        "  - 40자 이하로 써. \"~해 줘요\"처럼 하는 일로 끝내.",
                        "25자 이하. 다 쓴 뒤 글자 수를 세어 봐.",
                        "\"묻고 계획하는 개발 스킬 모음\"\n  - 목차에는 그날의 다른 저장소 9개가 함께 있어.",
                        "- oneLiner: 이 저장소가 무엇인지 한 문장, 50자 이하.",
                        "\"~할 때 써요\", \"~할 때 쓰는 ○○이에요\", \"~하고 싶을 때 써요\"로 끝내지 마",
                        "    좋은 예: \"지원되는 차에 기기를 연결하면,",
                        "    좋은 예: \"화상 회의를 기록하고 싶지만",
                        "    좋은 예: \"AI에게 코드를 맡기면",
                        "- reason: 비슷한 도구와 무엇이 다른지 1~2문장. README와 저장소 문서에서 찾아. 다른 점을 찾지 못하면 반드시 null로 둬.\n",
                        "  - 릴리스 소식과 스타 수는 쓰지 마.",
                        "좋은 예: \"검토할 파일을 정해진 로직이 골라요.",
                        "본문이 링크나 한 줄 안내뿐이라 무엇이 바뀌었는지 알 수 없는 릴리스와 CHANGELOG 항목은 쓰지 마.",
                        "좋은 예: \"기본 권한이 '전체 허용'이에요.",
                        "모음 안 예제 하나가 도는 순서는 이 프로젝트의 동작 순서가 아니니 그리지 마.\n")
                .contains(SHARED_RULES)
                .contains(PromptParts.KIND_RULE)
                .doesNotContain("20자 이하", "근거 ID", "evidenceIds", "14일");
        JsonNode properties = JsonMapper.builder()
                .build()
                .readTree(AnalysisPrompt.JSON_SCHEMA)
                .get("properties");
        assertThat(properties.get("oneLiner").get("description").asString())
                .isEqualTo("이 저장소가 무엇인지 한 문장. 종류와 만든 곳, 50자 이하");
        assertThat(AnalysisPrompt.JSON_SCHEMA).doesNotContain("maxLength");
    }

    /** BE-110(DEC-47)·BE-123(DEC-51): CHANGELOG 최근 항목은 새 소개의 "최근에 바뀐 점"에만 쓰고 근거 ID는 받지 않는다. */
    @Test
    void 새_소개_프롬프트에만_CHANGELOG_최근_항목_규칙이_있다() {
        assertThat(AnalysisPrompt.SYSTEM_PROMPT)
                .contains(
                        "같은 버전이 릴리스 노트와 CHANGELOG에 모두 있으면 한 번만 써.",
                        "일 때만 새 릴리스·CHANGELOG 최근 항목·README 바뀐 부분·CHANGELOG 추가분으로 써.",
                        "CHANGELOG 최근 항목은 <changelog_entry>");
        assertThat(AnalysisPrompt.RETURN_SYSTEM_PROMPT + AnalysisPrompt.RETURN_JSON_SCHEMA)
                .doesNotContain("CHANGELOG 최근 항목", "changelog_entry", "changelog:{");
    }

    /** BE-123: 새 소개에만 있는 규칙은 세 프롬프트가 함께 쓰는 상수에 넣지 않는다. */
    @Test
    void 레포_문서와_블록_규칙은_새_소개_프롬프트에만_있다() {
        assertThat(AnalysisPrompt.SYSTEM_PROMPT).contains("## 블록", "저장소 문서는 <repo_doc", "예시 상자", "나란히 놓는 그림");
        for (String other : List.of(
                AnalysisPrompt.RETURN_SYSTEM_PROMPT,
                AnalysisPrompt.RETURN_JSON_SCHEMA,
                DescribePrompt.DESCRIBE_SYSTEM_PROMPT,
                DescribePrompt.JUDGE_SYSTEM_PROMPT,
                PromptParts.CONTENT_RULE,
                PromptParts.DELIMITER_RULE)) {
            assertThat(other).doesNotContain("## 블록", "repo_doc", "저장소 문서", "예시 상자", "나란히 놓는 그림");
        }
    }

    /** BE-123: 실제 AI 결과 1차 확인에서 되풀이된 문제를 막는 문구 (02-architecture.md §7). 새 소개에만 있다. */
    @Test
    void BE_123_입력에_없는_말과_빠진_조건을_막는_규칙이_새_소개에만_있다() {
        String facts = "## 사실 (모든 칸)\n";
        List<String> rules = List.of(
                facts,
                "상식으로 맞을 것 같은 짐작도 입력에 없으면 쓰지 마.",
                "원문의 조건과 세기를 그대로 옮겨.",
                "입력에 없는 평가(\"대표적인\", \"표준이 된\")",
                "hook부터 notes까지 모든 문장을 \"~요\"로 끝내.",
                "쓰기 전에 notes에 쓸 제약부터 확인해.",
                "예외가 있는 기능을 \"모든\", \"빠짐없이\", \"완벽하게\"처럼 예외 없는 말로 쓰지 마.",
                "30자 안팎으로 잡아.",
                "여기 쓴 기능은 detail의 sections나 extras에도 꼭 써.",
                "그림에 담은 순서나 비교를 앞뒤 문단에서 또 쓰지 마.",
                "단점이나 한계를 짐작해서 쓰지 마.",
                "적힌 것이 없으면 빈 배열로 둬.");

        for (String rule : rules) {
            assertThat(AnalysisPrompt.SYSTEM_PROMPT).containsOnlyOnce(rule);
            assertThat(AnalysisPrompt.RETURN_SYSTEM_PROMPT).doesNotContain(rule);
            assertThat(DescribePrompt.DESCRIBE_SYSTEM_PROMPT).doesNotContain(rule);
        }
        assertThat(AnalysisPrompt.SYSTEM_PROMPT)
                .containsOnlyOnce("같은 홍보 문구는 저장소 문서에 나온 조건")
                .containsOnlyOnce("\"만든 쪽에 따르면\"처럼 써.")
                .doesNotContain("사실만 적지 말고");
        assertThat(AnalysisPrompt.SYSTEM_PROMPT.indexOf(facts))
                .as("모든 칸에 걸리는 규칙이라 필드 설명보다 먼저 온다")
                .isLessThan(AnalysisPrompt.SYSTEM_PROMPT.indexOf("## 필드\n"));
    }

    /** BE-131(DEC-53): 릴리스 규칙은 새 소개와 다시 돌아온 소개에만 있다 (04-ui-design.md §8.5 "릴리스 항목"). */
    @Test
    void BE_131_두_소개_프롬프트에_항목마다_적용하는_릴리스_규칙과_두_예가_있다() {
        assertThat(PromptParts.RELEASE_ITEM_RULE)
                .contains(
                        "릴리스 노트와 CHANGELOG 안의 항목 하나하나에 적용해.",
                        "그 제목만으로 달라지는 점이 분명할 때만 써.",
                        "나쁜 예: \"Add an approvals policy\"만 보고 쓴 \"승인 정책이 추가됐어요.\"",
                        "써도 되는 예: \"Support Python 3.14\" → \"Python 3.14에서도 쓸 수 있어요.\"");
        for (String prompt : List.of(AnalysisPrompt.SYSTEM_PROMPT, AnalysisPrompt.RETURN_SYSTEM_PROMPT)) {
            assertThat(prompt).containsOnlyOnce(PromptParts.RELEASE_ITEM_RULE);
        }
        assertThat(AnalysisPrompt.SYSTEM_PROMPT)
                .containsOnlyOnce(
                        "- 아래 \"릴리스 항목\" 규칙을 항목마다 적용해. README나 저장소 문서에 그 변화의 설명이 있으면 그것으로 써. 남는 항목이 없으면 빈 배열.\n");
        assertThat(AnalysisPrompt.RETURN_SYSTEM_PROMPT)
                .contains(
                        "- 아래 \"릴리스 항목\" 규칙을 항목마다 적용해. 빼고 나서 쓸 변화가 하나도 없으면 바뀐 점을 지어내지 말고, 이때만 지금 저장소 설명으로 이 프로젝트가 무엇을 해 주는지 써.\n",
                        "README 바뀐 부분이나 CHANGELOG 추가분에 그 변화의 설명이 있으면 그것으로 써. 남는 항목이 없으면 다른 변화로 쓰고, 그것도 없으면 null로 둬.\n");
        assertThat(DescribePrompt.DESCRIBE_SYSTEM_PROMPT + DescribePrompt.JUDGE_SYSTEM_PROMPT)
                .doesNotContain("릴리스 항목", "approvals policy");
    }

    /** BE-131(DEC-52·53): 누구에게 맞나요와 README 뒤쪽 지침은 새 소개에만 있다. */
    @Test
    void BE_131_새_소개_프롬프트에만_누구에게_맞나요와_README_뒤쪽_지침이_있다() {
        List<String> rules = List.of(
                "\"최근에 바뀐 점\", \"누구에게 맞나요\", \"알아 둘 점\")과 그림 모양은 서버가 그리니 쓰지 마.",
                "- who: 소제목 \"누구에게 맞나요\". 늘 써. 원소 하나가 문단 하나이고, 모두 합쳐 1~3문장.",
                "입력에서 알 수 있으면 맞지 않는 경우도 한 문장 쓰고, 짐작해서는 쓰지 마.",
                "권한·비용·환경 같은 조건은 여기가 아니라 notes에 써.",
                "좋은 예: \"운영 중인 AI 에이전트가 왜 틀린 답을 했는지",
                "나쁜 예: \"AI에 관심 있는 개발자에게 추천해요.\"",
                "README 뒤쪽에서 골라낸 부분은 <readme_part heading=\"소제목\">",
                "이어진 글이 아니니 사이에 빠진 내용은 추측하지 마.",
                "쓸지 말지를 바꾸면 notes에 꼭 써.",
                "일부 기능에만 붙는 조건은 어느 기능인지 함께 쓰고",
                "\"골라낸 부분\" 같은 자료 사정은 글에 쓰지 마.");
        for (String rule : rules) {
            assertThat(AnalysisPrompt.SYSTEM_PROMPT).containsOnlyOnce(rule);
        }
        assertThat(AnalysisPrompt.RETURN_SYSTEM_PROMPT
                        + DescribePrompt.DESCRIBE_SYSTEM_PROMPT
                        + DescribePrompt.JUDGE_SYSTEM_PROMPT)
                .doesNotContain(rules)
                .doesNotContain("readme_part", "골라낸 부분");
    }

    /** BE-131: 실제 AI 결과 1차 확인에서 나온 심각한 오류를 막는 문구 (02-architecture.md §7). 새 소개에만 있다. */
    @Test
    void BE_131_조건을_좁히고_없는_한계를_쓰지_않게_하는_규칙이_새_소개에만_있다() {
        String condition = "\n- 일부 기능에만 붙는 조건은 어느 기능인지 함께 쓰고, 그 기능을 다른 칸에서 말할 때 조건 없이 쓸 수 있는 것처럼 쓰지 마.";
        List<String> rules = List.of(
                condition,
                "하나에만 맞는 재료나 조건을 전체에 붙이는 것도 같아",
                "notes에는 코드명만 적지 말고, 앞에서 소개한 어느 기능인지 알아보게 풀어 써.",
                "쓸지 말지나 되는 범위가 달라지는 예외(기본 설정에서 안 되는 경우 등)는 함께 써.",
                "다른 곳에서 만든 도구를 따로 설치하라는 목록이 있으면 그 도구는 저장소에 들어 있는 것이 아니야.",
                "\"아직 안 돼요\"라고 쓰기 전에 지금 있는 기능에도 적혀 있는지 봐. 적혀 있으면 안 된다고 쓰지 마.",
                "계획에만 있으면 안 되는 것이라고 써도 돼.",
                "(\"required\", \"need\", \"only\") 그대로 잘라 말해.",
                "\"기본 설정 예는 API 키를 써요\"처럼 적힌 만큼만 써.",
                "조건을 쓰느라 길어지면 easyExplanation에 쓰지 않은 작은 기능부터 빼(extras에서 먼저).");

        for (String rule : rules) {
            assertThat(AnalysisPrompt.SYSTEM_PROMPT).containsOnlyOnce(rule);
        }
        assertThat(AnalysisPrompt.SYSTEM_PROMPT.indexOf(condition))
                .as("README 뒤쪽만이 아니라 모든 입력에 걸리는 규칙이라 사실 절에 따로 둔다")
                .isBetween(
                        AnalysisPrompt.SYSTEM_PROMPT.indexOf("## 사실 (모든 칸)\n"),
                        AnalysisPrompt.SYSTEM_PROMPT.indexOf("- README 뒤쪽에서 골라낸 부분"));
        assertThat(AnalysisPrompt.RETURN_SYSTEM_PROMPT
                        + DescribePrompt.DESCRIBE_SYSTEM_PROMPT
                        + DescribePrompt.JUDGE_SYSTEM_PROMPT)
                .doesNotContain(rules);
    }

    /** BE-131: 다시 만든 것이나 도구 하나를 "이제 된다"로 넓히지 않는다. 릴리스 항목 규칙이라 두 소개에만 있다. */
    @Test
    void BE_131_새로_생겼다는_말은_전에_없던_것이_분명할_때만_쓰라고_한다() {
        assertThat(PromptParts.RELEASE_ITEM_RULE)
                .contains(
                        "\n- \"새로 생겼어요\", \"이제 ~할 수 있어요\"는 전에 없던 것임이 입력에서 분명할 때만 써.",
                        "이미 있는 설정에서 달라진 것은 새 기능이 아니야. 그럴 때는 달라진 점만 써(\"~를 다시 만들었어요\").",
                        "새로 나온 것보다 넓게 쓰지도 마.\n",
                        "나쁜 예: Rust용 도구 하나가 나온 것을 보고 쓴 \"이제 Rust에서도 쓸 수 있어요.\"");
        assertThat(DescribePrompt.DESCRIBE_SYSTEM_PROMPT + DescribePrompt.JUDGE_SYSTEM_PROMPT)
                .doesNotContain("새로 생겼어요");
    }

    @Test
    void 돌아온_소개_프롬프트에는_종류별_규칙과_14일_기준이_없다() {
        assertThat(AnalysisPrompt.RETURN_SYSTEM_PROMPT)
                .contains("  - 40자 이하로 써.\n", "  - 릴리스가 몇 번 나왔는지만 말하는 제목은 쓰지 마.\n", THIN_RELEASE)
                .contains(SHARED_RULES)
                .doesNotContain(PromptParts.KIND_RULE, "## 저장소 종류별", "14일");
    }

    static final List<String> FOREIGN_LETTER_LINES = List.of(
            "- 한자·가나·키릴 문자처럼 한글도 영문도 아닌 외국어 글자는 모든 칸에 쓰지 마.",
            "  - 서비스·회사 이름은 널리 쓰는 한글 이름이나 입력에 있는 영문 이름으로 써. 이때만 입력에 없는 한글 이름을 써도 돼. 원문을 괄호로 붙이지 마. 예: \"B站\" → \"빌리빌리\", \"雪球\" → \"쉐추\"",
            "  - 메뉴 이름이나 문구는 뜻을 한국어로 옮겨.",
            "  - 한글 이름도 영문 이름도 모르면 지어내지 말고 원문 글자를 그대로 둬.",
            "  - 실제로 입력하는 명령, 파일 이름, 릴리스 태그, 코드는 그대로 둬.");

    /** BE-138(DEC-55): 실제로 보내는 두 소개 요청에 외국어 글자 규칙 다섯 줄이 "독자와 용어" 끝에 한 번씩 있다 (04-ui-design.md §8.5). */
    @Test
    void BE_138_두_소개_요청에_외국어_글자_규칙_다섯_줄이_한_번씩_있다() {
        for (String system : introSystemPrompts()) {
            for (String line : FOREIGN_LETTER_LINES) {
                assertThat(system).containsOnlyOnce("\n" + line + "\n");
            }
            assertThat(system)
                    .containsOnlyOnce("확인할 수 있게 됐어요.\"\n" + String.join("\n", FOREIGN_LETTER_LINES) + "\n"
                            + String.join("\n", RepoWordPromptTest.STORAGE_WORD_LINES) + "\n\n## 자료 사정\n");
        }
    }

    /** BE-138(DEC-55): "우리말로 옮기지 마" 바로 뒤에 외국어 글자 표기만 예외로 이어진다. */
    @Test
    void BE_138_릴리스_항목의_이름을_옮기지_말라는_문장_바로_뒤에_외국어_글자_예외가_있다() {
        String rule = "이름을 우리말로 옮기거나 뜻을 짐작해 풀지 마."
                + " 예외는 \"독자와 용어\"에 적은 외국어 글자의 표기뿐이야(예: \"B站\" → \"빌리빌리\"). 표기만 바꾸고, 그것이 무엇인지 짐작해 덧붙이지 마.";

        assertThat(PromptParts.RELEASE_ITEM_RULE).containsOnlyOnce(rule + "\n  나쁜 예: \"Add an approvals policy\"");
        for (String system : introSystemPrompts()) {
            assertThat(system).containsOnlyOnce(rule);
        }
    }

    /** BE-143: 다시 돌아온 소개도 hook과 reason의 모든 문장을 "~요"로 끝내라고 한다 (01-backend-setup.md §5.1 "문장 끝"). */
    @Test
    void BE_143_돌아온_소개_프롬프트의_목소리_첫_줄에_문장_끝_규칙이_한_번_있다() {
        assertThat(AnalysisPrompt.RETURN_SYSTEM_PROMPT)
                .containsOnlyOnce(
                        "## 목소리\n- 짧은 해요체로 써. hook과 reason의 모든 문장을 \"~요\"로 끝내. 예: \"새 버전이 나왔어요.\" (합니다체·반말 금지)\n")
                .containsOnlyOnce("짧은 해요체로 써.")
                .doesNotContain("- 짧은 해요체로 써. 예: \"새 버전이 나왔어요.\" (합니다체·반말 금지)");
    }

    /** BE-144(DEC-59): 동작 순서가 입력에 3단계 이상 있으면 흐름 그림을 1개 넣으라고 한다. 새 소개에만 있다 (02-architecture.md §6.6 ②). */
    @Test
    void BE_144_새_소개_프롬프트에만_흐름_그림을_1개_넣으라는_두_줄이_한_번씩_있다() {
        String flow = "- flow: 흐름 그림. "
                + "이 프로젝트가 일을 처리하는 순서(맡긴 일이 처리되는 과정, 동작 순서)가 입력에 3단계 이상 나와 있으면 글 전체에서 1개 넣어. "
                + "그 순서를 설명하는 소제목에 두고 3~5단계로 써. "
                + "단계마다 짧은 name과 한 줄 description. "
                + "순서가 없거나 3단계가 안 되면 넣지 마. "
                + "단계 수를 채우려고 입력에 없는 단계를 지어내거나, 순서라고 적히지 않은 기능들을 순서처럼 잇지 마. "
                + "링크·자료·예제 모음, 보안 도구의 공격 절차, 사용자가 따라 하는 사용 순서(설치 → 실행 같은 설명서 단계)는 그리지 마. "
                + "모음 안 예제 하나가 도는 순서는 이 프로젝트의 동작 순서가 아니니 그리지 마.";
        String count = "- 그림(flow와 columns)은 글 전체에서 2개 이하야. columns는 글보다 빨리 이해될 때만 넣고, 없어도 돼.";

        assertThat(AnalysisPrompt.SYSTEM_PROMPT)
                .containsOnlyOnce("\n" + flow + "\n")
                .containsOnlyOnce("\n" + count + "\n")
                .containsOnlyOnce("- flow: ")
                .containsOnlyOnce("- 그림(flow와 columns)은 ")
                .doesNotContain("- flow: 흐름 그림. "
                        + "순서가 있는 일(맡긴 일이 처리되는 과정, 동작 순서)이 입력에 나와 있을 때만 3~5단계로 써. "
                        + "단계마다 짧은 name과 한 줄 description. "
                        + "사용자가 따라 하는 사용 순서(설치 → 실행 같은 설명서 단계)는 쓰지 마. "
                        + "모음 안 예제 하나가 도는 순서는 이 프로젝트의 동작 순서가 아니니 그리지 마.")
                .doesNotContain("- 그림(flow와 columns)은 글보다 빨리 이해될 때만 넣고, 글 전체에서 2개 이하야. 없어도 돼.");
        for (String other : List.of(AnalysisPrompt.RETURN_SYSTEM_PROMPT, DescribePrompt.DESCRIBE_SYSTEM_PROMPT)) {
            assertThat(other).doesNotContain(flow, count);
        }
    }

    private static List<String> introSystemPrompts() {
        AnalysisPrompt prompt = new AnalysisPrompt(20_000);
        return List.of(
                prompt.request(AnalysisPromptNumberTest.input(1, 2)).systemPrompt(),
                prompt.request(AnalysisPromptNumberTest.returnInput(1, 2)).systemPrompt());
    }
}
