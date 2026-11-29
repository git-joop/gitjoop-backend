package com.gitjoop.batch.detail;

import static com.gitjoop.batch.detail.FakeGitHubClient.draft;
import static com.gitjoop.batch.detail.FakeGitHubClient.prerelease;
import static com.gitjoop.batch.detail.FakeGitHubClient.release;
import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.core.config.CoreConfiguration;
import com.gitjoop.core.intro.AnalysisStatus;
import com.gitjoop.core.intro.Introduction;
import com.gitjoop.core.intro.IntroductionRepository;
import com.gitjoop.core.intro.IntroVolume;
import com.gitjoop.core.intro.ShortReason;
import com.gitjoop.core.repo.DetailScope;
import com.gitjoop.core.repo.Release;
import com.gitjoop.core.repo.ReleaseRepository;
import com.gitjoop.core.repo.Repo;
import com.gitjoop.core.repo.RepoDetailSnapshot;
import com.gitjoop.core.repo.RepoDetailSnapshotRepository;
import com.gitjoop.core.repo.RepoRepository;
import com.gitjoop.core.run.DailyRun;
import com.gitjoop.core.run.DailyRunRepository;
import com.gitjoop.core.run.DailyRunStatus;
import com.gitjoop.core.testsupport.PostgresContainerConfiguration;
import com.gitjoop.core.testsupport.TestGitjoopProperties;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.function.Consumer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.AutoConfigurationPackage;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * BE-004·BE-015 수용 기준: 상세 수집·변화 계산. 실제 postgres:18(Flyway V1), 메모리 가짜 GitHub, 바꿀 수 있는 Clock으로 확인한다.
 * GitHub HTTP 호출 자체는 {@link RestGitHubClientTest}가 MockRestServiceServer로 확인한다.
 */
@SpringBootTest(classes = GitHubDetailStepTest.App.class, properties = {
        TestGitjoopProperties.PUBLIC_BASE_URL, TestGitjoopProperties.OPERATOR_ADDRESS, TestGitjoopProperties.FROM_ADDRESS})
@Import(PostgresContainerConfiguration.class)
class GitHubDetailStepTest {

    static final ZoneId KST = CoreConfiguration.ZONE;
    static final LocalDate DAY1 = LocalDate.of(2026, 11, 24);
    static final LocalDate DAY2 = LocalDate.of(2026, 11, 25);

    @SpringBootConfiguration
    @EnableAutoConfiguration
    @AutoConfigurationPackage(basePackages = "com.gitjoop.core")
    @Import({CoreConfiguration.class, DetailHistory.class, GitHubDetailStep.class})
    static class App {

        @Bean
        FakeGitHubClient fakeGitHubClient() {
            return new FakeGitHubClient();
        }

        @Bean
        @Primary
        MutableClock testClock() {
            return new MutableClock();
        }
    }

    /** 테스트가 시각을 옮길 수 있는 Clock. */
    static class MutableClock extends Clock {
        Instant now = Instant.parse("2026-11-23T21:00:00Z");

        @Override
        public ZoneId getZone() {
            return KST;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }

    @Autowired GitHubDetailStep step;
    @Autowired DetailHistory history;
    @Autowired FakeGitHubClient gitHub;
    @Autowired MutableClock clock;
    @Autowired DailyRunRepository runs;
    @Autowired RepoRepository repos;
    @Autowired IntroductionRepository introductions;
    @Autowired ReleaseRepository releases;
    @Autowired RepoDetailSnapshotRepository snapshots;
    @Autowired JdbcTemplate jdbc;
    @Autowired TransactionTemplate tx;

    @BeforeEach
    void cleanUp() {
        jdbc.execute("truncate table introduction, release, repo_detail_snapshot, trending_entry, trending_snapshot,"
                + " delivery, daily_run, repository restart identity cascade");
        gitHub.reset();
    }

    // ── 도우미 ──────────────────────────────────────────────

    /** 그날 06:00 KST(수집·선별 뒤)에 상세 수집한다. */
    DailyRun runOn(LocalDate date) {
        clock.now = ZonedDateTime.of(date.atTime(6, 0), KST).toInstant();
        return runs.save(new DailyRun(date, DailyRunStatus.FETCHING_DETAIL, clock.instant()));
    }

    Repo repo(String fullName) {
        String[] parts = fullName.split("/");
        return repos.findByFullName(fullName)
                .orElseGet(() -> repos.save(new Repo(parts[0], parts[1], DAY1, clock.instant())));
    }

    Introduction intro(DailyRun run, String fullName, IntroVolume planned, Consumer<Introduction> customize) {
        Introduction intro = new Introduction(run, repo(fullName), 1, planned, clock.instant());
        customize.accept(intro);
        return introductions.save(intro);
    }

