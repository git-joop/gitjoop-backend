package com.gitjoop.core.delivery;

/**
 * 하루치 발송 행을 (받는 사람 종류, 상태)로 묶은 개수 ({@link DeliveryRepository#countByRunIds}, 관리 페이지 A1, F-035).
 */
public record DeliveryCount(long runId, RecipientKind recipientKind, DeliveryStatus status, long count) {}
