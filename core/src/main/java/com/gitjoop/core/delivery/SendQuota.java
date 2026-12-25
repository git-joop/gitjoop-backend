package com.gitjoop.core.delivery;

import java.util.Arrays;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

public enum SendQuota {
    DAILY("하루", "하루 발송 한도를 넘어 보내지 않았습니다."),
    MONTHLY("한 달", "한 달 발송 한도를 넘어 보내지 않았습니다.");

    private final String label;
    private final String failureReason;

    SendQuota(String label, String failureReason) {
        this.label = label;
        this.failureReason = failureReason;
    }

    public String label() {
        return label;
    }

    public String failureReason() {
        return failureReason;
    }

    public static Optional<SendQuota> ofFailureReason(@Nullable String failureReason) {
        return Arrays.stream(values())
                .filter(quota -> quota.failureReason.equals(failureReason))
                .findFirst();
    }
}
