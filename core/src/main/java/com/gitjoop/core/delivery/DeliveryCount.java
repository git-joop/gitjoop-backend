package com.gitjoop.core.delivery;

public record DeliveryCount(long runId, RecipientKind recipientKind, DeliveryStatus status, long count) {}
