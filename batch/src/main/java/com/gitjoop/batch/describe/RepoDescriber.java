package com.gitjoop.batch.describe;

import com.gitjoop.batch.llm.AnalysisUsage;
import com.gitjoop.batch.llm.LlmClient;
import com.gitjoop.batch.llm.LlmRequest;
import com.gitjoop.batch.llm.LlmResponse;
import com.gitjoop.core.config.GitjoopProperties;
import com.gitjoop.core.describe.DescriptionCallKind;
import com.gitjoop.core.describe.DescriptionKind;
import com.gitjoop.core.describe.RepoDescriptionContent;
import com.gitjoop.core.log.LogSafe;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CancellationException;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

final class RepoDescriber {

    private static final Logger log = LoggerFactory.getLogger(RepoDescriber.class);

    enum Outcome {
        DONE,
        FAILED,
        COST_LIMIT
    }

    private final LlmClient llm;
    private final DescribePrompt prompt;
    private final GitjoopProperties properties;
    private final DescribeLookup lookup;
    private final DescribeCallLog callLog;

    RepoDescriber(
            LlmClient llm,
            DescribePrompt prompt,
            GitjoopProperties properties,
            DescribeLookup lookup,
            DescribeCallLog callLog) {
        this.llm = llm;
        this.prompt = prompt;
        this.properties = properties;
        this.lookup = lookup;
        this.callLog = callLog;
    }

    void judge(
            DescribeDay day,
            long repoId,
            DescribeSource source,
            CurrentDescription state,
            ReadmeChangeJudge.Decision decision) {
        String diff = Objects.requireNonNull(decision.diff());
        if (day.overLimit()) {
            callLog.skipped(day, repoId, DescriptionCallKind.JUDGE, source.snapshotId());
            return;
        }
        LlmRequest request = prompt.judge(source.fullName(), diff, state.content());
        LlmResponse response = call(day, repoId, DescriptionCallKind.JUDGE, source.snapshotId(), request);
        if (response == null) {
            return;
        }
        AnalysisUsage usage = AnalysisUsage.of(response, properties.llm());
        String stopFailure = stopFailure(response);
        DescribeOutput.JudgeRead read = stopFailure == null ? DescribeOutput.readJudgement(response.text()) : null;
        if (read == null || read.judgement() == null) {
            String reason = stopFailure != null
                    ? stopFailure
                    : "응답을 읽을 수 없음: " + Objects.requireNonNull(read).failure();
            failed(day, repoId, DescriptionCallKind.JUDGE, source.snapshotId(), reason, usage);
            return;
        }
        DescribeOutput.Judgement judgement = read.judgement();
        callLog.judged(
                day, repoId, source.snapshotId(), usage, judgement, state.descriptionId(), decision.readmeHash());
        if (judgement.affects()) {
            describe(day, repoId, source, DescriptionCallKind.REWRITE, diff);
        }
    }

    Outcome describe(
            DescribeDay day,
            long repoId,
            DescribeSource source,
            DescriptionCallKind kind,
            @Nullable String readmeDiff) {
        if (day.overLimit()) {
            callLog.skipped(day, repoId, kind, source.snapshotId());
            return Outcome.COST_LIMIT;
        }
        Optional<RepoDescriptionContent> current = lookup.currentContent(repoId);
        String diff = readmeDiff;
        if (current.isPresent() && diff == null) {
            diff = ReadmeChangeJudge.diff(lookup.baseReadme(repoId), source.readme());
        }
        DescribeInput input = new DescribeInput(
                source.fullName(),
                source.githubDescription(),
                source.topics(),
                source.language(),
                source.licenseName(),
                source.licenseSpdx(),
                source.readme(),
                current.orElse(null),
                current.isPresent() ? diff : null);
        LlmResponse response = call(day, repoId, kind, source.snapshotId(), prompt.describe(input));
        if (response == null) {
            return Outcome.FAILED;
        }
        AnalysisUsage usage = AnalysisUsage.of(response, properties.llm());
        String stopFailure = stopFailure(response);
        DescribeOutput.Read read = stopFailure == null ? DescribeOutput.read(response.text()) : null;
        if (read == null || read.content() == null) {
            String reason = stopFailure != null
                    ? stopFailure
                    : "응답을 읽을 수 없음: " + Objects.requireNonNull(read).failure();
            failed(day, repoId, kind, source.snapshotId(), reason, usage);
            return Outcome.FAILED;
        }
        RepoDescriptionContent content = read.content();
        RepoDescriptionContent saved = kind == DescriptionCallKind.NEW ? withoutChangeNote(content) : content;
        DescriptionKind descriptionKind = switch (kind) {
            case NEW -> DescriptionKind.NEW;
            case ADMIN -> DescriptionKind.ADMIN;
            case REWRITE, JUDGE -> DescriptionKind.REWRITE;
        };
        callLog.described(day, repoId, kind, descriptionKind, saved, source.snapshotId(), usage);
        if (current.isPresent()) {
            day.countRewritten();
        } else {
            day.countCreated();
        }
        log.info("레포 설명 {} 성공: {}", kind, source.fullName());
        return Outcome.DONE;
    }

    private static RepoDescriptionContent withoutChangeNote(RepoDescriptionContent c) {
        return new RepoDescriptionContent(c.summary(), c.features(), c.category(), c.what(), c.how(), c.who(), null);
    }

    private @Nullable LlmResponse call(
            DescribeDay day, long repoId, DescriptionCallKind kind, long snapshotId, LlmRequest request) {
        try {
            return llm.complete(request);
        } catch (RuntimeException e) {
            if (Thread.currentThread().isInterrupted()) {
                CancellationException cancelled = new CancellationException("레포 설명 작업이 인터럽트되어 중단됨");
                cancelled.initCause(e);
                throw cancelled;
            }
            log.warn("레포 설명 {} AI 호출 실패 (레포 {}): {}", kind, repoId, LogSafe.describe(e));
            String message = e.getMessage();
            callLog.failed(
                    day,
                    repoId,
                    kind,
                    snapshotId,
                    "호출 실패: " + (message != null ? message : e.getClass().getSimpleName()),
                    null);
            return null;
        }
    }

    private void failed(
            DescribeDay day,
            long repoId,
            DescriptionCallKind kind,
            long snapshotId,
            String reason,
            AnalysisUsage usage) {
        callLog.failed(day, repoId, kind, snapshotId, reason, usage);
        log.warn("레포 설명 {} 실패 (레포 {}): {}", kind, repoId, reason);
    }

    private static @Nullable String stopFailure(LlmResponse response) {
        if (response.stopReason() == LlmResponse.StopReason.REFUSAL
                || response.stopReason() == LlmResponse.StopReason.MAX_TOKENS) {
            return "응답이 " + response.stopReason().name() + "로 끝남";
        }
        return null;
    }
}
