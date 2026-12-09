package com.gitjoop.core.view;

import java.util.Set;

/** {@code form}: 구독 폼 (W1, W2). */
public record SubscribeForm(String email, boolean consent, Set<SubscribeError> errors) {

    public SubscribeForm {
        errors = errors == null ? Set.of() : Set.copyOf(errors);
    }

    public SubscribeForm(String email, boolean consent) {
        this(email, consent, Set.of());
    }

    public static SubscribeForm blank() {
        return new SubscribeForm("", false);
    }

    public boolean emailError() {
        return errors.contains(SubscribeError.INVALID_EMAIL);
    }

    public boolean consentError() {
        return errors.contains(SubscribeError.CONSENT_REQUIRED);
    }
}
