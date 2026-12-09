package com.gitjoop.core.subscription;

import com.gitjoop.core.view.SubscribeError;
import java.util.EnumSet;
import java.util.Set;

public record SubscribeResult(Set<SubscribeError> errors) {

    private static final SubscribeResult ACCEPTED = new SubscribeResult(Set.of());

    public SubscribeResult {
        errors = errors.isEmpty() ? Set.of() : Set.copyOf(EnumSet.copyOf(errors));
    }

    public static SubscribeResult accepted() {
        return ACCEPTED;
    }

    public static SubscribeResult rejected(Set<SubscribeError> errors) {
        if (errors.isEmpty()) {
            throw new IllegalArgumentException("거절에는 오류가 하나 이상 있어야 한다");
        }
        return new SubscribeResult(errors);
    }

    public boolean isAccepted() {
        return errors.isEmpty();
    }
}
