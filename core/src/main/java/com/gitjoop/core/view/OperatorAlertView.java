package com.gitjoop.core.view;

import java.time.LocalDate;

/** {@code alert}: 운영자 알림 메일 (mail/operator-alert.txt). */
public record OperatorAlertView(
        AlertType type,
        String typeLabel, // "수집 실패" 등
        LocalDate date,
        String message) {}
