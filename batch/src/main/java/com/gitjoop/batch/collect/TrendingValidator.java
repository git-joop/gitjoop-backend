package com.gitjoop.batch.collect;

import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

public final class TrendingValidator {

    public static final int MIN_COUNT = 10;

    private TrendingValidator() {}

    public static Optional<String> failureReason(List<TrendingItem> items) {
        if (items == null || items.size() < MIN_COUNT) {
            return Optional.of("저장소가 " + MIN_COUNT + "개 미만: " + (items == null ? 0 : items.size()) + "개");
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
