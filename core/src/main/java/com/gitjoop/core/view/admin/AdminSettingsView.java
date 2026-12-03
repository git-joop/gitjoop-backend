package com.gitjoop.core.view.admin;

import java.util.List;

/**
 * A5 설정 확인 (02-architecture.md §6.5). 모델 속성 {@code settings}. 비밀값은 담지 않는다.
 *
 * @param dailyCostLimit  "$5.00"
 * @param scheduleEnabled {@code gitjoop.schedule.enabled} (기본 true)
 * @param deadlineEnabled {@code gitjoop.analyze.deadline-enabled} (기본 true)
 * @param secrets         GITHUB_TOKEN, ANTHROPIC_API_KEY, RESEND_API_KEY, RESEND_WEBHOOK_SECRET, DISCORD_WEBHOOK_URL 순
 */
public record AdminSettingsView(String environmentLabel, boolean previewMode, String llmModel, String llmEffort,
                                String dailyCostLimit,
                                boolean scheduleEnabled, boolean deadlineEnabled,
                                String publicBaseUrl, String operatorAddress,
                                List<AdminSecretView> secrets) {}
