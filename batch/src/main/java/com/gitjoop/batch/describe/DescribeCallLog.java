package com.gitjoop.batch.describe;

import com.gitjoop.batch.llm.AnalysisUsage;
import com.gitjoop.batch.llm.LlmRefusal;
import com.gitjoop.core.config.GitjoopProperties;
import com.gitjoop.core.describe.DescriptionCallKind;
import com.gitjoop.core.describe.DescriptionCallStatus;
import com.gitjoop.core.describe.DescriptionKind;
import com.gitjoop.core.describe.RepoDescription;
import com.gitjoop.core.describe.RepoDescriptionCall;
import com.gitjoop.core.describe.RepoDescriptionCallRepository;
import com.gitjoop.core.describe.RepoDescriptionContent;
import com.gitjoop.core.describe.RepoDescriptionRepository;
import com.gitjoop.core.log.LogSafe;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Objects;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.transaction.support.TransactionTemplate;

final class DescribeCallLog {

    private static final Logger log = LoggerFactory.getLogger(DescribeCallLog.class);

    private final RepoDescriptionRepository descriptions;
    private final RepoDescriptionCallRepository calls;
    private final GitjoopProperties properties;
    private final TransactionTemplate tx;
    private final Clock clock;

    DescribeCallLog(
            RepoDescriptionRepository descriptions,
            RepoDescriptionCallRepository calls,
            GitjoopProperties properties,
            TransactionTemplate tx,
            Clock clock) {
        this.descriptions = descriptions;
        this.calls = calls;
        this.properties = properties;
        this.tx = tx;
        this.clock = clock;
    }

    DescribeDay startDay(LocalDate today) {
        return new DescribeDay(
                today,
                () -> Objects.requireNonNull(tx.execute(status -> calls.dailyAiCost(today)))
                                .compareTo(properties.llm().dailyCostLimitUsd())
                        > 0);
    }

    void skipped(DescribeDay day, long repoId, DescriptionCallKind kind, long snapshotId) {
        skipped(day, repoId, kind, snapshotId, null);
    }

    void skipped(
            DescribeDay day, long repoId, DescriptionCallKind kind, long snapshotId, @Nullable String fallbackReason) {
        tx.executeWithoutResult(status -> {
            RepoDescriptionCall row = newCall(day, repoId, kind, DescriptionCallStatus.SKIPPED_COST, snapshotId);
            if (fallbackReason != null) {
                row.markFallbackSkipped(properties.llm().fallbackModel());
                row.setFailureReason(fallbackReason);
            }
            calls.save(row);
        });
        day.countSkippedCost();
    }

    boolean failed(
            DescribeDay day,
            long repoId,
            DescriptionCallKind kind,
            long snapshotId,
            String reason,
            @Nullable AnalysisUsage usage,
            boolean fallback) {
        Call call = new Call(repoId, kind, snapshotId, usage, fallback);
        boolean saved = save(day, call, () -> {
            RepoDescriptionCall row = answered(day, call, DescriptionCallStatus.FAILED);
            row.setFailureReason(reason);
            calls.save(row);
        });
        if (saved) {
            day.countFailed();
        }
        return saved;
    }

    boolean judged(
            DescribeDay day,
            long repoId,
            long snapshotId,
            AnalysisUsage usage,
            boolean fallback,
            DescribeOutput.Judgement judgement,
            long descriptionId,
            String readmeHash) {
        Call call = new Call(repoId, DescriptionCallKind.JUDGE, snapshotId, usage, fallback);
        boolean saved = save(day, call, () -> {
            RepoDescriptionCall row = answered(day, call, DescriptionCallStatus.OK);
            row.recordJudgement(judgement.affects(), judgement.reason());
            calls.save(row);
            if (!judgement.affects()) {
                descriptions.findById(descriptionId).ifPresent(d -> d.markNoImpact(readmeHash));
            }
        });
        if (saved) {
            day.countJudged();
        }
        return saved;
    }

    boolean described(
            DescribeDay day,
            long repoId,
            DescriptionCallKind kind,
            DescriptionKind descriptionKind,
            RepoDescriptionContent content,
            long snapshotId,
            AnalysisUsage usage,
            boolean fallback) {
        Call call = new Call(repoId, kind, snapshotId, usage, fallback);
        return save(day, call, () -> {
            descriptions.findCurrent(repoId).ifPresent(old -> {
                old.retire();
                descriptions.flush();
            });
            RepoDescription description = descriptions.save(
                    new RepoDescription(repoId, descriptionKind, day.today(), content, snapshotId, clock.instant()));
            RepoDescriptionCall row = answered(day, call, DescriptionCallStatus.OK);
            row.setDescriptionId(description.getId());
            calls.save(row);
        });
    }

    private boolean save(DescribeDay day, Call call, Runnable work) {
        try {
            tx.executeWithoutResult(status -> work.run());
            return true;
        } catch (RuntimeException e) {
            DescribeInterrupt.check(e);
            log.error("레포 설명 {} 결과를 저장하지 못함 (레포 {})", call.kind(), call.repoId(), e);
            saveNotStored(day, call, e);
            return false;
        }
    }

    private void saveNotStored(DescribeDay day, Call call, RuntimeException cause) {
        try {
            tx.executeWithoutResult(status -> {
                RepoDescriptionCall row =
                        newCall(day, call.repoId(), call.kind(), DescriptionCallStatus.FAILED, call.snapshotId());
                AnalysisUsage usage = call.usage();
                if (usage != null) {
                    row.recordResponse(usage.model(), usage.inputTokens(), usage.outputTokens(), usage.cost(), "");
                    if (usage.refusal() != null) {
                        row.recordRefusal(null, null);
                    }
                }
                if (call.fallback()) {
                    row.markFallback();
                }
                row.setFailureReason("저장 실패: " + LogSafe.describe(cause));
                calls.save(row);
            });
        } catch (RuntimeException e) {
            DescribeInterrupt.check(e);
            throw new CallNotRecordedException(call.repoId(), e);
        }
        day.countFailed();
    }

    private RepoDescriptionCall answered(DescribeDay day, Call call, DescriptionCallStatus status) {
        RepoDescriptionCall row = newCall(day, call.repoId(), call.kind(), status, call.snapshotId());
        AnalysisUsage usage = call.usage();
        if (usage != null) {
            recordUsage(row, usage);
        }
        if (call.fallback()) {
            row.markFallback();
        }
        return row;
    }

    private RepoDescriptionCall newCall(
            DescribeDay day, long repoId, DescriptionCallKind kind, DescriptionCallStatus status, long snapshotId) {
        return new RepoDescriptionCall(repoId, kind, day.today(), status, snapshotId, clock.instant());
    }

    private static void recordUsage(RepoDescriptionCall row, AnalysisUsage usage) {
        row.recordResponse(usage.model(), usage.inputTokens(), usage.outputTokens(), usage.cost(), usage.rawOutput());
        LlmRefusal refusal = usage.refusal();
        if (refusal != null) {
            row.recordRefusal(refusal.category(), refusal.explanation());
        }
    }

    private record Call(
            long repoId,
            DescriptionCallKind kind,
            long snapshotId,
            @Nullable AnalysisUsage usage,
            boolean fallback) {}
}
