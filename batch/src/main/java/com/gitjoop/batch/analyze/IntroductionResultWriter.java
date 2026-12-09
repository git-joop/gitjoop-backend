package com.gitjoop.batch.analyze;

import com.gitjoop.core.intro.AnalysisStatus;
import com.gitjoop.core.intro.Introduction;
import com.gitjoop.core.intro.ShortReason;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.time.Clock;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * AI 분석 결과를 소개 행에 저장한다 (F-023, F-024, F-025, F-032). 메서드마다 트랜잭션 하나다.
 *
 * <ul>
 *   <li><b>행 잠금</b>: 저장할 소개 행을 {@code PESSIMISTIC_WRITE}로 잠그고, 아직 {@code PENDING}일 때만 바꾼다.
 *       다른 쪽(마감 정리 등)이 먼저 바꿨으면 결과를 버리되, 응답이 왔다면(늦게 온 응답) 비용이 아직 없는 행에
 *       토큰·비용과 응답 본문만 남긴다(누적 비용에 들어감).
 *   <li><b>AI 원본 출력·실패 이유</b>(F-036): 토큰·비용을 남길 때마다 응답 본문을 {@code ai_raw_output}에 함께 남긴다.
 *       AI 실패면 {@code ai_failure_reason}에 이유를 남기고(처리 중 오류로 남은 행의 단계 끝 정리 포함), 전체 소개면 비운다.
 *       마감·비용 한도 짧은 소개는 채우지 않는다.
 *   <li><b>근거</b>(DEC-13): {@code evidenceIds}는 그 레포 입력에서 허용한 값만 남기고, 걸러서 하나도 남지 않으면
 *       {@code reason}도 {@code null}로 저장한다.
 *   <li><b>다시 분석</b>(F-038, 02-architecture.md §6.5): {@link #saveReanalysis}·{@link #saveReanalysisFailure}는 분석
 *       상태와 상관없이 그 행을 바꾸고, 토큰·비용은 덮어쓰지 않고 더한다.
 * </ul>
 */
@Component
class IntroductionResultWriter {

    private final EntityManager em;
    private final TransactionTemplate tx;
    private final Clock clock;

    IntroductionResultWriter(EntityManager em, PlatformTransactionManager transactionManager, Clock clock) {
        this.em = em;
        this.tx = new TransactionTemplate(transactionManager);
        this.clock = clock;
    }

    /** 전체 소개로 저장한다. */
    void saveFull(AnalysisJob job, AnalysisOutput output, AnalysisUsage usage) {
        List<String> evidence = output.evidenceIdsWithin(job.allowedEvidenceIds());
        tx.executeWithoutResult(status -> {
            Introduction intro = pendingIntro(job.introId(), usage);
            if (intro == null) {
                return;
            }
            applyUsage(intro, usage);
            intro.recordAnalysis(
                    output.hook(),
                    output.oneLiner(),
                    output.easyExplanation(),
                    evidence.isEmpty() ? null : output.reason(), // 근거가 없으면 이유도 없음 (DEC-13)
                    AnalysisOutput.toJsonArray(evidence),
                    output.detail(),
                    clock.instant());
        });
    }

    /** 짧은 소개로 저장한다. 응답이 왔으면({@code usage}가 있으면) 토큰·비용도 남긴다. */
    void toShort(AnalysisJob job, AnalysisStatus status, ShortReason reason, AnalysisUsage usage) {
        tx.executeWithoutResult(s -> {
            Introduction intro = pendingIntro(job.introId(), usage);
            if (intro == null) {
                return;
            }
            markShort(intro, status, reason);
            if (usage != null) {
                applyUsage(intro, usage);
            }
        });
    }

    /** AI 실패({@code AI_FAILED})로 짧은 소개로 저장하고 이유를 남긴다. 응답이 왔으면({@code usage}가 있으면) 토큰·비용·본문도 남긴다. */
    void toAiFailed(AnalysisJob job, String failureReason, AnalysisUsage usage) {
        tx.executeWithoutResult(s -> {
            Introduction intro = pendingIntro(job.introId(), usage);
            if (intro == null) {
                return;
            }
            intro.failAnalysis(failureReason, clock.instant());
            if (usage != null) {
                applyUsage(intro, usage);
            }
        });
    }

    /**
     * 관리 페이지 다시 분석 성공 (F-038): 분석 상태와 상관없이 그 행을 전체 소개로 바꾸고(최종 분량이 있으면 그것도) 짧은 소개
     * 사유·실패 이유를 비우고 AI 글·근거를 바꾼다. 토큰·비용은 지금 값에 더하고 본문은 바꾼다.
     */
    void saveReanalysis(AnalysisJob job, AnalysisOutput output, AnalysisUsage usage) {
        List<String> evidence = output.evidenceIdsWithin(job.allowedEvidenceIds());
        tx.executeWithoutResult(status -> {
            Introduction intro = lockedIntro(job.introId());
            intro.recordReanalysis(
                    output.hook(),
                    output.oneLiner(),
                    output.easyExplanation(),
                    evidence.isEmpty() ? null : output.reason(), // 근거가 없으면 이유도 없음 (DEC-13)
                    AnalysisOutput.toJsonArray(evidence),
                    output.detail(),
                    clock.instant());
            addUsage(intro, usage);
        });
    }

    /**
     * 관리 페이지 다시 분석 실패 (F-038): 소개 내용과 분량은 그대로 두고 실패 이유만 바꾼다. 응답이 왔으면({@code usage}가
     * 있으면) 토큰·비용을 지금 값에 더하고 본문을 바꾼다.
     */
    void saveReanalysisFailure(AnalysisJob job, String failureReason, AnalysisUsage usage) {
        tx.executeWithoutResult(status -> {
            Introduction intro = lockedIntro(job.introId());
            intro.recordReanalysisFailure(failureReason, clock.instant());
            if (usage != null) {
                addUsage(intro, usage);
            }
        });
    }

    private Introduction lockedIntro(long introId) {
        Introduction intro = em.find(Introduction.class, introId, LockModeType.PESSIMISTIC_WRITE);
        if (intro == null) {
            throw new IllegalStateException("소개 행이 없습니다: " + introId);
        }
        return intro;
    }

    private void addUsage(Introduction intro, AnalysisUsage usage) {
        intro.addResponse(
                Math.toIntExact(usage.inputTokens()),
                Math.toIntExact(usage.outputTokens()),
                usage.cost(),
                usage.rawOutput(),
                clock.instant());
    }

    /** 그날 대기 행을 모두 마감({@code DEADLINE_PASSED}) 짧은 소개로 바꾼다. 실패 이유는 채우지 않는다. 바꾼 수. */
    int sweepDeadlinePassed(long runId) {
        return sweepPending(
                runId, intro -> markShort(intro, AnalysisStatus.DEADLINE_PASSED, ShortReason.DEADLINE_PASSED));
    }

    /**
     * 처리 중 오류로 남은 그날 대기 행을 모두 AI 실패({@code AI_FAILED}) 짧은 소개로 바꾸고 고정 이유
     * {@link AnalysisVerdict#PROCESSING_ERROR}를 남긴다 (gitjoop-docs#105). 바꾼 수.
     */
    int sweepFailed(long runId) {
        return sweepPending(runId, intro -> intro.failAnalysis(AnalysisVerdict.PROCESSING_ERROR, clock.instant()));
    }

    private int sweepPending(long runId, Consumer<Introduction> change) {
        return Objects.requireNonNull(tx.execute(s -> {
            List<Introduction> pending = em.createQuery("""
                            select i from Introduction i where i.run.id = :runId and i.analysisStatus = :pending
                            order by i.rank""", Introduction.class)
                    .setParameter("runId", runId)
                    .setParameter("pending", AnalysisStatus.PENDING)
                    .setLockMode(LockModeType.PESSIMISTIC_WRITE)
                    .getResultList();
            pending.forEach(change);
            return pending.size();
        }));
    }

    /** 아직 대기 중인 행만 잠가서 돌려준다. 다른 쪽이 먼저 바꿨으면 null(늦게 온 응답의 비용만 남김). */
    private Introduction pendingIntro(long introId, AnalysisUsage usage) {
        Introduction intro = em.find(Introduction.class, introId, LockModeType.PESSIMISTIC_WRITE);
        if (intro == null) {
            return null;
        }
        if (intro.getAnalysisStatus() == AnalysisStatus.PENDING) {
            return intro;
        }
        if (usage != null && intro.getCostUsd() == null) {
            applyUsage(intro, usage);
        }
        return null;
    }

    private void markShort(Introduction intro, AnalysisStatus status, ShortReason reason) {
        intro.downgradeToShort(reason, status, clock.instant());
    }

    private void applyUsage(Introduction intro, AnalysisUsage usage) {
        intro.recordResponse(
                Math.toIntExact(usage.inputTokens()),
                Math.toIntExact(usage.outputTokens()),
                usage.cost(),
                usage.rawOutput(),
                clock.instant());
    }
}
