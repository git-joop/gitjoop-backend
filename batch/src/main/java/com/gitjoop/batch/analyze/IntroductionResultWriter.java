package com.gitjoop.batch.analyze;

import com.gitjoop.core.intro.AnalysisStatus;
import com.gitjoop.core.intro.Introduction;
import com.gitjoop.core.intro.IntroVolume;
import com.gitjoop.core.intro.ShortReason;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.time.Clock;
import java.util.List;
import java.util.Objects;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * AI 분석 결과를 소개 행에 저장한다 (F-023, F-024, F-025, F-032). 메서드마다 트랜잭션 하나다.
 *
 * <ul>
 *   <li><b>행 잠금</b>: 저장할 소개 행을 {@code PESSIMISTIC_WRITE}로 잠그고, 아직 {@code PENDING}일 때만 바꾼다.
 *       다른 쪽(마감 정리 등)이 먼저 바꿨으면 결과를 버리되, 응답이 왔다면(늦게 온 응답) 비용이 아직 없는 행에
 *       토큰·비용만 남긴다(누적 비용에 들어감).
 *   <li><b>근거</b>(DEC-13): {@code evidenceIds}는 그 레포 입력에서 허용한 값만 남기고, 걸러서 하나도 남지 않으면
 *       {@code reason}도 {@code null}로 저장한다.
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
            intro.setHook(output.hook());
            intro.setOneLiner(output.oneLiner());
            intro.setEasyExplanation(output.easyExplanation());
            intro.setReason(evidence.isEmpty() ? null : output.reason()); // 근거가 없으면 이유도 없음 (DEC-13)
            intro.setEvidenceIds(AnalysisOutput.toJsonArray(evidence));
            intro.setDetail(output.detail());
            intro.setAnalysisStatus(AnalysisStatus.DONE);
            applyUsage(intro, usage);
            intro.setAnalyzedAt(clock.instant());
            intro.setUpdatedAt(clock.instant());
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
                intro.setAnalyzedAt(clock.instant());
            }
        });
    }

    /** 그날 대기 행을 모두 짧은 소개로 바꾼다. 바꾼 수. */
    int sweepPending(long runId, AnalysisStatus status, ShortReason reason) {
        return Objects.requireNonNull(tx.execute(s -> {
            List<Introduction> pending = em.createQuery("""
                            select i from Introduction i where i.run.id = :runId and i.analysisStatus = :pending
                            order by i.rank""", Introduction.class)
                    .setParameter("runId", runId)
                    .setParameter("pending", AnalysisStatus.PENDING)
                    .setLockMode(LockModeType.PESSIMISTIC_WRITE)
                    .getResultList();
            pending.forEach(intro -> markShort(intro, status, reason));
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
            intro.setAnalyzedAt(clock.instant());
            intro.setUpdatedAt(clock.instant());
        }
        return null;
    }

    private void markShort(Introduction intro, AnalysisStatus status, ShortReason reason) {
        intro.setVolume(IntroVolume.SHORT);
        intro.setShortReason(reason);
        intro.setAnalysisStatus(status);
        intro.setUpdatedAt(clock.instant());
    }

    private static void applyUsage(Introduction intro, AnalysisUsage usage) {
        intro.setInputTokens(Math.toIntExact(usage.inputTokens()));
        intro.setOutputTokens(Math.toIntExact(usage.outputTokens()));
        intro.setCostUsd(usage.cost());
    }
}
