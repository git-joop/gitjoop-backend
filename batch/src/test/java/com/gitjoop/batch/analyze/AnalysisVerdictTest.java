package com.gitjoop.batch.analyze;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.batch.llm.LlmClientException;
import com.gitjoop.batch.llm.LlmResponse;
import org.junit.jupiter.api.Test;

/** AI 응답 판정과 실패 이유 문구 (F-024, F-036, 02-architecture.md §6.5). */
class AnalysisVerdictTest {

    private static LlmResponse response(String text, LlmResponse.StopReason stop) {
        return new LlmResponse(text, stop, 10, 10);
    }

    @Test
    void 정해진_JSON이면_전체_소개() {
        assertThat(AnalysisVerdict.judge(response(ScriptedLlmClient.VALID, LlmResponse.StopReason.END_TURN)))
                .isInstanceOfSatisfying(
                        AnalysisVerdict.Full.class,
                        full -> assertThat(full.output().hook()).isEqualTo("제목"));
    }

    @Test
    void refusal과_max_tokens는_본문이_JSON이어도_실패() {
        assertThat(AnalysisVerdict.judge(response(ScriptedLlmClient.VALID, LlmResponse.StopReason.REFUSAL)))
                .isEqualTo(new AnalysisVerdict.Failed("응답이 REFUSAL로 끝남"));
        assertThat(AnalysisVerdict.judge(response(ScriptedLlmClient.VALID, LlmResponse.StopReason.MAX_TOKENS)))
                .isEqualTo(new AnalysisVerdict.Failed("응답이 MAX_TOKENS로 끝남"));
    }

    @Test
    void 읽을_수_없는_응답은_읽지_못한_이유를_담는다() {
        assertThat(AnalysisVerdict.judge(response("  ", LlmResponse.StopReason.END_TURN)))
                .isEqualTo(new AnalysisVerdict.Failed("응답을 읽을 수 없음: 본문이 비어 있음"));
        assertThat(AnalysisVerdict.judge(response("[1]", LlmResponse.StopReason.END_TURN)))
                .isEqualTo(new AnalysisVerdict.Failed("응답을 읽을 수 없음: JSON 객체가 아님"));
        assertThat(AnalysisVerdict.judge(response(
                        "{\"hook\":\"h\",\"oneLiner\":\"o\",\"easyExplanation\":1}", LlmResponse.StopReason.END_TURN)))
                .isEqualTo(new AnalysisVerdict.Failed("응답을 읽을 수 없음: 문자열 필드가 없음 (easyExplanation)"));
        assertThat(AnalysisVerdict.judge(response("not json", LlmResponse.StopReason.OTHER)))
                .isInstanceOfSatisfying(
                        AnalysisVerdict.Failed.class,
                        f -> assertThat(f.reason()).startsWith("응답을 읽을 수 없음: JSON이 아님 ("));
    }

    @Test
    void 호출_실패는_예외_메시지를_담고_메시지가_없으면_예외_이름() {
        assertThat(AnalysisVerdict.callFailure(new LlmClientException("HTTP 529 overloaded")))
                .isEqualTo("호출 실패: HTTP 529 overloaded");
        assertThat(AnalysisVerdict.callFailure(new IllegalStateException())).isEqualTo("호출 실패: IllegalStateException");
    }
}
