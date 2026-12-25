package com.gitjoop.core.delivery;

import org.jspecify.annotations.Nullable;

public record DeliveryFailure(
        RecipientKind recipientKind,
        @Nullable Long subscriberId,
        @Nullable String reason) {}
