package com.gitjoop.core.describe;

import java.math.BigDecimal;

public record DailyAiCost(BigDecimal intro, BigDecimal describe) {

    public static final DailyAiCost ZERO = new DailyAiCost(BigDecimal.ZERO, BigDecimal.ZERO);

    public BigDecimal total() {
        return intro.add(describe);
    }

    public DailyAiCost plus(DailyAiCost other) {
        return new DailyAiCost(intro.add(other.intro), describe.add(other.describe));
    }
}
