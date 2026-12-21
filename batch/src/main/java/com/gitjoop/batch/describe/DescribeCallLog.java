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
import java.time.Clock;
import java.time.LocalDate;
import java.util.Objects;
import org.jspecify.annotations.Nullable;
import org.springframework.transaction.support.TransactionTemplate;

final class DescribeCallLog {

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

    void failed(
            DescribeDay day,
            long repoId,
            DescriptionCallKind kind,
            long snapshotId,
            String reason,
            @Nullable AnalysisUsage usage,
            boolean fallback) {
        tx.executeWithoutResult(status -> {
            RepoDescriptionCall row = newCall(day, repoId, kind, DescriptionCallStatus.FAILED, snapshotId);
            if (usage != null) {
                recordUsage(row, usage);
            }
            if (fallback) {
                row.markFallback();
            }
            row.setFailureReason(reason);
            calls.save(row);
        });
        day.countFailed();
    }

    void judged(
            DescribeDay day,
            long repoId,
            long snapshotId,
            AnalysisUsage usage,
            boolean fallback,
            DescribeOutput.Judgement judgement,
            long descriptionId,
            String readmeHash) {
        tx.executeWithoutResult(status -> {
            RepoDescriptionCall row =
                    newCall(day, repoId, DescriptionCallKind.JUDGE, DescriptionCallStatus.OK, snapshotId);
            recordUsage(row, usage);
            if (fallback) {
                row.markFallback();
            }
            row.recordJudgement(judgement.affects(), judgement.reason());
            calls.save(row);
            if (!judgement.affects()) {
                descriptions.findById(descriptionId).ifPresent(d -> d.markNoImpact(readmeHash));
            }
        });
        day.countJudged();
    }

    void described(
            DescribeDay day,
            long repoId,
            DescriptionCallKind kind,
            DescriptionKind descriptionKind,
            RepoDescriptionContent content,
            long snapshotId,
            AnalysisUsage usage,
            boolean fallback) {
        tx.executeWithoutResult(status -> {
            descriptions.findCurrent(repoId).ifPresent(old -> {
                old.retire();
                descriptions.flush();
            });
            RepoDescription description = descriptions.save(
                    new RepoDescription(repoId, descriptionKind, day.today(), content, snapshotId, clock.instant()));
            RepoDescriptionCall row = newCall(day, repoId, kind, DescriptionCallStatus.OK, snapshotId);
            recordUsage(row, usage);
            if (fallback) {
                row.markFallback();
            }
            row.setDescriptionId(description.getId());
            calls.save(row);
        });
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
}
