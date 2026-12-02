package com.gitjoop.core.view.archive;

import com.gitjoop.core.intro.Introduction;
import com.gitjoop.core.intro.IntroVolume;
import com.gitjoop.core.repo.Repo;
import com.gitjoop.core.run.DailyRun;
import com.gitjoop.core.run.DailyRunRepository;
import com.gitjoop.core.run.DailyRunStatus;
import com.gitjoop.core.view.ArchiveItemView;
import com.gitjoop.core.view.ArchiveListView;
import com.gitjoop.core.view.CardKind;
import com.gitjoop.core.view.DigestView;
import com.gitjoop.core.view.IntroHistoryView;
import com.gitjoop.core.view.RepoCardView;
import com.gitjoop.core.view.RepoPageView;
import com.gitjoop.core.view.digest.DigestAssembler;
import com.gitjoop.core.view.digest.DigestLoader;
import com.gitjoop.core.view.digest.DigestRow;
import com.gitjoop.core.view.digest.DigestService;
import com.gitjoop.core.view.format.DisplayText;
import jakarta.persistence.EntityManager;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 웹 아카이브 조회 (W1, W8, W9, W10). 공개된 날({@code daily_run.status = SENT}, 미리보기로 보낸 날 포함)만
 * 대상이다 (02-architecture.md §1.3, DEC-12, F-011). 수집 실패·건너뛴 날·발송을 놓친 날·진행 중인 날은 나오지 않는다.
 */
@Service
@Transactional(readOnly = true)
public class ArchiveQueryService {

    static final DailyRunStatus PUBLIC = DailyRunStatus.SENT;

    private final EntityManager em;
    private final DigestService digests;
    private final DigestLoader loader;
    private final DigestAssembler assembler;
    private final DailyRunRepository runs;
    private final Clock clock;

    public ArchiveQueryService(EntityManager em, DigestService digests, DigestLoader loader,
                               DigestAssembler assembler, DailyRunRepository runs, Clock clock) {
        this.em = em;
        this.runs = runs;
        this.digests = digests;
        this.loader = loader;
        this.assembler = assembler;
        this.clock = clock;
    }

    /** W1: 가장 최근 공개된 날의 digest. 없으면 빈 값. */
    public Optional<DigestView> latestDigest() {
        return em.createQuery("select r from DailyRun r where r.status = :status order by r.runDate desc",
                        DailyRun.class)
                .setParameter("status", PUBLIC)
                .setMaxResults(1)
                .getResultStream()
                .findFirst()
                .map(digests::build);
    }

    /** W9: 그날이 공개된 날이면 digest, 아니면 빈 값(404). */
    public Optional<DigestView> digest(LocalDate date) {
        return em.createQuery("select r from DailyRun r where r.runDate = :date and r.status = :status",
                        DailyRun.class)
                .setParameter("date", date)
                .setParameter("status", PUBLIC)
                .getResultStream()
                .findFirst()
                .map(digests::build);
    }

    /**
     * W8: 공개된 날 목록, 최신순. headline은 그날 미리보기 문구.
     *
     * <p>날마다 digest를 조립하지 않고 집계 조회 1번({@link DailyRunRepository#findPublicDaySummaries})의 결과에
     * digest 조립과 같은 미리보기 문구 함수({@link DigestAssembler#preheader})를 적용한다. {@code daily_run}의
     * 저장값({@code subject}·{@code preheader})은 읽지 않는다(gitjoop-docs#23, BE-026).
     */
    public ArchiveListView archive() {
        List<ArchiveItemView> items = runs.findPublicDaySummaries(PUBLIC).stream()
                .map(s -> new ArchiveItemView(s.runDate(), DisplayText.dateLabel(s.runDate()),
                        "/archive/" + s.runDate(),
                        DigestAssembler.preheader(s.firstEffectiveVolume(), s.firstHook(), s.firstFullName(),
                                s.trendingFirstFullName()),
                        Math.toIntExact(s.introCount())))
                .toList();
        return new ArchiveListView(items);
    }

