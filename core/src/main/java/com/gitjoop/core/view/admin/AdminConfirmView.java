package com.gitjoop.core.view.admin;

import java.time.LocalDate;

/**
 * 배치 실행 확인 화면 (F-037). 모델 속성 {@code confirm}.
 *
 * @param dateValue "2026-12-03" (hidden date)
 * @param actionUrl /admin/batch
 * @param cancelUrl /admin/runs/{date}
 */
public record AdminConfirmView(LocalDate date, String dateLabel, String dateValue,
                               String actionUrl,
                               String cancelUrl) {}
