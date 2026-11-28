package com.gitjoop.core.view.archive;

import com.gitjoop.core.intro.Introduction;
import com.gitjoop.core.intro.IntroVolume;
import com.gitjoop.core.repo.Repo;
import com.gitjoop.core.run.DailyRun;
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
    private final Clock clock;

    public ArchiveQueryService(EntityManager em, DigestService digests, DigestLoader loader,
                               DigestAssembler assembler, Clock clock) {
        this.em = em;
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

    /** W8: 공개된 날 목록, 최신순. headline은 그날 미리보기 문구. */
    public ArchiveListView archive() {
        List<ArchiveItemView> items = em.createQuery(
                        "select r from DailyRun r where r.status = :status order by r.runDate desc", DailyRun.class)
                .setParameter("status", PUBLIC)
                .getResultList().stream()
                .map(digests::build)
                .map(d -> new ArchiveItemView(d.date(), d.dateLabel(), "/archive/" + d.date(),
                        d.preheader(), d.totalCount(), d.countSummary()))
                .toList();
        return new ArchiveListView(items);
    }

    /**
     * W10: 레포 상세. 공개된 날의 소개 이력(최신순)과 가장 최근 공개 전체 소개를 담는다.
     * 레포를 모르거나 공개된 소개가 없으면 빈 값(404). 이름은 대소문자를 구분하지 않는다(GitHub와 같게).
     */
    public Optional<RepoPageView> repoPage(String owner, String name) {
        Optional<Repo> found = em.createQuery("select r from Repo r where lower(r.fullName) = lower(:fullName)",
                        Repo.class)
                .setParameter("fullName", owner + "/" + name)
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

        // 가장 최근 수집 값 = 가장 최근 공개된 날의 Trending 값. 나이는 오늘(KST) 기준.
        DigestRow latestRow = rowOf(intros.getFirst(), repo);
        String totalStars = latestRow == null || latestRow.totalStars() == null
                ? null : DisplayText.totalStars(latestRow.totalStars());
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

    private DigestRow rowOf(Introduction intro, Repo repo) {
        return loader.load(intro.getRun(), repo).stream().findFirst().orElse(null);
    }

    private static IntroVolume volumeOf(Introduction i) {
        return i.getFinalVolume() != null ? i.getFinalVolume() : i.getVolume();
    }
}