    Introduction intro(DailyRun run, String fullName, IntroVolume planned) {
        return intro(run, fullName, planned, i -> {});
    }

    Introduction reload(Introduction intro) {
        return introductions.findById(intro.getId()).orElseThrow();
    }

    RepoDetailSnapshot snapshot(String fullName, DailyRun run) {
        return tx.execute(s -> history.of(repo(fullName), runs.findById(run.getId()).orElseThrow()).orElseThrow());
    }

    List<String> passedTags(String fullName, DailyRun run) {
        return tx.execute(s -> history.releasesToPass(repo(fullName), runs.findById(run.getId()).orElseThrow())
                .stream().map(Release::getTag).toList());
    }

    // ── 릴리스 ──────────────────────────────────────────────

    @Test
    void draft_prerelease는_빠지고_처음_수집한_레포는_최근_정식_릴리스_3개가_넘어간다() {
        DailyRun run = runOn(DAY1);
        Introduction intro = intro(run, "octo/cat", IntroVolume.FULL);
        gitHub.repo("octo/cat").releases.addAll(List.of(
                draft("v6.0.0"),
                prerelease("v6.0.0-rc1", "2026-11-23T00:00:00Z"),
                release("v5.0.0", "2026-11-20T00:00:00Z"),
                release("v4.0.0", "2026-11-10T00:00:00Z"),
                release("v3.0.0", "2026-10-01T00:00:00Z"),
                release("v2.0.0", "2026-09-01T00:00:00Z"),
                release("v1.0.0", "2026-08-01T00:00:00Z")));

        step.run(run.getId());

        assertThat(passedTags("octo/cat", run)).containsExactly("v5.0.0", "v4.0.0", "v3.0.0");
        assertThat(releases.findAll()).extracting(Release::getTag)
                .containsExactlyInAnyOrder("v5.0.0", "v4.0.0", "v3.0.0");
        RepoDetailSnapshot snapshot = snapshot("octo/cat", run);
        assertThat(snapshot.isSuccess()).isTrue();
        assertThat(snapshot.getScope()).isEqualTo(DetailScope.FULL);
        assertThat(snapshot.getLatestReleaseTag()).isEqualTo("v5.0.0");
        assertThat(snapshot.getReadme()).isEqualTo("# 레포\n설명");
        assertThat(snapshot.getReadmeDiff()).isNull();
        assertThat(reload(intro).getVolume()).isEqualTo(IntroVolume.FULL);
        assertThat(reload(intro).getAnalysisStatus()).isEqualTo(AnalysisStatus.PENDING);
        assertThat(repos.findByFullName("octo/cat").orElseThrow().getGithubCreatedAt())
                .isEqualTo(Instant.parse("2024-01-01T00:00:00Z"));
    }

    @Test
    void 어제_상세_수집한_레포도_오늘_범위_FULL로_모두_받고_변화가_계산되며_분량은_FULL_그대로다() {
        FakeGitHubClient.RepoState cat = gitHub.repo("octo/cat");
        cat.readme = "# 고양이\n설치\n옛 설명";
        cat.changelog = "# Changelog\n## 1.0.0\n- 처음";
        cat.releases.add(release("v1.0.0", "2026-11-01T00:00:00Z"));
        DailyRun day1 = runOn(DAY1);
        intro(day1, "octo/cat", IntroVolume.FULL);
        step.run(day1.getId());

        // DAY1 06:00 이후 새 릴리스 1개. draft·pre-release는 새 릴리스가 아니다
        cat.readme = "# 고양이\n설치\n새 설명";
        cat.changelog = "# Changelog\n## 1.1.0\n- 빨라짐\n## 1.0.0\n- 처음";
        cat.releases.addAll(0, List.of(draft("v2.0.0"), prerelease("v2.0.0-rc1", "2026-11-24T12:00:00Z"),
                release("v1.1.0", "2026-11-24T12:00:00Z")));
        DailyRun day2 = runOn(DAY2);
        Introduction intro = intro(day2, "octo/cat", IntroVolume.FULL, i -> i.setTop10(true));
        gitHub.calls.clear();

        step.run(day2.getId());

        assertThat(gitHub.calls).containsExactlyInAnyOrder(
                "releases octo/cat", "repo octo/cat", "readme octo/cat", "changelog octo/cat");
        RepoDetailSnapshot snapshot = snapshot("octo/cat", day2);
        assertThat(snapshot.getScope()).isEqualTo(DetailScope.FULL);
        assertThat(snapshot.isSuccess()).isTrue();
        assertThat(snapshot.getReadmeDiff()).contains("-옛 설명", "+새 설명");
        assertThat(snapshot.getChangelogAdded()).isEqualTo("## 1.1.0\n- 빨라짐");
        assertThat(passedTags("octo/cat", day2)).containsExactly("v1.1.0");
        Introduction reloaded = reload(intro);
        assertThat(reloaded.getVolume()).isEqualTo(IntroVolume.FULL);
        assertThat(reloaded.getPlannedVolume()).isEqualTo(IntroVolume.FULL);
        assertThat(reloaded.getAnalysisStatus()).isEqualTo(AnalysisStatus.PENDING);
        assertThat(reloaded.getShortReason()).isNull();
    }

