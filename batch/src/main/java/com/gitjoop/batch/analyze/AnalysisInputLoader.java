package com.gitjoop.batch.analyze;

import com.gitjoop.batch.detail.DetailHistory;
import com.gitjoop.core.config.GitjoopProperties;
import com.gitjoop.core.intro.AnalysisStatus;
import com.gitjoop.core.intro.Introduction;
import com.gitjoop.core.intro.IntroductionRepository;
import com.gitjoop.core.repo.Repo;
import com.gitjoop.core.repo.RepoDetailSnapshot;
import com.gitjoop.core.run.DailyRun;
import com.gitjoop.core.run.DailyRunRepository;
import com.gitjoop.core.trending.TrendingEntry;
import com.gitjoop.core.trending.TrendingEntryRepository;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * AI 분석 입력 조립 (02-architecture.md §2.3, F-023, F-024). 대상은 그날 소개 행 중 {@code analysis_status = PENDING}인
 * 행만이고, 순위·이력으로 대상을 다시 고르지 않는다(§2.6). 조회는 core 리포지토리 메서드로 한다(§3).
 */
@Component
class AnalysisInputLoader {

    private final DailyRunRepository runs;
    private final IntroductionRepository introductions;
    private final TrendingEntryRepository entries;
    private final DetailHistory history;
    private final TransactionTemplate tx;
    private final AnalysisPrompt prompt;

    AnalysisInputLoader(
            DailyRunRepository runs,
            IntroductionRepository introductions,
            TrendingEntryRepository entries,
            DetailHistory history,
            GitjoopProperties properties,
            PlatformTransactionManager transactionManager) {
        this.runs = runs;
        this.introductions = introductions;
        this.entries = entries;
        this.history = history;
        this.tx = new TransactionTemplate(transactionManager);
        this.prompt = new AnalysisPrompt(properties.llm().maxInputChars());
    }

    /** 그날 행. 없으면 {@link IllegalArgumentException}. */
    DailyRun run(long runId) {
        return Objects.requireNonNull(tx.execute(status -> loadRun(runId)));
    }

    /** 그날 대기 행마다 할 일을 만든다 (순위순). */
    List<AnalysisJob> jobs(long runId) {
        return Objects.requireNonNull(tx.execute(status -> {
            DailyRun run = loadRun(runId);
            return introductions.findOfRunByAnalysisStatus(run, AnalysisStatus.PENDING).stream()
                    .map(intro -> job(run, intro))
                    .toList();
        }));
    }

    /**
     * 소개 행 1개의 할 일(분석 상태와 상관없이). 그날 그 레포의 상세 수집이 성공하지 않았으면 빈 값 (관리 페이지 A4·다시 분석,
     * 02-architecture.md §6.5). 대기 행에 만드는 {@link #jobs}와 같은 입력·프롬프트다.
     */
    Optional<AnalysisJob> jobWithDetail(long introId) {
        return Objects.requireNonNull(tx.execute(status -> introductions
                .findById(introId)
                .filter(intro -> history.of(intro.getRepo(), intro.getRun())
                        .filter(RepoDetailSnapshot::isSuccess)
                        .isPresent())
                .map(intro -> job(intro.getRun(), intro))));
    }

    private AnalysisJob job(DailyRun run, Introduction intro) {
        AnalysisInput input = input(run, intro);
        return new AnalysisJob(
                intro.getId(), input.fullName(), prompt.request(input), AnalysisPrompt.allowedEvidenceIds(input));
    }

    private DailyRun loadRun(long runId) {
        return runs.findById(runId).orElseThrow(() -> new IllegalArgumentException("daily_run이 없습니다: " + runId));
    }

    /** 소개 행 1개의 입력. 트랜잭션 안에서 부른다. */
    AnalysisInput input(DailyRun run, Introduction intro) {
        Repo repo = intro.getRepo();
        Optional<TrendingEntry> entry =
                entries.findOfRunForRepo(run, repo).stream().findFirst();
        Optional<RepoDetailSnapshot> today = history.of(repo, run).filter(RepoDetailSnapshot::isSuccess);
        boolean hasPrevious = history.previous(repo, run.getRunDate()).isPresent();
        List<AnalysisInput.ReleaseNote> releases = history.releasesToPass(repo, run).stream()
                .map(r -> new AnalysisInput.ReleaseNote(r.getTag(), r.getName(), r.getPublishedAt(), r.getBody()))
                .toList();
        return new AnalysisInput(
                repo.getFullName(),
                run.getRunDate(),
                intro.getRank(),
                intro.getPreviousRank(),
                entry.map(TrendingEntry::getDescription).orElse(null),
                entry.map(TrendingEntry::getLanguage).orElse(null),
                entry.map(TrendingEntry::getTodayStars).orElse(null),
                entry.map(TrendingEntry::getTotalStars).orElse(null),
                repo.getGithubCreatedAt(),
                today.map(RepoDetailSnapshot::getReadme).orElse(null),
                hasPrevious,
                hasPrevious ? today.map(RepoDetailSnapshot::getReadmeDiff).orElse(null) : null,
                hasPrevious ? today.map(RepoDetailSnapshot::getChangelogAdded).orElse(null) : null,
                releases);
    }
}
