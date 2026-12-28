package com.gitjoop.batch.analyze;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.batch.llm.PromptParts;
import com.gitjoop.core.format.DisplayText;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * BE-093: AI 글 속 숫자 표기(DEC-41, 04-ui-design.md §8.4). 시스템 프롬프트의 공용 숫자 규칙, 사용자 메시지 스타 줄의
 * 서버 표기(01-backend-setup.md §5.1), hook 예시(04 §8.2·§8.4). 다시 돌아온 소개에도 넣는다(gitjoop-docs#277).
 */
class AnalysisPromptNumberTest {

    final AnalysisPrompt prompt = new AnalysisPrompt(20_000);

    static AnalysisInput input(Integer todayStars, Integer totalStars) {
        return new AnalysisInput(
                "octo/cat",
                LocalDate.of(2026, 11, 25),
                2,
                4,
                "설명",
                "Rust",
                todayStars,
                totalStars,
                Instant.parse("2026-11-18T03:00:00Z"),
                "# README",
                List.of(),
                false,
                null,
                null,
                List.of(),
                List.of());
    }

    static ReturnInput returnInput(Integer todayStars, Integer totalStars) {
        return new ReturnInput(
                "octo/cat",
                LocalDate.of(2026, 12, 13),
                3,
                todayStars,
                totalStars,
                LocalDate.of(2026, 12, 1),
                null,
                "한 줄",
                "+새 줄",
                null,
                List.of());
    }

    @Test
    void 새_소개와_돌아온_소개_시스템_프롬프트는_구분자_규칙_숫자_규칙_쓰지_않는_것_뒤에_공통_규칙_조각으로_끝난다() {
        String tail = "저장소 주인이 쓴 글이야.\n" + PromptParts.DELIMITER_RULE + "\n\n" + PromptParts.NUMBER_RULE + "\n"
                + PromptParts.CONTENT_RULE + "\n" + PromptParts.READER_RULE + "\n" + PromptParts.SOURCE_RULE + "\n"
                + PromptParts.LIST_RULE;
        assertThat(AnalysisPrompt.SYSTEM_PROMPT).endsWith(tail + "\n" + PromptParts.KIND_RULE);
        assertThat(AnalysisPrompt.RETURN_SYSTEM_PROMPT).endsWith(tail);
        assertThat(AnalysisPrompt.SYSTEM_PROMPT.split("## 숫자 표기", -1)).hasSize(2);
        assertThat(AnalysisPrompt.RETURN_SYSTEM_PROMPT.split("## 숫자 표기", -1)).hasSize(2);
    }

    @Test
    void hook_예시는_버전_표기를_쓴다() {
        assertThat(AnalysisPrompt.SYSTEM_PROMPT)
                .contains("  - 제목만 읽어도 어떤 프로젝트인지 알 수 있게 써."
                        + " 예: \"마인크래프트를 Rust로 처음부터 다시 만들었어요\", \"말로 설명하면 편집할 수 있는 영상으로 만들어 줘요\"\n")
                .doesNotContain("v3.0 하나로");
        assertThat(AnalysisPrompt.RETURN_SYSTEM_PROMPT)
                .contains("  - 마지막 소개 뒤 바뀐 사실(새 릴리스, README 바뀐 부분, CHANGELOG 추가분)을 써."
                        + " 예: \"3.0 버전에서 플러그인이 붙었어요\", \"작은 수정은 계획 없이 바로 고치게 됐어요\"\n")
                .doesNotContain("v3.0을 내고");
    }

    @ParameterizedTest
    @CsvSource({
        "45299, '45,299 (글에 쓸 때는 45.2k)'",
        "10000, '10,000 (글에 쓸 때는 10.0k)'",
        "9999, '9,999'",
        "1000000, '1,000,000 (글에 쓸 때는 1000.0k)'",
    })
    void 스타가_10000_이상이면_쉼표_값_뒤에_서버_표기를_붙인다(int stars, String expected) {
        String user = prompt.userPrompt(input(stars, stars));
        String returned = prompt.userPrompt(returnInput(stars, stars));

        for (String message : List.of(user, returned)) {
            assertThat(message).contains("- 오늘 받은 스타: " + expected + "\n").contains("- 총 스타: " + expected + "\n");
        }
    }

    @Test
    void 스타_값이_없으면_알_수_없음이다() {
        for (String message :
                List.of(prompt.userPrompt(input(null, null)), prompt.userPrompt(returnInput(null, null)))) {
            assertThat(message).contains("- 오늘 받은 스타: 알 수 없음\n", "- 총 스타: 알 수 없음\n");
        }
    }

    @Test
    void 괄호_속_표기는_화면의_총_스타_표기_함수와_같은_값이다() {
        for (int stars : new int[] {10_000, 10_099, 45_299, 99_999, 213_894, 1_000_000}) {
            assertThat(AnalysisPrompt.stars(stars)).endsWith("(글에 쓸 때는 " + DisplayText.totalStars(stars) + ")");
        }
    }
}
