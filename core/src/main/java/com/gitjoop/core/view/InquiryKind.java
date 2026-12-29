package com.gitjoop.core.view;

import org.jspecify.annotations.Nullable;

public enum InquiryKind {
    BUG("bug", "오류 신고", "어느 화면에서 무엇이 이상했는지 적어 주세요."),
    OPINION("opinion", "의견", "있으면 좋겠는 기능이나 아쉬운 점을 적어 주세요."),
    OTHER("other", "기타", "하고 싶은 말을 적어 주세요.");

    private final String value;
    private final String label;
    private final String placeholder;

    InquiryKind(String value, String label, String placeholder) {
        this.value = value;
        this.label = label;
        this.placeholder = placeholder;
    }

    public static InquiryKind fromValue(@Nullable String value) {
        for (InquiryKind kind : values()) {
            if (kind.value.equals(value)) {
                return kind;
            }
        }
        return BUG;
    }

    public String value() {
        return value;
    }

    public String label() {
        return label;
    }

    public String placeholder() {
        return placeholder;
    }
}
