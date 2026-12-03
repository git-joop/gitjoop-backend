package com.gitjoop.core.port;

/**
 * 그날 그 레포에 AI 분석 단계와 같은 방법(지금 설정값)으로 다시 만든 AI 입력 (A4, F-036). 따로 저장하지 않는다.
 */
public record AdminPrompt(String systemPrompt, String userPrompt) {}
