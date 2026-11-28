package com.gitjoop.core.view;

/** {@code form}: 구독 폼 (W1, W2). */
public record SubscribeForm(String email, boolean consent) {

    public static SubscribeForm blank() {
        return new SubscribeForm("", false);
    }
}
