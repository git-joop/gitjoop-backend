package com.gitjoop.batch.llm;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.core.config.GitjoopProperties;
import com.gitjoop.core.testsupport.TestGitjoopProperties;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** BE-106: 거절 뒤 다시 요청의 판단·청구 여부·비용·실패 이유 문구 (01-backend-setup.md §5.1, 02-architecture.md §6.5, DEC-45). */
class LlmFallbackTest {

    final GitjoopProperties.Llm llm = TestGitjoopProperties.bind().llm();

    static LlmResponse refusal(String category, long outputTokens) {
        return new LlmResponse("", LlmResponse.StopReason.REFUSAL, 1_000_000, outputTokens, category, "설명");
    }

    @Test
    void 다시_요청_모델은_설정값이고_기본은_Opus_4_8과_단가_5_25다() {
        assertThat(llm.fallbackModel()).isEqualTo("claude-opus-4-8");
        assertThat(llm.fallbackInputPricePerMtok()).isEqualByComparingTo("5");
        assertThat(llm.fallbackOutputPricePerMtok()).isEqualByComparingTo("25");
        assertThat(LlmFallback.modelId(LlmRequest.Model.MAIN, llm)).isEqualTo("claude-opus-5-6");
        assertThat(LlmFallback.modelId(LlmRequest.Model.FALLBACK, llm)).isEqualTo("claude-opus-4-8");
    }

    @Test
    void 요청의_4인자_생성자는_주_모델이고_toFallback은_모델만_바꾼다() {
        LlmRequest request = new LlmRequest("시스템", "사용자", "{}", 16_000);

        assertThat(request.model()).isEqualTo(LlmRequest.Model.MAIN);
        assertThat(request.toFallback())
                .isEqualTo(new LlmRequest("시스템", "사용자", "{}", 16_000, LlmRequest.Model.FALLBACK));
        assertThat(new LlmResponse("t", LlmResponse.StopReason.END_TURN, 1, 2).refusalCategory())
                .isNull();
    }

