package com.gitjoop.batch.analyze;

import com.gitjoop.batch.llm.AnalysisUsage;
import com.gitjoop.batch.llm.LlmRefusal;
import com.gitjoop.core.intro.AnalysisStatus;
import com.gitjoop.core.intro.DetailDocJson;
import com.gitjoop.core.intro.Introduction;
import com.gitjoop.core.intro.IntroductionRepository;
import com.gitjoop.core.intro.ShortReason;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.time.Clock;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Component
class IntroductionResultWriter {

    private static final Logger log = LoggerFactory.getLogger(IntroductionResultWriter.class);

    private static final String NO_EVIDENCE = "[]";

    private static final int HOOK_MAX_CHARS = 40;
    private static final int LABEL_MAX_CHARS = 25;
    private static final int ONE_LINER_MAX_CHARS = 50;

    private final EntityManager em;
    private final IntroductionRepository introductions;
    private final TransactionTemplate tx;
    private final Clock clock;

    IntroductionResultWriter(
            EntityManager em,
            IntroductionRepository introductions,
            PlatformTransactionManager transactionManager,
            Clock clock) {
        this.em = em;
        this.introductions = introductions;
        this.tx = new TransactionTemplate(transactionManager);
        this.clock = clock;
    }

    void saveFull(AnalysisJob job, AnalysisOutput output, AnalysisUsage usage) {
        tx.executeWithoutResult(status -> {
            Introduction intro = pendingIntro(job.introId(), usage);
            if (intro == null) {
                return;
            }
            applyUsage(intro, usage);
            intro.recordAnalysis(
                    output.hook(),
                    output.label(),
                    output.oneLiner(),
                    output.easyExplanation(),
                    output.reason(),
                    NO_EVIDENCE,
                    DetailDocJson.write(output.detailWithin(job.hasChanges())),
                    clock.instant());
            warnTooLong(job, output);
            warnMissing(job, output);
        });
    }

    void saveReturn(AnalysisJob job, ReturnOutput output, AnalysisUsage usage) {
        List<String> evidence = output.evidenceIdsWithin(job.allowedEvidenceIds());
        tx.executeWithoutResult(status -> {
            Introduction intro = pendingIntro(job.introId(), usage);
            if (intro == null) {
                return;
            }
            applyUsage(intro, usage);
            intro.recordReturnAnalysis(
                    output.hook(),
                    job.label(),
                    job.oneLiner(),
                    evidence.isEmpty() ? null : output.reason(),
                    ReturnOutput.toJsonArray(evidence),
                    clock.instant());
            warnTooLong(job, "hook", output.hook(), HOOK_MAX_CHARS);
        });
    }

    private static void warnTooLong(AnalysisJob job, AnalysisOutput output) {
        warnTooLong(job, "hook", output.hook(), HOOK_MAX_CHARS);
        warnTooLong(job, "label", output.label(), LABEL_MAX_CHARS);
        warnTooLong(job, "oneLiner", output.oneLiner(), ONE_LINER_MAX_CHARS);
    }

    private static void warnMissing(AnalysisJob job, AnalysisOutput output) {
        if (output.detail().who().blocks().isEmpty()) {
            log.warn("AI 글 빠짐 ({}): detail.who", job.fullName());
        }
    }

    private static void warnTooLong(AnalysisJob job, String field, @Nullable String value, int maxChars) {
        if (value == null) {
            return;
        }
        String text = value.strip();
        int chars = text.codePointCount(0, text.length());
        if (chars > maxChars) {
            log.warn("AI 글 길이 초과 ({}): {} {}자 > {}자", job.fullName(), field, chars, maxChars);
        }
    }

    boolean saveNoChange(AnalysisInputLoader.Unchanged unchanged) {
        return Boolean.TRUE.equals(tx.execute(status -> {
            Introduction intro = pendingIntro(unchanged.introId(), null);
            if (intro == null) {
                return false;
            }
            intro.recordNoChange(unchanged.label(), unchanged.oneLiner(), clock.instant());
            return true;
        }));
    }

    void toShort(AnalysisJob job, AnalysisStatus status, ShortReason reason, @Nullable AnalysisUsage usage) {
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

    void toAiFailed(AnalysisJob job, String failureReason, @Nullable AnalysisUsage usage) {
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

    void saveReanalysis(AnalysisJob job, AnalysisOutput output, AnalysisUsage usage) {
        tx.executeWithoutResult(status -> {
            Introduction intro = lockedIntro(job.introId());
            intro.recordReanalysis(
                    output.hook(),
                    output.label(),
                    output.oneLiner(),
                    output.easyExplanation(),
                    output.reason(),
                    NO_EVIDENCE,
                    DetailDocJson.write(output.detailWithin(job.hasChanges())),
                    clock.instant());
            warnTooLong(job, output);
            warnMissing(job, output);
            addUsage(intro, usage);
        });
    }

    void saveReturnReanalysis(AnalysisJob job, ReturnOutput output, AnalysisUsage usage) {
        List<String> evidence = output.evidenceIdsWithin(job.allowedEvidenceIds());
        tx.executeWithoutResult(status -> {
            Introduction intro = lockedIntro(job.introId());
            intro.recordReturnReanalysis(
                    output.hook(),
                    job.label(),
                    job.oneLiner(),
                    evidence.isEmpty() ? null : output.reason(),
                    ReturnOutput.toJsonArray(evidence),
                    clock.instant());
            warnTooLong(job, "hook", output.hook(), HOOK_MAX_CHARS);
            addUsage(intro, usage);
        });
    }

    void saveReanalysisFailure(AnalysisJob job, String failureReason, @Nullable AnalysisUsage usage) {
        tx.executeWithoutResult(status -> {
            Introduction intro = lockedIntro(job.introId());
            intro.recordReanalysisFailure(failureReason, clock.instant());
            if (usage != null) {
                addUsage(intro, usage);
            } else {
                intro.clearRefusal();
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
        recordModel(intro, usage);
    }

    private static void recordModel(Introduction intro, AnalysisUsage usage) {
        LlmRefusal refusal = usage.refusal();
        intro.recordModel(
                usage.model(),
                refusal == null ? null : refusal.model(),
                refusal == null ? null : refusal.category(),
                refusal == null ? null : refusal.explanation());
    }

    int sweepDeadlinePassed(long runId) {
        return sweepPending(
                runId, intro -> markShort(intro, AnalysisStatus.DEADLINE_PASSED, ShortReason.DEADLINE_PASSED));
    }

    int sweepFailed(long runId) {
        return sweepPending(runId, intro -> intro.failAnalysis(AnalysisVerdict.PROCESSING_ERROR, clock.instant()));
    }

    private int sweepPending(long runId, Consumer<Introduction> change) {
        return Objects.requireNonNull(tx.execute(s -> {
            List<Introduction> pending =
                    introductions.findForUpdateOfRunByAnalysisStatus(runId, AnalysisStatus.PENDING);
            pending.forEach(change);
            return pending.size();
        }));
    }

    private @Nullable Introduction pendingIntro(long introId, @Nullable AnalysisUsage usage) {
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
        recordModel(intro, usage);
    }
}
