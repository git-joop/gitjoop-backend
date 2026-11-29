package com.gitjoop.batch.schedule;

import com.gitjoop.core.run.DailyRun;
import com.gitjoop.core.run.DailyRunRepository;
import com.gitjoop.core.run.DailyRunStatus;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * {@code daily_run} 행 만들기와 상태 전이 (02-architecture.md §2.3). 상태를 바꾸는 곳은 여기뿐이다.
 *
 * <p>전이는 행을 잠그고(비관적 잠금) <b>지금 상태가 기대한 상태일 때만</b> 바꾸고 바로 커밋한다. 그래서 08:05에 tick이
 * {@code SEND_MISSED}로 바꾼 뒤 늦게 끝난 단계의 결과가 상태를 덮어쓰지 못한다. 상태와 함께 바뀌는 시각 칸
 * ({@code READY} → {@code ready_at}, {@code SENDING} → {@code send_started_at}, {@code SENT} → {@code sent_at})도
 * 여기서 쓴다(gitjoop-docs#51).
 */
@Component
public class DailyRunTransitions {

    private final DailyRunRepository runs;
    private final EntityManager em;
    private final TransactionTemplate tx;

    public DailyRunTransitions(DailyRunRepository runs, EntityManager em, PlatformTransactionManager transactionManager) {
        this.runs = runs;
        this.em = em;
        this.tx = new TransactionTemplate(transactionManager);
        this.tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    public Optional<DailyRun> find(LocalDate runDate) {
        return tx.execute(status -> runs.findByRunDate(runDate));
    }

    public Optional<DailyRun> findById(long runId) {
        return tx.execute(status -> runs.findById(runId));
    }

    /** 상태가 {@code status}인 행 전부(날짜순). */
    public List<DailyRun> findAllByStatus(DailyRunStatus status) {
        return tx.execute(s -> em.createQuery(
                        "select r from DailyRun r where r.status = :status order by r.runDate", DailyRun.class)
                .setParameter("status", status)
                .getResultList());
    }

    /** 그날 행을 {@code COLLECTING}으로 만든다({@code collect_started_at} = now). 이미 있으면 있는 행을 돌려준다. */
    public DailyRun createCollecting(LocalDate runDate, Instant now) {
        return tx.execute(status -> runs.findByRunDate(runDate).orElseGet(() -> {
            DailyRun run = new DailyRun(runDate, DailyRunStatus.COLLECTING, now);
            run.setCollectStartedAt(now);
            return runs.saveAndFlush(run);
        }));
    }

    /** 그날 행이 없을 때만 {@code MISSED}로 만든다. 만들었으면 {@code true}. */
    public boolean createMissed(LocalDate runDate, Instant now) {
        Boolean created = tx.execute(status -> {
            if (runs.findByRunDate(runDate).isPresent()) {
                return false;
            }
            runs.saveAndFlush(new DailyRun(runDate, DailyRunStatus.MISSED, now));
            return true;
        });
        return Boolean.TRUE.equals(created);
    }

    /** 지금 상태가 {@code from}이면 {@code to}로 바꾼다. 바꿨으면 {@code true}. */
    public boolean transition(long runId, DailyRunStatus from, DailyRunStatus to, Instant now) {
        return transition(runId, Set.of(from), to, now) != null;
    }

    /**
     * 지금 상태가 {@code from} 중 하나이면 {@code to}로 바꾼다.
     *
     * @return 바꾸기 전 상태. 바꾸지 않았으면 {@code null}
     */
    public DailyRunStatus transition(long runId, Set<DailyRunStatus> from, DailyRunStatus to, Instant now) {
        return tx.execute(status -> {
            DailyRun run = em.find(DailyRun.class, runId, LockModeType.PESSIMISTIC_WRITE);
            if (run == null || !from.contains(run.getStatus())) {
                return null;
            }
            DailyRunStatus before = run.getStatus();
            run.setStatus(to);
            run.setUpdatedAt(now);
            switch (to) {
                case READY -> run.setReadyAt(now);
                case SENDING -> run.setSendStartedAt(now);
                case SENT -> run.setSentAt(now);
                default -> { }
            }
            return before;
        });
    }

    /** 발송 도중 중단: {@code SENDING}이면 {@code SENT} + {@code send_interrupted = true}로 끝낸다(§2.2). */
    public boolean finishInterrupted(long runId, Instant now) {
        Boolean done = tx.execute(status -> {
            DailyRun run = em.find(DailyRun.class, runId, LockModeType.PESSIMISTIC_WRITE);
            if (run == null || run.getStatus() != DailyRunStatus.SENDING) {
                return false;
            }
            run.setStatus(DailyRunStatus.SENT);
            run.setSendInterrupted(true);
            run.setSentAt(now);
            run.setUpdatedAt(now);
            return true;
        });
        return Boolean.TRUE.equals(done);
    }
}
