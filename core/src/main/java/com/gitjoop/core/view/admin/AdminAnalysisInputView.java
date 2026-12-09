package com.gitjoop.core.view.admin;

import java.time.LocalDate;

/**
 * A4 AI 입력 (F-036). 모델 속성 {@code input}.
 *
 * @param backUrl      /admin/runs/{date}#{anchorId}
 * @param systemPrompt 입력이 없으면(상세 수집 실패) null
 * @param userPrompt   입력이 없으면(상세 수집 실패) null
 */
public record AdminAnalysisInputView(
        LocalDate date, String dateLabel, String fullName, String backUrl, String systemPrompt, String userPrompt) {

    public boolean hasPrompt() {
        return systemPrompt != null || userPrompt != null;
    }
}
