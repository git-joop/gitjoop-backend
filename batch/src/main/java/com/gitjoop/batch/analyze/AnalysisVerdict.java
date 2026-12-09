package com.gitjoop.batch.analyze;

sealed interface AnalysisVerdict {

    record Full(AnalysisOutput output) implements AnalysisVerdict {}

    record Failed(String reason) implements AnalysisVerdict {}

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

    static final String PROCESSING_ERROR = "처리 중 오류로 결과를 저장하지 못함";

    static String callFailure(RuntimeException e) {
        String message = e.getMessage();
        return "호출 실패: " + (message != null ? message : e.getClass().getSimpleName());
    }
}