    @Test
    void 짧은_소개로_계획된_소개_행도_범위_FULL로_수집하고_분량은_바꾸지_않는다() {
        // 지금 규칙은 SHORT를 계획하지 않지만, 상세 수집은 분량과 상관없이 소개 행 전부를 FULL로 수집한다(§2.5)
        gitHub.repo("octo/dog").releases.add(release("v1.0.0", "2026-11-01T00:00:00Z"));
        DailyRun day1 = runOn(DAY1);
        intro(day1, "octo/dog", IntroVolume.FULL);
        step.run(day1.getId());
        gitHub.repo("octo/dog").releases.add(0, release("v1.1.0", "2026-11-24T12:00:00Z"));

        DailyRun day2 = runOn(DAY2);
        Introduction dog = intro(day2, "octo/dog", IntroVolume.SHORT);
        gitHub.calls.clear();
        step.run(day2.getId());

        assertThat(gitHub.calls).containsExactlyInAnyOrder(
                "releases octo/dog", "repo octo/dog", "readme octo/dog", "changelog octo/dog");
        assertThat(snapshot("octo/dog", day2).getScope()).isEqualTo(DetailScope.FULL);
        assertThat(snapshot("octo/dog", day2).getReadme()).isNotNull();
        assertThat(reload(dog).getVolume()).isEqualTo(IntroVolume.SHORT);
        assertThat(reload(dog).getAnalysisStatus()).isEqualTo(AnalysisStatus.NOT_REQUIRED);
    }

    // ── README·CHANGELOG 변화 ──────────────────────────────

    @Test
    void README_바뀐_부분과_CHANGELOG_추가분이_계산되고_오늘_다시_실행해도_오늘_기록과_비교하지_않는다() {
        FakeGitHubClient.RepoState cat = gitHub.repo("octo/cat");
        cat.readme = "# 고양이\n설치\n옛 설명";
        cat.changelog = "# Changelog\n## 1.0.0\n- 처음";
        DailyRun day1 = runOn(DAY1);
        intro(day1, "octo/cat", IntroVolume.FULL);
        step.run(day1.getId());

        cat.readme = "# 고양이\n설치\n새 설명";
        cat.changelog = "# Changelog\n## 1.1.0\n- 빨라짐\n## 1.0.0\n- 처음";
        DailyRun day2 = runOn(DAY2);
        Introduction intro = intro(day2, "octo/cat", IntroVolume.FULL);
        step.run(day2.getId());

        RepoDetailSnapshot snapshot = snapshot("octo/cat", day2);
        assertThat(snapshot.getReadmeDiff()).contains("-옛 설명", "+새 설명");
        assertThat(snapshot.getChangelogAdded()).isEqualTo("## 1.1.0\n- 빨라짐");
        assertThat(snapshot.getReadme()).isEqualTo("# 고양이\n설치\n새 설명");
        assertThat(snapshot.getChangelog()).isEqualTo(cat.changelog);

        // 같은 날 다시 실행: 오늘 기록이 있는 레포는 다시 수집하지 않고, 변화도 그대로(오늘 기록과 비교해 비지 않음)
        cat.readme = "# 고양이\n또 바뀜";
        gitHub.calls.clear();
        step.run(day2.getId());
        assertThat(gitHub.calls).isEmpty();
        assertThat(snapshot("octo/cat", day2).getReadmeDiff()).contains("-옛 설명", "+새 설명");
        assertThat(reload(intro).getVolume()).isEqualTo(IntroVolume.FULL);

        // 직전 상세 수집은 오늘 기록이 있어도 run_date < 오늘인 것
        LocalDate previousDate = tx.execute(s ->
                history.previous(repo("octo/cat"), DAY2).orElseThrow().getRun().getRunDate());
        assertThat(previousDate).isEqualTo(DAY1);
    }

