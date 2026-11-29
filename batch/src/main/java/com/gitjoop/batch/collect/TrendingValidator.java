package com.gitjoop.batch.collect;

import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * 수집 성공 판단 (F-015, planning/03 §4.1).
 * 레포가 {@value #MIN_COUNT}개 미만이거나 이름·순위·스타 수(총 스타, 오늘 스타)가 빈 항목이 있으면 실패다.
 * 같은 순위·같은 레포가 두 번 나오는 목록도 페이지 구조가 바뀐 것으로 보고 실패로 둔다.
 */
public final class TrendingValidator {

    public static final int MIN_COUNT = 10;

    private TrendingValidator() {}

    /** 실패면 실패 이유, 성공이면 빈 값. */
    public static Optional<String> failureReason(List<TrendingItem> items) {
        if (items == null || items.size() < MIN_COUNT) {
            return Optional.of("레포가 " + MIN_COUNT + "개 미만: " + (items == null ? 0 : items.size()) + "개");
        }
        Set<Integer> ranks = new HashSet<>();
        Set<String> names = new HashSet<>();
        for (int i = 0; i < items.size(); i++) {
            TrendingItem item = items.get(i);
            String at = (i + 1) + "번째 항목";
            if (item.rank() == null) {
                return Optional.of(at + "의 순위가 비어 있음");
            }
            if (item.fullName() == null || item.fullName().isBlank()) {
                return Optional.of(at + "의 이름이 비어 있음");
            }
            if (item.totalStars() == null) {
                return Optional.of(at + "(" + item.fullName() + ")의 총 스타 수가 비어 있음");
            }
            if (item.todayStars() == null) {
                return Optional.of(at + "(" + item.fullName() + ")의 오늘 스타 수가 비어 있음");
            }
            if (!ranks.add(item.rank())) {
                return Optional.of("순위 " + item.rank() + "이(가) 두 번 나옴");
            }
            if (!names.add(item.fullName())) {
                return Optional.of(item.fullName() + "이(가) 두 번 나옴");
            }
        }
        return Optional.empty();
    }
}
