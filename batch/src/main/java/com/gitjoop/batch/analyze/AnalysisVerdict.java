package com.gitjoop.batch.analyze;

/**
 * AI 응답 1번의 판정 (F-023, F-024, F-036). 전체 소개로 저장할지, AI 실패({@code AI_FAILED})로 짧은 소개가 될지와
 * 그 실패 이유({@code introduction.ai_failure_reason}, 02-architecture.md §6.5)를 정하는 유일한 자리다.
 * 마감·비용 한도처럼 응답 내용과 상관없는 판단은 하지 않는다.
 */
sealed interface AnalysisVerdict {

    /** 전체 소개로 저장한다. */
    record Full(AnalysisOutput output) implements AnalysisVerdict {}

    /** AI 실패로 짧은 소개가 된다. */
    record Failed(String reason) implements AnalysisVerdict {}

    /** 도착한 응답을 판정한다: {@code refusal}·{@code max_tokens}로 끝났거나 정해진 JSON으로 읽을 수 없으면 실패. */
    static AnalysisVerdict judge(LlmResponse response) {
        if (response.stopReason() == LlmResponse.StopReason.REFUSAL
                || response.stopReason() == LlmResponse.StopReason.MAX_TOKENS) {
            return new Failed("응답이 " + response.stopReason().name() + "로 끝남");
        }
        AnalysisOutput.Read read = AnalysisOutput.read(response.text());
        if (read.output() == null) {
            return new Failed("응답을 읽을 수 없음: " + read.failure());
        }
        return new Full(read.output());
    }

    /**
     * 응답 처리 중 예상 못 한 예외(저장 오류 등)로 {@code PENDING}에 남은 행을 단계 끝에서 AI 실패로 정리할 때의 이유
     * (gitjoop-docs#105). 그때는 원인 예외를 갖고 있지 않으므로 고정 문구이고, 원인은 로그로 본다.
     */
    static final String PROCESSING_ERROR = "처리 중 오류로 결과를 저장하지 못함";

    /** 호출이 예외로 끝났을 때의 실패 이유. */
    static String callFailure(RuntimeException e) {
        String message = e.getMessage();
        return "호출 실패: " + (message != null ? message : e.getClass().getSimpleName());
    }
}
