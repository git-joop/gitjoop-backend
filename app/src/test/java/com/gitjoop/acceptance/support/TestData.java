package com.gitjoop.acceptance.support;

import com.gitjoop.batch.collect.TrendingItem;
import com.gitjoop.core.config.CoreConfiguration;
import com.gitjoop.core.intro.AnalysisStatus;
import com.gitjoop.core.intro.IntroVolume;
import com.gitjoop.core.intro.Introduction;
import com.gitjoop.core.repo.Repo;
import com.gitjoop.core.repo.RepoRepository;
import com.gitjoop.core.run.DailyRun;
import com.gitjoop.core.run.DailyRunRepository;
import com.gitjoop.core.run.DailyRunStatus;
import com.gitjoop.core.subscription.Subscriber;
import com.gitjoop.core.subscription.SubscriberRepository;
import com.gitjoop.core.subscription.SubscriberStatus;
import com.gitjoop.core.testsupport.IntroductionBuilder;
import com.gitjoop.core.testsupport.MutableClock;
import com.gitjoop.core.trending.TrendingEntry;
import com.gitjoop.core.trending.TrendingEntryRepository;
import com.gitjoop.core.trending.TrendingPeriod;
import com.gitjoop.core.trending.TrendingSnapshot;
import com.gitjoop.core.trending.TrendingSnapshotRepository;
import jakarta.persistence.EntityManager;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.IntStream;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 인수 테스트 데이터 준비 도우미: 지난 스냅샷·소개·구독자 만들기.
 * 엔티티 생성자·리포지토리와 {@link IntroductionBuilder}만 쓰고 배치 단계 로직은 부르지 않는다. 각 메서드는 트랜잭션 하나로 저장하고 커밋한다.
 * 만든 시각(created_at 등)은 {@link MutableClock}의 지금 시각이다.
 */
public class TestData {

    /** 수집 시각: 그날 05:00 KST (DEC-11). */
    public static final LocalTime COLLECT_TIME = LocalTime.of(5, 0);

    /** 만든 하루 실행과 스냅샷의 ID. */
    public record SnapshotRef(long runId, long snapshotId, LocalDate date) {}

    @Autowired
    private MutableClock clock;

    @Autowired
    private TransactionTemplate tx;

    @Autowired
    private DailyRunRepository runs;

    @Autowired
    private TrendingSnapshotRepository snapshots;

    @Autowired
    private TrendingEntryRepository entries;

    @Autowired
    private RepoRepository repos;

    @Autowired
    private EntityManager em;

    @Autowired
    private SubscriberRepository subscribers;

    // ── 하루 실행 ───────────────────────────────────────────────

    /** 그날 {@code daily_run} 1행. */
    public DailyRun run(LocalDate date, DailyRunStatus status) {
        return tx.execute(s -> runs.save(new DailyRun(date, status, clock.instant())));
    }

    // ── 스냅샷 ────────────────────────────────────────────────

    /**
     * 그날의 성공 스냅샷: {@code daily_run}(SENT) + 성공 {@code trending_snapshot} + 항목.
     * 처음 보는 레포는 {@code repository} 행을 만들고(first_seen_date = 그날), 이미 있으면 그대로 쓴다.
     */
    public SnapshotRef successfulSnapshot(LocalDate date, List<TrendingItem> items) {
        return successfulSnapshot(date, DailyRunStatus.SENT, items);
    }

    public SnapshotRef successfulSnapshot(LocalDate date, DailyRunStatus status, List<TrendingItem> items) {
        return tx.execute(s -> {
            DailyRun run = runs.save(new DailyRun(date, status, clock.instant()));
            TrendingSnapshot snapshot = snapshots.save(
                    new TrendingSnapshot(run, TrendingPeriod.DAILY, true, items.size(), collectedAt(date)));
            for (TrendingItem item : items) {
                Repo repo = findOrCreateRepo(item.fullName(), date);
                entries.save(new TrendingEntry(
                        snapshot,
                        repo,
                        item.rank(),
                        item.description(),
                        item.language(),
                        Objects.requireNonNull(item.totalStars(), "totalStars"),
                        Objects.requireNonNull(item.todayStars(), "todayStars")));
            }
            return new SnapshotRef(run.getId(), snapshot.getId(), date);
        });
    }

    /** 그날의 실패 스냅샷: {@code daily_run}(COLLECT_FAILED) + 실패 {@code trending_snapshot}(항목 없음). */
    public SnapshotRef failedSnapshot(LocalDate date, String failureReason) {
        return tx.execute(s -> {
            DailyRun run = runs.save(new DailyRun(date, DailyRunStatus.COLLECT_FAILED, clock.instant()));
            TrendingSnapshot snapshot = new TrendingSnapshot(run, TrendingPeriod.DAILY, false, 0, collectedAt(date));
            snapshot.setFailureReason(failureReason);
            snapshots.save(snapshot);
            return new SnapshotRef(run.getId(), snapshot.getId(), date);
        });
    }

