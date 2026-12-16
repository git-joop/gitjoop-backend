package com.gitjoop.batch.describe;

import java.time.LocalDate;
import java.util.function.BooleanSupplier;

final class DescribeDay {

    private final LocalDate today;
    private final BooleanSupplier costOverLimit;
    private boolean limitReached;
    private int created;
    private int rewritten;
    private int judged;
    private int failed;
    private int skippedCost;

    DescribeDay(LocalDate today, BooleanSupplier costOverLimit) {
        this.today = today;
        this.costOverLimit = costOverLimit;
    }

    LocalDate today() {
        return today;
    }

    boolean overLimit() {
        if (!limitReached) {
            limitReached = costOverLimit.getAsBoolean();
        }
        return limitReached;
    }

    void countCreated() {
        created++;
    }

    void countRewritten() {
        rewritten++;
    }

    void countJudged() {
        judged++;
    }

    void countFailed() {
        failed++;
    }

    void countSkippedCost() {
        skippedCost++;
    }

    DescribeJob.Summary summary() {
        return new DescribeJob.Summary(created, rewritten, judged, failed, skippedCost);
    }
}
