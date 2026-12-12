package com.gitjoop.core.view;

public record InlineSpan(InlineKind kind, String text) {

    public boolean bold() {
        return kind == InlineKind.BOLD;
    }

    public boolean code() {
        return kind == InlineKind.CODE;
    }

    public boolean plain() {
        return kind == InlineKind.TEXT;
    }
}