    @Test
    void 주_모델의_거절만_다시_요청한다() {
        LlmRequest main = new LlmRequest("s", "u", "{}", 1);
        LlmResponse refused = refusal("cyber", 0);

        assertThat(LlmFallback.retries(main, refused)).isTrue();
        assertThat(LlmFallback.retries(main.toFallback(), refused))
                .as("다시 요청이 또 거절")
                .isFalse();
        for (LlmResponse.StopReason other : new LlmResponse.StopReason[] {
            LlmResponse.StopReason.END_TURN, LlmResponse.StopReason.MAX_TOKENS, LlmResponse.StopReason.OTHER
        }) {
            assertThat(LlmFallback.retries(main, new LlmResponse("", other, 1, 1)))
                    .isFalse();
        }
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"cyber", "cryptanalysis", "general_harms"})
    void 출력_0토큰이고_청구되지_않는_분류의_거절은_비용_0이고_토큰_수는_남는다(String category) {
        AnalysisUsage usage = AnalysisUsage.of(LlmRequest.Model.MAIN, refusal(category, 0), llm);

        assertThat(usage.cost()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(usage.inputTokens()).isEqualTo(1_000_000);
        assertThat(usage.refusal()).isEqualTo(new LlmRefusal("claude-opus-5-6", category, "설명"));
    }

    @Test
    void 분류_없는_출력_0토큰_거절도_비용_0이다() {
        assertThat(AnalysisUsage.of(LlmRequest.Model.MAIN, refusal(null, 0), llm)
                        .cost())
                .isEqualByComparingTo(BigDecimal.ZERO);
    }

    @ParameterizedTest(name = "[{0}]")
    @ValueSource(strings = {"", " ", "\t"})
    void 빈_분류의_출력_0토큰_거절은_분류_없음과_같이_비용_0이다(String category) {
        assertThat(LlmFallback.billed(refusal(category, 0))).isFalse();
        assertThat(AnalysisUsage.of(LlmRequest.Model.MAIN, refusal(category, 0), llm)
                        .cost())
                .isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(LlmFallback.stopFailure(refusal(category, 0))).isEqualTo("거절(분류 없음)");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"bio", "frontier_llm", "reasoning_extraction", "처음_보는_분류"})
    void 그_밖의_분류_거절은_토큰_곱하기_요청_모델_단가다(String category) {
        assertThat(AnalysisUsage.of(LlmRequest.Model.MAIN, refusal(category, 0), llm)
                        .cost())
                .isEqualByComparingTo("4");
        assertThat(AnalysisUsage.of(LlmRequest.Model.FALLBACK, refusal(category, 0), llm)
                        .cost())
                .isEqualByComparingTo("5");
    }

    @Test
    void 출력이_있는_중간_거절은_청구되지_않는_분류여도_청구된다() {
        assertThat(AnalysisUsage.of(LlmRequest.Model.MAIN, refusal("cyber", 1_000_000), llm)
                        .cost())
                .isEqualByComparingTo("24");
    }

    @Test
    void 정상_응답의_비용은_요청_모델의_단가다() {
        LlmResponse ok = new LlmResponse("{}", LlmResponse.StopReason.END_TURN, 1_000_000, 1_000_000);

        AnalysisUsage main = AnalysisUsage.of(LlmRequest.Model.MAIN, ok, llm);
        AnalysisUsage fallback = AnalysisUsage.of(LlmRequest.Model.FALLBACK, ok, llm);

        assertThat(main.cost()).isEqualByComparingTo("24");
        assertThat(main.model()).isEqualTo("claude-opus-5-6");
        assertThat(main.refusal()).isNull();
        assertThat(fallback.cost()).isEqualByComparingTo("30");
        assertThat(fallback.model()).isEqualTo("claude-opus-4-8");
    }

    @Test
    void 두_시도의_사용량은_토큰과_비용을_더하고_본문과_모델은_마지막_거절은_처음_것이다() {
        AnalysisUsage first = AnalysisUsage.of(LlmRequest.Model.MAIN, refusal("cyber", 0), llm);
        AnalysisUsage second = AnalysisUsage.of(
                LlmRequest.Model.FALLBACK, new LlmResponse("끝", LlmResponse.StopReason.END_TURN, 10, 20), llm);

        AnalysisUsage both = first.then(second);

        assertThat(both.inputTokens()).isEqualTo(1_000_010);
        assertThat(both.outputTokens()).isEqualTo(20);
        assertThat(both.cost()).isEqualByComparingTo(second.cost());
        assertThat(both.rawOutput()).isEqualTo("끝");
        assertThat(both.model()).isEqualTo("claude-opus-4-8");
        assertThat(both.refusal()).isEqualTo(first.refusal());
    }

    @Test
    void 실패_이유_문구() {
        LlmRefusal cyber = new LlmRefusal("claude-opus-5-5", "cyber", "설명");
        LlmRefusal none = new LlmRefusal("claude-opus-5-5", null, null);

        assertThat(cyber.describe()).isEqualTo("claude-opus-5-5 거절(cyber)");
        assertThat(none.describe()).isEqualTo("claude-opus-5-5 거절(분류 없음)");
        assertThat(LlmFallback.stopFailure(refusal(null, 0))).isEqualTo("거절(분류 없음)");
        assertThat(LlmFallback.stopFailure(refusal("bio", 0))).isEqualTo("거절(bio)");
        assertThat(LlmFallback.stopFailure(new LlmResponse("", LlmResponse.StopReason.MAX_TOKENS, 1, 1)))
                .isEqualTo("응답이 MAX_TOKENS로 끝남");
        assertThat(LlmFallback.stopFailure(new LlmResponse("", LlmResponse.StopReason.END_TURN, 1, 1)))
                .isNull();
        assertThat(LlmFallback.afterRefusal(cyber, llm, "거절(분류 없음)"))
                .isEqualTo("claude-opus-5-5 거절(cyber) 뒤 claude-opus-4-8: 거절(분류 없음)");
        assertThat(LlmFallback.costLimitAfterRefusal(cyber)).isEqualTo("claude-opus-5-5 거절(cyber) 뒤 비용 한도로 다시 요청하지 않음");
    }

    @Test
    void BE_161_형식_맞추기_실패는_실패_이유가_있고_다시_요청하지_않으며_비용은_토큰_곱하기_단가다() {
        LlmRequest main = new LlmRequest("s", "u", "{}", 1);
        LlmResponse failed = new LlmResponse("{}", LlmResponse.StopReason.SCHEMA_FAILED, 1_000_000, 1_000_000);

        assertThat(LlmFallback.stopFailure(failed)).isEqualTo("응답이 정해진 형식에 맞지 않음 (schema_enforcement_failed)");
        assertThat(LlmFallback.retries(main, failed)).isFalse();
        assertThat(LlmFallback.retries(main.toFallback(), failed)).isFalse();
        assertThat(AnalysisUsage.of(LlmRequest.Model.MAIN, failed, llm).cost()).isEqualByComparingTo("24");
        assertThat(AnalysisUsage.of(LlmRequest.Model.FALLBACK, failed, llm).cost())
                .isEqualByComparingTo("30");
        assertThat(AnalysisUsage.of(LlmRequest.Model.MAIN, failed, llm).refusal())
                .isNull();
        assertThat(LlmFallback.stopFailure(new LlmResponse("", LlmResponse.StopReason.OTHER, 1, 1)))
                .as("그 밖의 끝난 이유는 그대로 실패로 보지 않음")
                .isNull();
    }
}
