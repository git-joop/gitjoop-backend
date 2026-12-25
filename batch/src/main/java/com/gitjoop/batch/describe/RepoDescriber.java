package com.gitjoop.batch.describe;

import com.gitjoop.batch.llm.AnalysisUsage;
import com.gitjoop.batch.llm.LlmClient;
import com.gitjoop.batch.llm.LlmFallback;
import com.gitjoop.batch.llm.LlmRefusal;
import com.gitjoop.batch.llm.LlmRequest;
import com.gitjoop.batch.llm.LlmResponse;
import com.gitjoop.core.config.GitjoopProperties;
import com.gitjoop.core.describe.DescriptionCallKind;
import com.gitjoop.core.describe.DescriptionKind;
import com.gitjoop.core.describe.RepoDescriptionContent;
import com.gitjoop.core.log.LogSafe;
import java.util.Objects;
import java.util.Optional;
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
        if (!(answer(day, repoId, DescriptionCallKind.JUDGE, source.snapshotId(), request) instanceof Answer answer)) {
            return;
        }
        String stopFailure = LlmFallback.stopFailure(answer.response());
        DescribeOutput.JudgeRead read = stopFailure == null
                ? DescribeOutput.readJudgement(answer.response().text())
                : null;
        if (read == null || read.judgement() == null) {
            String reason = stopFailure != null
                    ? stopFailure
                    : "응답을 읽을 수 없음: " + Objects.requireNonNull(read).failure();
            failed(day, repoId, DescriptionCallKind.JUDGE, source.snapshotId(), answer, reason);
            return;
        }
        DescribeOutput.Judgement judgement = read.judgement();
        boolean saved = callLog.judged(
                day,
                repoId,
                source.snapshotId(),
                answer.usage(),
                answer.fallback(),
                judgement,
                state.descriptionId(),
                decision.readmeHash());
        if (saved && judgement.affects()) {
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
        Answer answer;
        switch (answer(day, repoId, kind, source.snapshotId(), prompt.describe(input))) {
            case NoAnswer none -> {
                return none.outcome();
            }
            case Answer received -> answer = received;
        }
        String stopFailure = LlmFallback.stopFailure(answer.response());
        DescribeOutput.Read read =
                stopFailure == null ? DescribeOutput.read(answer.response().text()) : null;
        if (read == null || read.content() == null) {
            String reason = stopFailure != null
                    ? stopFailure
                    : "응답을 읽을 수 없음: " + Objects.requireNonNull(read).failure();
            failed(day, repoId, kind, source.snapshotId(), answer, reason);
            return Outcome.FAILED;
        }
        RepoDescriptionContent content = read.content();
        RepoDescriptionContent saved = kind == DescriptionCallKind.NEW ? withoutChangeNote(content) : content;
        DescriptionKind descriptionKind = switch (kind) {
            case NEW -> DescriptionKind.NEW;
            case ADMIN -> DescriptionKind.ADMIN;
            case REWRITE, JUDGE -> DescriptionKind.REWRITE;
        };
        if (!callLog.described(
                day, repoId, kind, descriptionKind, saved, source.snapshotId(), answer.usage(), answer.fallback())) {
            return Outcome.FAILED;
        }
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

    private Reply answer(DescribeDay day, long repoId, DescriptionCallKind kind, long snapshotId, LlmRequest request) {
        LlmResponse response = call(day, repoId, kind, snapshotId, request, null);
        if (response == null) {
            return new NoAnswer(Outcome.FAILED);
        }
        AnalysisUsage usage = AnalysisUsage.of(request.model(), response, properties.llm());
        if (!LlmFallback.retries(request, response)) {
            return new Answer(response, usage, null);
        }
        LlmRefusal refusal = Objects.requireNonNull(usage.refusal());
        if (!callLog.failed(day, repoId, kind, snapshotId, refusal.describe(), usage, false)) {
            return new NoAnswer(Outcome.FAILED);
        }
        log.warn("레포 설명 {} 거절 (레포 {}): {}. 다시 요청 모델로 1번 더 부릅니다", kind, repoId, refusal.describe());
        if (day.overLimit()) {
            callLog.skipped(day, repoId, kind, snapshotId, LlmFallback.costLimitAfterRefusal(refusal));
            return new NoAnswer(Outcome.COST_LIMIT);
        }
        LlmRequest fallback = request.toFallback();
        LlmResponse second = call(day, repoId, kind, snapshotId, fallback, refusal);
        if (second == null) {
            return new NoAnswer(Outcome.FAILED);
        }
        return new Answer(second, AnalysisUsage.of(fallback.model(), second, properties.llm()), refusal);
    }

    private @Nullable LlmResponse call(
            DescribeDay day,
            long repoId,
            DescriptionCallKind kind,
            long snapshotId,
            LlmRequest request,
            @Nullable LlmRefusal refusal) {
        try {
            return llm.complete(request);
        } catch (RuntimeException e) {
            DescribeInterrupt.check(e);
            log.warn("레포 설명 {} AI 호출 실패 (레포 {}): {}", kind, repoId, LogSafe.describe(e));
            String message = e.getMessage();
            String failure =
                    "호출 실패: " + (message != null ? message : e.getClass().getSimpleName());
            callLog.failed(
                    day,
                    repoId,
                    kind,
                    snapshotId,
                    refusal == null ? failure : LlmFallback.afterRefusal(refusal, properties.llm(), failure),
                    null,
                    refusal != null);
            return null;
        }
    }

    private void failed(
            DescribeDay day, long repoId, DescriptionCallKind kind, long snapshotId, Answer answer, String failure) {
        LlmRefusal refusal = answer.refusedBefore();
        String reason = refusal == null ? failure : LlmFallback.afterRefusal(refusal, properties.llm(), failure);
        callLog.failed(day, repoId, kind, snapshotId, reason, answer.usage(), answer.fallback());
        log.warn("레포 설명 {} 실패 (레포 {}): {}", kind, repoId, reason);
    }

    private sealed interface Reply permits Answer, NoAnswer {}

    private record NoAnswer(Outcome outcome) implements Reply {}

    private record Answer(
            LlmResponse response,
            AnalysisUsage usage,
            @Nullable LlmRefusal refusedBefore) implements Reply {

        boolean fallback() {
            return refusedBefore != null;
        }
    }
}
