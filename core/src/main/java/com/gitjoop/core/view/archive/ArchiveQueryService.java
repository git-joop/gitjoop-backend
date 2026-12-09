package com.gitjoop.core.view.archive;

import com.gitjoop.core.config.CoreConfiguration;
import com.gitjoop.core.intro.IntroVolume;
import com.gitjoop.core.intro.Introduction;
import com.gitjoop.core.intro.IntroductionRepository;
import com.gitjoop.core.repo.Repo;
import com.gitjoop.core.repo.RepoRepository;
import com.gitjoop.core.run.DailyRunRepository;
import com.gitjoop.core.trending.TrendingEntryRepository;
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
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 웹 아카이브 조회 (W1, W8, W9, W10). 공개된 날({@code daily_run.status = SENT}, 미리보기로 보낸 날 포함)만
 * 대상이다 (02-architecture.md §1.3, DEC-12, F-011). 공개 조건은 {@link DailyRunRepository#PUBLIC_STATUS} 한 곳에 있고,
 * 이 서비스는 이름에 {@code Public}이 붙은 리포지토리 메서드만 부른다. 수집 실패·건너뛴 날·발송을 놓친 날·진행 중인 날은 나오지 않는다.
 */
@Service
public class ArchiveQueryService {

    private final DigestService digests;
    private final DigestLoader loader;
    private final DigestAssembler assembler;
    private final DailyRunRepository runs;
    private final RepoRepository repos;
    private final IntroductionRepository introductions;
    private final TrendingEntryRepository entries;
    private final Clock clock;

    public ArchiveQueryService(
            DigestService digests,
            DigestLoader loader,
            DigestAssembler assembler,
            DailyRunRepository runs,
            RepoRepository repos,
            IntroductionRepository introductions,
            TrendingEntryRepository entries,
            Clock clock) {
        this.runs = runs;
        this.repos = repos;
        this.introductions = introductions;
        this.entries = entries;
        this.digests = digests;
        this.loader = loader;
        this.assembler = assembler;
        this.clock = clock;
    }

    /** W1: 가장 최근 공개된 날의 digest. 없으면 빈 값. */
    @Transactional(readOnly = true)
    public Optional<DigestView> latestDigest() {
        return runs.findLatestPublic().map(digests::build);
    }

    /** W9: 그날이 공개된 날이면 digest, 아니면 빈 값(404). */
    @Transactional(readOnly = true)
    public Optional<DigestView> digest(LocalDate date) {
        return runs.findPublicByRunDate(date).map(digests::build);
    }

    /**
     * W8: 공개된 날 목록, 최신순. headline은 그날 미리보기 문구.
     *
     * <p>날마다 digest를 조립하지 않고 집계 조회 1번({@link DailyRunRepository#findPublicDaySummaries})의 결과에
     * digest 조립과 같은 미리보기 문구 함수({@link DigestAssembler#preheader})를 적용한다. {@code daily_run}의
     * 저장값({@code subject}·{@code preheader})은 읽지 않는다(gitjoop-docs#23, BE-026).
     */
    @Transactional(readOnly = true)
    public ArchiveListView archive() {
        List<ArchiveItemView> items = runs.findPublicDaySummaries().stream()
                .map(s -> new ArchiveItemView(
                        s.runDate(),
                        DisplayText.dateLabel(s.runDate()),
                        "/archive/" + s.runDate(),
                        DigestAssembler.preheader(
                                s.firstEffectiveVolume(), s.firstHook(), s.firstFullName(), s.trendingFirstFullName()),
                        Math.toIntExact(s.introCount())))
                .toList();
        return new ArchiveListView(items);
    }

    /**
     * W10: 레포 상세. 공개된 날의 소개 이력(최신순)과 가장 최근 공개 전체 소개를 담는다.
     * 레포를 모르거나 공개된 소개가 없으면 빈 값(404). 이름은 대소문자를 구분하지 않는다
     * ({@link RepoRepository#findBestByFullNameIgnoreCase}).
     */
    @Transactional(readOnly = true)
    public Optional<RepoPageView> repoPage(String owner, String name) {
        String fullName = owner + "/" + name;
        Optional<Repo> found = repos.findBestByFullNameIgnoreCase(fullName);
        if (found.isEmpty()) {
            return Optional.empty();
        }
        Repo repo = found.get();
        List<Introduction> intros = introductions.findPublicByRepo(repo);
        if (intros.isEmpty()) {
            return Optional.empty();
        }

        String anchorId = DisplayText.anchorId(repo.getOwner(), repo.getName());
        List<IntroHistoryView> history = intros.stream()
                .map(i -> {
                    LocalDate date = i.getRun().getRunDate();
                    return new IntroHistoryView(
                            date,
                            DisplayText.shortDateLabel(date),
                            DisplayText.rankLabel(i.getRank()),
                            DisplayText.volumeLabel(i.effectiveVolume()),
                            "/archive/" + date + "#" + anchorId);
                })
                .toList();

        // 가장 최근 수집 값 = 이 레포가 Trending에 있었던 공개된 날 중 가장 최근 날의 값(소개 행이 없던 날 포함).
        // 나이는 오늘(KST) 기준 (02-architecture.md §6.3).
        String totalStars = entries.findLatestPublicTotalStars(repo)
                .map(DisplayText::totalStars)
                .orElse(null);
        String ageLabel = DisplayText.ageLabel(
                repo.getGithubCreatedAt(), LocalDate.ofInstant(clock.instant(), CoreConfiguration.ZONE));

        RepoCardView latestIntro = null;
        String latestIntroDateLabel = null;
        Optional<Introduction> latestFull = intros.stream()
                .filter(i -> i.effectiveVolume() == IntroVolume.FULL)
                .findFirst();
        if (latestFull.isPresent()) {
            LocalDate date = latestFull.get().getRun().getRunDate();
            DigestRow row = rowOf(latestFull.get(), repo);
            if (row != null) {
                latestIntro = assembler.card(row, date, CardKind.FULL);
                latestIntroDateLabel = DisplayText.shortDateLabel(date);
            }
        }

        return Optional.of(new RepoPageView(
                repo.getFullName(),
                "https://github.com/" + repo.getFullName(),
                totalStars,
                ageLabel,
                latestIntro,
                latestIntroDateLabel,
                history));
    }

    private DigestRow rowOf(Introduction intro, Repo repo) {
        return loader.load(intro.getRun(), repo).stream().findFirst().orElse(null);
    }
}
