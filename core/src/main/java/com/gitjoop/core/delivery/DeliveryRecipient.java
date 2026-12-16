package com.gitjoop.core.delivery;

public record DeliveryRecipient(RecipientKind kind, Long subscriberId, String email, String unsubscribeToken) {}