    /**
     * 오늘 기준 지난 성공 스냅샷을 여러 날 만든다. {@code daysAgo}일 전부터 어제까지 하루씩, 모두 같은 목록.
     * (직전 순위 계산용 이력)
     */
    public List<SnapshotRef> successfulSnapshotsUntilYesterday(int daysAgo, List<TrendingItem> items) {
        LocalDate today = clock.today();
        return IntStream.rangeClosed(1, daysAgo)
                .map(i -> daysAgo - i + 1)
                .mapToObj(d -> successfulSnapshot(today.minusDays(d), items))
                .toList();
    }

    // ── 레포·소개 ──────────────────────────────────────────────

    /** {@code repository} 행. 이미 있으면 그대로 돌려준다. */
    public Repo repo(String fullName, LocalDate firstSeenDate) {
        return tx.execute(s -> findOrCreateRepo(fullName, firstSeenDate));
    }

    /**
     * 그 실행의 소개 1개. 레포가 없으면 만든다(first_seen_date = 그 실행 날짜).
     * 분량은 계획·현재 모두 {@code volume}. 나머지 칸은 {@code customizer}로 채운다.
     */
    public Introduction introduction(
            long runId, String fullName, int rank, IntroVolume volume, Consumer<IntroductionBuilder> customizer) {
        return tx.execute(s -> {
            DailyRun run = runs.findById(runId).orElseThrow();
            Repo repo = findOrCreateRepo(fullName, run.getRunDate());
            IntroductionBuilder intro = IntroductionBuilder.introduction(run, repo, rank, volume, clock.instant());
            customizer.accept(intro);
            return intro.save(em);
        });
    }

    public Introduction introduction(long runId, String fullName, int rank, IntroVolume volume) {
        return introduction(runId, fullName, rank, volume, i -> {});
    }

    /** AI 분석까지 끝난 전체 소개 (최종 분량 FULL, 글 칸이 모두 채워짐). 이미 소개한 레포 이력을 만들 때 쓴다. */
    public Introduction fullIntroduction(long runId, String fullName, int rank) {
        return introduction(
                runId,
                fullName,
                rank,
                IntroVolume.FULL,
                i -> i.finalVolume(IntroVolume.FULL)
                        .analysisStatus(AnalysisStatus.DONE)
                        .hook(fullName + " hook")
                        .oneLiner(fullName + " 한 줄 소개")
                        .easyExplanation(fullName + " 쉬운 설명")
                        .reason(fullName + " 지금 뜨는 이유")
                        .detailParagraph(fullName + " 자세한 설명")
                        .analyzedAt(clock.instant()));
    }

    // ── 구독자 ────────────────────────────────────────────────

    /** 인증을 마친 구독자. 수신 거부 토큰은 무작위. */
    public Subscriber activeSubscriber(String email) {
        return tx.execute(s -> {
            Subscriber sub = new Subscriber(email, randomToken(), clock.instant());
            sub.setStatus(SubscriberStatus.ACTIVE);
            sub.setActivatedAt(clock.instant());
            return subscribers.save(sub);
        });
    }

    /**
     * 인증 대기 구독자. 토큰 해시 방식은 구독 도메인(BE-007)이 정하므로, 해시 값은 부르는 쪽이 넘긴다.
     * 만료 시각은 지금 + {@code ttl}. 오늘 보낸 인증 메일 수는 1.
     */
    public Subscriber pendingSubscriber(String email, String verificationTokenHash, Duration ttl) {
        return tx.execute(s -> {
            Subscriber sub = new Subscriber(email, randomToken(), clock.instant());
            sub.setVerificationTokenHash(verificationTokenHash);
            sub.setVerificationExpiresAt(clock.instant().plus(ttl));
            sub.setVerificationMailDate(clock.today());
            sub.setVerificationMailCount(1);
            return subscribers.save(sub);
        });
    }

    // ──────────────────────────────────────────────────────

    private Repo findOrCreateRepo(String fullName, LocalDate firstSeenDate) {
        return repos.findByFullName(fullName).orElseGet(() -> {
            int slash = fullName.indexOf('/');
            if (slash <= 0 || slash == fullName.length() - 1) {
                throw new IllegalArgumentException("owner/name 형식이 아님: " + fullName);
            }
            return repos.save(new Repo(
                    fullName.substring(0, slash), fullName.substring(slash + 1), firstSeenDate, clock.instant()));
        });
    }

    private static Instant collectedAt(LocalDate date) {
        return date.atTime(COLLECT_TIME).atZone(CoreConfiguration.ZONE).toInstant();
    }

    private static String randomToken() {
        return UUID.randomUUID().toString().replace("-", "")
                + UUID.randomUUID().toString().replace("-", "");
    }
}
