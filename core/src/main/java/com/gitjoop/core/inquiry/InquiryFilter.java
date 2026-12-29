package com.gitjoop.core.inquiry;

import com.gitjoop.core.view.InquiryKind;
import org.jspecify.annotations.Nullable;

enum InquiryFilter {
    ALL("", "전체"),
    UNCHECKED("unchecked", "확인 안 함"),
    BUG(InquiryKind.BUG),
    OPINION(InquiryKind.OPINION),
    OTHER(InquiryKind.OTHER);

    private final String value;
    private final String label;
    private final @Nullable InquiryKind kind;

    InquiryFilter(String value, String label) {
        this.value = value;
        this.label = label;
        this.kind = null;
    }

    InquiryFilter(InquiryKind kind) {
        this.value = kind.value();
        this.label = kind.label();
        this.kind = kind;
    }

    static InquiryFilter fromValue(@Nullable String value) {
        for (InquiryFilter filter : values()) {
            if (filter.value.equals(value)) {
                return filter;
            }
        }
        return ALL;
    }

    String value() {
        return value;
    }

    String label() {
        return label;
    }

    @Nullable InquiryKind kind() {
        return kind;
    }
}