    @Test
    void 바뀐_것이_없으면_변화가_없다() {
        DailyRun day1 = runOn(DAY1);
        intro(day1, "octo/cat", IntroVolume.FULL);
        step.run(day1.getId());
        DailyRun day2 = runOn(DAY2);
        intro(day2, "octo/cat", IntroVolume.FULL);
        step.run(day2.getId());

        assertThat(snapshot("octo/cat", day2).getReadmeDiff()).isNull();
        assertThat(snapshot("octo/cat", day2).getChangelogAdded()).isNull();
    }

    @Test
    void 이전에_남은_릴리스만_확인한_기록은_건너뛰고_README를_받은_직전_수집과_비교한다() {
        // BE-015 이후로는 RELEASES_ONLY 기록이 생기지 않지만, 이미 있는 기록은 비교 기준에서 건너뛴다(§2.5)
        FakeGitHubClient.RepoState cat = gitHub.repo("octo/cat");
        cat.readme = "옛 README";
        DailyRun day1 = runOn(DAY1);
        intro(day1, "octo/cat", IntroVolume.FULL);
        step.run(day1.getId());
        DailyRun day2 = runOn(DAY2);
        tx.executeWithoutResult(s -> snapshots.save(new RepoDetailSnapshot(repo("octo/cat"),
                runs.findById(day2.getId()).orElseThrow(), DetailScope.RELEASES_ONLY, true, clock.instant())));

        cat.readme = "새 README";
        DailyRun day3 = runOn(DAY2.plusDays(1));
        intro(day3, "octo/cat", IntroVolume.FULL);
        step.run(day3.getId());

        assertThat(snapshot("octo/cat", day3).getReadmeDiff()).contains("-옛 README", "+새 README");
    }

    // ── 실패 ──────────────────────────────────────────────

    @Test
    void CHANGELOG가_없는_것은_정상이다() {
        DailyRun run = runOn(DAY1);
        Introduction intro = intro(run, "octo/cat", IntroVolume.FULL);

        step.run(run.getId());

        RepoDetailSnapshot snapshot = snapshot("octo/cat", run);
        assertThat(snapshot.isSuccess()).isTrue();
        assertThat(snapshot.getChangelog()).isNull();
        assertThat(reload(intro).getVolume()).isEqualTo(IntroVolume.FULL);
    }

    @Test
    void README를_받지_못한_레포는_짧은_소개로_저장되고_사유가_남는다() {
        gitHub.repo("octo/noreadme").readme = null;
        gitHub.repo("octo/broken").fail = true;
        gitHub.repo("octo/ok");
        DailyRun run = runOn(DAY1);
        Introduction noReadme = intro(run, "octo/noreadme", IntroVolume.FULL);
        Introduction broken = intro(run, "octo/broken", IntroVolume.FULL);
        Introduction ok = intro(run, "octo/ok", IntroVolume.FULL);

        step.run(run.getId());

        for (Introduction failed : List.of(reload(noReadme), reload(broken))) {
            assertThat(failed.getVolume()).isEqualTo(IntroVolume.SHORT);
            assertThat(failed.getPlannedVolume()).isEqualTo(IntroVolume.FULL);
            assertThat(failed.getShortReason()).isEqualTo(ShortReason.DETAIL_FAILED);
            assertThat(failed.getAnalysisStatus()).isEqualTo(AnalysisStatus.NOT_REQUIRED);
        }
        assertThat(snapshot("octo/noreadme", run).isSuccess()).isFalse();
        assertThat(snapshot("octo/noreadme", run).getFailureReason()).isEqualTo(GitHubDetailStep.README_MISSING);
        assertThat(snapshot("octo/broken", run).isSuccess()).isFalse();
        assertThat(snapshot("octo/broken", run).getFailureReason()).contains("500");
        // 한 레포의 실패는 다른 레포에 영향이 없다
        assertThat(reload(ok).getVolume()).isEqualTo(IntroVolume.FULL);
    }

    @Test
    void 실패한_상세_수집은_직전_상세_수집으로_쓰지_않는다() {
        FakeGitHubClient.RepoState cat = gitHub.repo("octo/cat");
        cat.readme = "처음";
        DailyRun day1 = runOn(DAY1);
        intro(day1, "octo/cat", IntroVolume.FULL);
        step.run(day1.getId());

        cat.fail = true;
        DailyRun day2 = runOn(DAY2);
        intro(day2, "octo/cat", IntroVolume.FULL);
        step.run(day2.getId());

        cat.fail = false;
        cat.readme = "나중";
        DailyRun day3 = runOn(DAY2.plusDays(1));
        intro(day3, "octo/cat", IntroVolume.FULL);
        step.run(day3.getId());

        assertThat(snapshot("octo/cat", day3).getReadmeDiff()).contains("-처음", "+나중");
    }
}