    /**
     * W10: 레포 상세. 공개된 날의 소개 이력(최신순)과 가장 최근 공개 전체 소개를 담는다.
     * 레포를 모르거나 공개된 소개가 없으면 빈 값(404). 이름은 대소문자를 구분하지 않는다(GitHub와 같게).
     *
     * <p>{@code uk_repository_full_name}은 대소문자를 구분하므로 대소문자만 다른 레포 행이 여러 개일 수 있다
     * (owner가 이름의 대소문자만 바꾼 경우). 이때 결과가 정해지도록 경로와 똑같은 이름 → 나중에 만든 행(바뀐 뒤의 이름)
     * 순으로 고른다.
     */
    public Optional<RepoPageView> repoPage(String owner, String name) {
        String fullName = owner + "/" + name;
        Optional<Repo> found = em.createQuery(
                        "select r from Repo r where lower(r.fullName) = lower(:fullName)"
                                + " order by case when r.fullName = :fullName then 0 else 1 end,"
                                + " r.id desc", Repo.class)
                .setParameter("fullName", fullName)
                .setMaxResults(1)
                .getResultStream()
                .findFirst();
        if (found.isEmpty()) {
            return Optional.empty();
        }
        Repo repo = found.get();
        List<Introduction> intros = em.createQuery(
                        "select i from Introduction i join fetch i.run r where i.repo = :repo and r.status = :status"
                                + " order by r.runDate desc", Introduction.class)
                .setParameter("repo", repo)
                .setParameter("status", PUBLIC)
                .getResultList();
        if (intros.isEmpty()) {
            return Optional.empty();
        }

        String anchorId = DisplayText.anchorId(repo.getOwner(), repo.getName());
        List<IntroHistoryView> history = intros.stream()
                .map(i -> {
                    LocalDate date = i.getRun().getRunDate();
                    return new IntroHistoryView(date, DisplayText.shortDateLabel(date),
                            DisplayText.rankLabel(i.getRank()), DisplayText.volumeLabel(volumeOf(i)),
                            "/archive/" + date + "#" + anchorId);
                })
                .toList();

        // 가장 최근 수집 값 = 이 레포가 Trending에 있었던 공개된 날 중 가장 최근 날의 값(소개 행이 없던 날 포함).
        // 나이는 오늘(KST) 기준 (02-architecture.md §6.3).
        String totalStars = latestPublicTotalStars(repo).map(DisplayText::totalStars).orElse(null);
        String ageLabel = DisplayText.ageLabel(repo.getGithubCreatedAt(), LocalDate.now(clock));

        RepoCardView latestIntro = null;
        String latestIntroDateLabel = null;
        Optional<Introduction> latestFull = intros.stream().filter(i -> volumeOf(i) == IntroVolume.FULL).findFirst();
        if (latestFull.isPresent()) {
            LocalDate date = latestFull.get().getRun().getRunDate();
            DigestRow row = rowOf(latestFull.get(), repo);
            if (row != null) {
                latestIntro = assembler.card(row, date, CardKind.FULL);
                latestIntroDateLabel = DisplayText.shortDateLabel(date);
            }
        }

        return Optional.of(new RepoPageView(repo.getFullName(), "https://github.com/" + repo.getFullName(),
                totalStars, ageLabel, latestIntro, latestIntroDateLabel, history));
    }

    /** 공개된 날({@code status = SENT})의 Trending 행 중 가장 최근 날의 총 스타. */
    private Optional<Integer> latestPublicTotalStars(Repo repo) {
        return em.createQuery("select e.totalStars from TrendingEntry e join e.snapshot s join s.run r"
                        + " where e.repo = :repo and r.status = :status order by r.runDate desc, e.id desc",
                        Integer.class)
                .setParameter("repo", repo)
                .setParameter("status", PUBLIC)
                .setMaxResults(1)
                .getResultStream()
                .findFirst();
    }

    private DigestRow rowOf(Introduction intro, Repo repo) {
        return loader.load(intro.getRun(), repo).stream().findFirst().orElse(null);
    }

    private static IntroVolume volumeOf(Introduction i) {
        return i.getFinalVolume() != null ? i.getFinalVolume() : i.getVolume();
    }
}
