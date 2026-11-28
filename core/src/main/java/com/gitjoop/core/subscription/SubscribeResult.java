package com.gitjoop.core.subscription;

import com.gitjoop.core.view.SubscribeError;
import java.util.EnumSet;
import java.util.Set;

/**
 * 구독 신청 결과. 입력 오류(형식·동의)만 구분하고, 새 주소·인증 대기·이미 구독·발송 제한은
 * 모두 같은 {@link #accepted()} 결과다 (F-002). 다른 사람의 구독 여부를 알 수 없게 하기 위함.
 *
 * @param errors 입력 오류. 받아들였으면 빈 Set
 */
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
