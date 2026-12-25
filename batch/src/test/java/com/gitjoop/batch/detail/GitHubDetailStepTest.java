package com.gitjoop.batch.detail;

import static com.gitjoop.batch.detail.FakeGitHubClient.draft;
import static com.gitjoop.batch.detail.FakeGitHubClient.prerelease;
import static com.gitjoop.batch.detail.FakeGitHubClient.release;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.gitjoop.core.config.CoreConfiguration;
import com.gitjoop.core.intro.AnalysisStatus;
import com.gitjoop.core.intro.IntroVolume;
import com.gitjoop.core.intro.Introduction;
import com.gitjoop.core.intro.IntroductionRepository;
import com.gitjoop.core.intro.ShortReason;
import com.gitjoop.core.log.LogSafe;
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
import com.gitjoop.core.testsupport.DatabaseCleaner;
import com.gitjoop.core.testsupport.MutableClock;
import com.gitjoop.core.testsupport.PostgresContainerConfiguration;
import com.gitjoop.core.testsupport.TestGitjoopProperties;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.function.Consumer;
import org.junit.jupiter.api.AfterEach;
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
 * BE-004·BE-015·BE-018 수용 기준: 상세 수집·변화 계산. 실제 postgres:18(Flyway V1), 메모리 가짜 GitHub, 바꿀 수 있는 Clock으로 확인한다.
 * GitHub HTTP 호출 자체는 {@link RestGitHubClientTest}가 MockRestServiceServer로 확인한다.
 */
@SpringBootTest(
        classes = GitHubDetailStepTest.App.class,
        properties = {
            TestGitjoopProperties.PUBLIC_BASE_URL,
            TestGitjoopProperties.OPERATOR_ADDRESS,
            TestGitjoopProperties.FROM_ADDRESS
        })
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
            return new MutableClock(Instant.parse("2026-11-23T21:00:00Z"));
        }
    }

    @Autowired
    GitHubDetailStep step;

    @Autowired
    DetailHistory history;

    @Autowired
    FakeGitHubClient gitHub;

    @Autowired
    MutableClock clock;

    @Autowired
    DailyRunRepository runs;

    @Autowired
    RepoRepository repos;

    @Autowired
    IntroductionRepository introductions;

    @Autowired
    ReleaseRepository releases;

    @Autowired
    RepoDetailSnapshotRepository snapshots;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    TransactionTemplate tx;

    @BeforeEach
    void cleanUp() {
        new DatabaseCleaner(jdbc).clean();
        gitHub.reset();
    }

    /** 인터럽트 테스트가 실패해도 다음 테스트에 인터럽트 표시가 남지 않게 한다. */
    @AfterEach
    void clearInterrupt() {
        Thread.interrupted();
    }

    // ── 도우미 ──────────────────────────────────────────────

    /** 그날 06:00 KST(수집·선별 뒤)에 상세 수집한다. */
    DailyRun runOn(LocalDate date) {
        clock.set(date, LocalTime.of(6, 0));
        return runs.save(new DailyRun(date, DailyRunStatus.FETCHING_DETAIL, clock.instant()));
    }

    Repo repo(String fullName) {
        String[] parts = fullName.split("/", -1);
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

    /** 순위를 정한 전체 소개 행. 상세 수집은 순위순으로 레포를 처리한다. */
    Introduction introAt(DailyRun run, String fullName, int rank) {
        return introductions.save(new Introduction(run, repo(fullName), rank, IntroVolume.FULL, clock.instant()));
    }

    boolean hasSnapshot(String fullName, DailyRun run) {
        return Boolean.TRUE.equals(tx.execute(
                s -> history.of(repo(fullName), runs.findById(run.getId()).orElseThrow())
                        .isPresent()));
    }

    /** 소개 행이 상세 수집 전 그대로인지(분량·짧은 소개 사유·AI 분석 상태). */
    void assertUntouched(Introduction intro) {
        Introduction reloaded = reload(intro);
        assertThat(reloaded.getVolume()).isEqualTo(IntroVolume.FULL);
        assertThat(reloaded.getShortReason()).isNull();
        assertThat(reloaded.getAnalysisStatus()).isEqualTo(AnalysisStatus.PENDING);
    }

    Introduction reload(Introduction intro) {
        return introductions.findById(intro.getId()).orElseThrow();
    }

    RepoDetailSnapshot snapshot(String fullName, DailyRun run) {
        return tx.execute(
                s -> history.of(repo(fullName), runs.findById(run.getId()).orElseThrow())
                        .orElseThrow());
    }

    List<String> passedTags(String fullName, DailyRun run) {
        return tx.execute(s -> history
                .releasesToPass(repo(fullName), runs.findById(run.getId()).orElseThrow())
                .stream()
                .map(Release::getTag)
                .toList());
    }

    // ── 릴리스 ──────────────────────────────────────────────

    @Test
    void draft_prerelease는_빠지고_처음_수집한_레포는_최근_정식_릴리스_3개가_넘어간다() {
        DailyRun run = runOn(DAY1);
        Introduction intro = intro(run, "octo/cat", IntroVolume.FULL);
        gitHub.repo("octo/cat")
                .releases
                .addAll(List.of(
                        draft("v6.0.0"),
                        prerelease("v6.0.0-rc1", "2026-11-23T00:00:00Z"),
                        release("v5.0.0", "2026-11-20T00:00:00Z"),
                        release("v4.0.0", "2026-11-10T00:00:00Z"),
                        release("v3.0.0", "2026-10-01T00:00:00Z"),
                        release("v2.0.0", "2026-09-01T00:00:00Z"),
                        release("v1.0.0", "2026-08-01T00:00:00Z")));

        step.run(run.getId());

        assertThat(passedTags("octo/cat", run)).containsExactly("v5.0.0", "v4.0.0", "v3.0.0");
        assertThat(releases.findAll())
                .extracting(Release::getTag)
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
        cat.releases.addAll(
                0,
                List.of(
                        draft("v2.0.0"),
                        prerelease("v2.0.0-rc1", "2026-11-24T12:00:00Z"),
                        release("v1.1.0", "2026-11-24T12:00:00Z")));
        DailyRun day2 = runOn(DAY2);
        Introduction intro = intro(day2, "octo/cat", IntroVolume.FULL, i -> i.setTop10(true));
        gitHub.calls.clear();

        step.run(day2.getId());

        assertThat(gitHub.calls)
                .containsExactlyInAnyOrder(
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

        assertThat(gitHub.calls)
                .containsExactlyInAnyOrder(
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
    void 직전에_CHANGELOG가_없었으면_오늘_새로_생겨도_추가분이_없다() {
        FakeGitHubClient.RepoState cat = gitHub.repo("octo/cat");
        cat.readme = "# 고양이";
        cat.changelog = null;
        DailyRun day1 = runOn(DAY1);
        intro(day1, "octo/cat", IntroVolume.FULL);
        step.run(day1.getId());

        cat.changelog = "# Changelog\n## 1.0.0\n- 처음";
        DailyRun day2 = runOn(DAY2);
        intro(day2, "octo/cat", IntroVolume.FULL);
        step.run(day2.getId());

        RepoDetailSnapshot snapshot = snapshot("octo/cat", day2);
        assertThat(snapshot.getChangelog()).isEqualTo(cat.changelog);
        assertThat(snapshot.getChangelogAdded()).isNull();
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
        tx.executeWithoutResult(s -> snapshots.save(new RepoDetailSnapshot(
                repo("octo/cat"),
                runs.findById(day2.getId()).orElseThrow(),
                DetailScope.RELEASES_ONLY,
                true,
                clock.instant())));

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

    /** BE-067: 상세 수집이 성공한 레포는 github_node_id가 채워지고, 이미 있으면 바꾸지 않는다. 이름은 그대로다. */
    @Test
    void 기본_정보의_node_id를_비어_있을_때만_저장한다() {
        DailyRun run = runOn(DAY1);
        intro(run, "octo/cat", IntroVolume.FULL);
        Repo kept = repo("octo/kept");
        kept.setGithubNodeId("R_old");
        repos.save(kept);
        introAt(run, "octo/kept", 2);

        step.run(run.getId());

        assertThat(repo("octo/cat").getGithubNodeId()).isEqualTo(FakeGitHubClient.nodeId("octo/cat"));
        assertThat(repo("octo/cat").getFullName()).isEqualTo("octo/cat");
        assertThat(repo("octo/kept").getGithubNodeId()).isEqualTo("R_old");
    }

    /** BE-074: 갱신이 저장한 새 형식 id는 상세 수집이 REST의 옛 형식 node_id로 되돌리지 않는다. */
    @Test
    void 저장된_새_형식_node_id를_REST의_옛_형식_node_id로_바꾸지_않는다() {
        DailyRun run = runOn(DAY1);
        Repo kept = repo("octo/kept");
        kept.setGithubNodeId("R_kgDOkept");
        repos.save(kept);
        introAt(run, "octo/kept", 1);
        gitHub.repo("octo/kept").restNodeId = "MDEwOlJlcG9zaXRvcnkxMjM0NQ==";

        step.run(run.getId());

        assertThat(gitHub.calls).contains("repo octo/kept");
        assertThat(repo("octo/kept").getGithubNodeId()).isEqualTo("R_kgDOkept");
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

    @Test
    void GitHub_오류로_실패한_레포는_success_false와_짧은_소개_DETAIL_FAILED다() {
        gitHub.repo("octo/broken").fail = true;
        DailyRun run = runOn(DAY1);
        Introduction broken = intro(run, "octo/broken", IntroVolume.FULL);

        step.run(run.getId());

        RepoDetailSnapshot snapshot = snapshot("octo/broken", run);
        assertThat(snapshot.isSuccess()).isFalse();
        assertThat(snapshot.getFailureReason()).isEqualTo("octo/broken releases 요청 실패: 500");
        Introduction reloaded = reload(broken);
        assertThat(reloaded.getVolume()).isEqualTo(IntroVolume.SHORT);
        assertThat(reloaded.getShortReason()).isEqualTo(ShortReason.DETAIL_FAILED);
        assertThat(reloaded.getAnalysisStatus()).isEqualTo(AnalysisStatus.NOT_REQUIRED);
    }

    // ── 계속 있는 레포·새 릴리스 태그 (BE-079) ─────────────────

    @Test
    void 계속_있는_레포_한_줄은_상세_수집이_실패해도_LINE_그대로고_실패_기록만_남는다() {
        gitHub.repo("octo/broken").fail = true;
        gitHub.repo("octo/noreadme").readme = null;
        gitHub.repo("octo/full").fail = true;
        gitHub.repo("octo/back").fail = true;
        DailyRun run = runOn(DAY1);
        Introduction broken = intro(run, "octo/broken", IntroVolume.LINE);
        Introduction noReadme = intro(run, "octo/noreadme", IntroVolume.LINE);
        Introduction full = intro(run, "octo/full", IntroVolume.FULL);
        Introduction back = intro(run, "octo/back", IntroVolume.RETURN);

        step.run(run.getId());

        for (Introduction line : List.of(reload(broken), reload(noReadme))) {
            assertThat(line.getVolume()).isEqualTo(IntroVolume.LINE);
            assertThat(line.getShortReason()).isNull();
            assertThat(line.getAnalysisStatus()).isEqualTo(AnalysisStatus.NOT_REQUIRED);
            assertThat(line.getNewReleaseTag()).isNull();
        }
        assertThat(snapshot("octo/broken", run).isSuccess()).isFalse();
        assertThat(snapshot("octo/noreadme", run).getFailureReason()).isEqualTo(GitHubDetailStep.README_MISSING);
        for (Introduction failed : List.of(reload(full), reload(back))) {
            assertThat(failed.getVolume()).isEqualTo(IntroVolume.SHORT);
            assertThat(failed.getShortReason()).isEqualTo(ShortReason.DETAIL_FAILED);
        }
    }

    @Test
    void 직전_상세_수집_뒤_나온_정식_릴리스_중_가장_최근_태그가_새_릴리스_태그다() {
        FakeGitHubClient.RepoState cat = gitHub.repo("octo/cat");
        cat.releases.add(release("v1.0.0", "2026-11-01T00:00:00Z"));
        DailyRun day1 = runOn(DAY1);
        Introduction first = intro(day1, "octo/cat", IntroVolume.FULL);
        step.run(day1.getId());

        cat.releases.addAll(
                0,
                List.of(
                        draft("v3.0.0"),
                        prerelease("v2.1.0-rc1", "2026-11-24T20:00:00Z"),
                        release("v2.0", "2026-11-24T12:00:00Z"),
                        release("v1.9", "2026-11-24T08:00:00Z")));
        DailyRun day2 = runOn(DAY2);
        Introduction line = intro(day2, "octo/cat", IntroVolume.LINE);
        step.run(day2.getId());

        assertThat(reload(first).getNewReleaseTag()).as("직전 상세 수집이 없으면 null").isNull();
        assertThat(reload(line).getNewReleaseTag()).isEqualTo("v2.0");
    }

    @Test
    void 직전_상세_수집_뒤_새_정식_릴리스가_없거나_오늘_수집이_실패하면_새_릴리스_태그는_null이다() {
        FakeGitHubClient.RepoState cat = gitHub.repo("octo/cat");
        FakeGitHubClient.RepoState dog = gitHub.repo("octo/dog");
        cat.releases.add(release("v1.0.0", "2026-11-01T00:00:00Z"));
        dog.releases.add(release("v1.0.0", "2026-11-01T00:00:00Z"));
        DailyRun day1 = runOn(DAY1);
        intro(day1, "octo/cat", IntroVolume.FULL);
        intro(day1, "octo/dog", IntroVolume.FULL);
        step.run(day1.getId());

        cat.releases.add(0, prerelease("v2.0.0-rc1", "2026-11-24T12:00:00Z"));
        dog.releases.add(0, release("v2.0.0", "2026-11-24T12:00:00Z"));
        dog.readme = null;
        DailyRun day2 = runOn(DAY2);
        Introduction catLine = intro(day2, "octo/cat", IntroVolume.LINE);
        Introduction dogLine = intro(day2, "octo/dog", IntroVolume.LINE);
        step.run(day2.getId());

        assertThat(reload(catLine).getNewReleaseTag()).isNull();
        assertThat(reload(dogLine).getNewReleaseTag()).isNull();
        assertThat(reload(dogLine).getVolume()).isEqualTo(IntroVolume.LINE);
    }

    // ── 인터럽트(앱 종료) ─────────────────────────────────────

    @Test
    void GitHub_호출_중_인터럽트되면_중단하고_남은_레포는_건드리지_않으며_다시_부르면_남은_레포부터_수집한다() {
        DailyRun run = runOn(DAY1);
        Introduction first = introAt(run, "octo/one", 1);
        Introduction second = introAt(run, "octo/two", 2);
        Introduction third = introAt(run, "octo/three", 3);
        // RestGitHubClient처럼: 인터럽트된 스레드에서 요청이 GitHubClientException으로 바뀌고 표시는 켜진 채다
        gitHub.repo("octo/two").onCall = what -> {
            Thread.currentThread().interrupt();
            throw new GitHubClientException(
                    "octo/two " + what + " 요청 실패", new IllegalStateException("Request was interrupted"));
        };

        assertThatThrownBy(() -> step.run(run.getId())).isInstanceOf(CancellationException.class);
        assertThat(Thread.interrupted()).as("인터럽트 표시는 켜진 채").isTrue();

        assertThat(snapshot("octo/one", run).isSuccess()).isTrue();
        assertThat(hasSnapshot("octo/two", run))
                .as("인터럽트된 레포를 DETAIL_FAILED로 저장하지 않음")
                .isFalse();
        assertThat(hasSnapshot("octo/three", run)).isFalse();
        assertUntouched(second);
        assertUntouched(third);
        assertThat(gitHub.calls).noneMatch(call -> call.endsWith("octo/three"));

        // 재시작: 이미 저장된 레포는 다시 부르지 않고 남은 레포부터
        gitHub.repo("octo/two").onCall = what -> {};
        gitHub.calls.clear();
        step.run(run.getId());

        assertThat(gitHub.calls).noneMatch(call -> call.endsWith("octo/one"));
        assertThat(gitHub.calls).contains("releases octo/two", "releases octo/three");
        assertThat(snapshot("octo/two", run).isSuccess()).isTrue();
        assertThat(snapshot("octo/three", run).isSuccess()).isTrue();
        assertUntouched(first);
        assertUntouched(second);
        assertUntouched(third);
    }

    @Test
    void 레포_사이에_인터럽트되면_다음_레포를_시작하지_않고_중단한다() {
        DailyRun run = runOn(DAY1);
        introAt(run, "octo/one", 1);
        Introduction second = introAt(run, "octo/two", 2);
        // 1번째 레포의 마지막 요청 중에 인터럽트가 걸렸지만 요청 자체는 끝남
        gitHub.repo("octo/one").onCall = what -> {
            if (what.equals("changelog")) {
                Thread.currentThread().interrupt();
            }
        };

        assertThatThrownBy(() -> step.run(run.getId())).isInstanceOf(CancellationException.class);
        assertThat(Thread.interrupted()).isTrue();

        assertThat(gitHub.calls).noneMatch(call -> call.endsWith("octo/two"));
        assertThat(hasSnapshot("octo/two", run)).isFalse();
        assertUntouched(second);
    }

    // ── 레포 하나의 예기치 못한 오류 ───────────────────────────

    @Test
    void 레포_하나에서_예기치_못한_오류가_나면_그_레포만_실패로_두고_나머지는_정상_수집한다() {
        DailyRun run = runOn(DAY1);
        Introduction first = introAt(run, "octo/one", 1);
        Introduction second = introAt(run, "octo/two", 2);
        Introduction third = introAt(run, "octo/three", 3);
        gitHub.repo("octo/two").onCall = what -> {
            if (what.equals("repo")) {
                throw new IllegalStateException("외부 데이터 이상", new NumberFormatException("x"));
            }
        };

        step.run(run.getId()); // 예외 없이 끝남

        RepoDetailSnapshot failed = snapshot("octo/two", run);
        assertThat(failed.isSuccess()).isFalse();
        assertThat(failed.getFailureReason())
                .startsWith("예기치 못한 오류 (")
                .isEqualTo("예기치 못한 오류 (IllegalStateException ← NumberFormatException)");
        Introduction reloaded = reload(second);
        assertThat(reloaded.getVolume()).isEqualTo(IntroVolume.SHORT);
        assertThat(reloaded.getShortReason()).isEqualTo(ShortReason.DETAIL_FAILED);
        assertThat(reloaded.getAnalysisStatus()).isEqualTo(AnalysisStatus.NOT_REQUIRED);

        assertThat(snapshot("octo/one", run).isSuccess()).isTrue();
        assertThat(snapshot("octo/three", run).isSuccess()).isTrue();
        assertUntouched(first);
        assertUntouched(third);
    }

    @Test
    void 저장_중_DB_오류가_나도_그_레포의_저장은_버리고_새_트랜잭션으로_실패를_기록한다() {
        // PostgreSQL은 문자열 칸(varchar·text 모두)에 NUL 문자(\u0000)를 받지 않는다. 칸 길이·타입에 기대지 않고
        // 저장 트랜잭션 안에서 상세 수집 기록을 쓴 뒤 릴리스 저장(본문은 release에만 들어감)이 실패하게 한다
        gitHub.repo("octo/two")
                .releases
                .add(new GitHubRelease(
                        "v1.0.0",
                        "v1.0.0",
                        "노트\u0000끝",
                        "https://github.com/octo/two/releases/tag/v1.0.0",
                        Instant.parse("2026-11-20T00:00:00Z"),
                        false,
                        false));
        DailyRun run = runOn(DAY1);
        introAt(run, "octo/one", 1);
        Introduction second = introAt(run, "octo/two", 2);
        Introduction third = introAt(run, "octo/three", 3);

        step.run(run.getId());

        RepoDetailSnapshot failed = snapshot("octo/two", run);
        assertThat(failed.isSuccess()).isFalse();
        assertThat(failed.getFailureReason()).startsWith("예기치 못한 오류 (");
        assertThat(failed.getReadme()).as("버린 트랜잭션의 성공 기록은 남지 않음").isNull();
        assertThat(jdbc.queryForObject("select count(*) from release", Integer.class))
                .isZero();
        assertThat(reload(second).getShortReason()).isEqualTo(ShortReason.DETAIL_FAILED);
        assertThat(snapshot("octo/three", run).isSuccess()).isTrue();
        assertUntouched(third);
    }

    @Test
    void 클래스_이름_사슬은_단순_이름을_원인_순서로_잇고_메시지를_담지_않는다() {
        assertThat(LogSafe.describe(new IllegalStateException("secret", new RuntimeException("x"))))
                .isEqualTo("IllegalStateException ← RuntimeException");
    }

    @Test
    void 예기치_못한_실패_사유는_LogSafe_형식이라_원인이_깊어도_자르지_않는다() {
        // BE-028: 깊이 5에서 자르던 복사본 대신 LogSafe.describe를 쓴다(02-architecture.md §4.3)
        DailyRun run = runOn(DAY1);
        introAt(run, "octo/one", 1);
        // 원인 6단계(예전 복사본은 앞 5개만 남겼다)
        RuntimeException chain = new RuntimeException(
                "secret 0",
                new IllegalStateException(
                        "secret 1",
                        new IllegalArgumentException(
                                "secret 2",
                                new UnsupportedOperationException(
                                        "secret 3",
                                        new UncheckedIOException("secret 4", new IOException("secret 5"))))));
        gitHub.repo("octo/one").onCall = what -> {
            if (what.equals("repo")) {
                throw chain;
            }
        };

        step.run(run.getId());

        RepoDetailSnapshot failed = snapshot("octo/one", run);
        assertThat(failed.getFailureReason())
                .isEqualTo("예기치 못한 오류 (RuntimeException ← IllegalStateException ← IllegalArgumentException"
                        + " ← UnsupportedOperationException ← UncheckedIOException ← IOException)")
                .doesNotContain("secret");
    }

    // ── 릴리스 기준 시각 (BE-110, gitjoop-docs#342) ──────────

    /** 그날이 지난 뒤 관리 페이지로 {@code date}를 돌린다. */
    DailyRun runLate(LocalDate date, LocalDate actualDay) {
        DailyRun run = runOn(date);
        clock.set(actualDay, LocalTime.of(10, 0));
        return run;
    }

    @Test
    void 지난_날짜를_돌리면_그날보다_늦은_릴리스를_먼저_빼고_3개를_고르며_뺀_릴리스는_다음_수집에_들어온다() {
        gitHub.repo("octo/cat")
                .releases
                .addAll(List.of(
                        release("v9", "2026-11-27T03:00:00Z"),
                        release("v8", "2026-11-20T03:00:00Z"),
                        release("v7", "2026-11-10T03:00:00Z"),
                        release("v6", "2026-10-01T03:00:00Z")));
        DailyRun late = runLate(DAY1, LocalDate.of(2026, 11, 29));
        Introduction first = intro(late, "octo/cat", IntroVolume.FULL);

        step.run(late.getId());

        assertThat(passedTags("octo/cat", late)).containsExactly("v8", "v7", "v6");
        assertThat(releases.findAll()).extracting(Release::getTag).containsExactlyInAnyOrder("v8", "v7", "v6");
        assertThat(reload(first).getNewReleaseTag()).isNull();
        assertThat(snapshot("octo/cat", late).getFetchedAt()).as("실제 시각 그대로").isEqualTo(clock.instant());
        assertThat(snapshot("octo/cat", late).getLatestReleaseTag()).isEqualTo("v9");

        DailyRun next = runOn(LocalDate.of(2026, 11, 30));
        Introduction second = intro(next, "octo/cat", IntroVolume.LINE);
        step.run(next.getId());

        assertThat(passedTags("octo/cat", next)).containsExactly("v9");
        assertThat(reload(second).getNewReleaseTag()).isEqualTo("v9");
    }

    @Test
    void 지난_날짜의_새_릴리스_태그도_그날_마지막_초까지만_본다() {
        DailyRun day1 = runOn(DAY1);
        intro(day1, "octo/cat", IntroVolume.FULL);
        step.run(day1.getId());
        gitHub.repo("octo/cat")
                .releases
                .addAll(List.of(
                        release("next-day", "2026-11-25T15:00:00Z"), // 11/26 00:00:00 KST
                        release("last-second", "2026-11-25T14:59:59Z"))); // 11/25 23:59:59 KST
        DailyRun late = runLate(DAY2, LocalDate.of(2026, 11, 29));
        Introduction intro = intro(late, "octo/cat", IntroVolume.LINE);

        step.run(late.getId());

        assertThat(passedTags("octo/cat", late)).containsExactly("last-second");
        assertThat(reload(intro).getNewReleaseTag()).isEqualTo("last-second");
    }

    /** 정기 배치는 그날 안에 돌아 기준 시각이 {@code fetched_at} 그대로다. 수집 뒤 나온 그날 릴리스는 다음 날 새 릴리스다. */
    @Test
    void 그날_안에_돌면_릴리스_기준_시각은_수집_시각_그대로다() {
        Instant sixAm = DAY1.atTime(6, 0).atZone(KST).toInstant();
        Instant lastSecond = DAY1.atTime(23, 59, 59).atZone(KST).toInstant();
        assertThat(DetailHistory.releaseCutoff(sixAm, DAY1)).isEqualTo(sixAm);
        assertThat(DetailHistory.releaseCutoff(lastSecond, DAY1)).isEqualTo(lastSecond);
        assertThat(DetailHistory.releaseCutoff(lastSecond.plusSeconds(1), DAY1)).isEqualTo(lastSecond);

        gitHub.repo("octo/cat").releases.add(release("v1", sixAm.toString()));
        DailyRun day1 = runOn(DAY1);
        intro(day1, "octo/cat", IntroVolume.FULL);
        step.run(day1.getId());
        assertThat(passedTags("octo/cat", day1)).containsExactly("v1");

        gitHub.repo("octo/cat")
                .releases
                .add(0, release("v2", sixAm.plusSeconds(1).toString()));
        DailyRun day2 = runOn(DAY2);
        Introduction intro = intro(day2, "octo/cat", IntroVolume.LINE);
        step.run(day2.getId());

        assertThat(passedTags("octo/cat", day1)).containsExactly("v1");
        assertThat(passedTags("octo/cat", day2)).containsExactly("v2");
        assertThat(reload(intro).getNewReleaseTag()).isEqualTo("v2");
    }

    // ── 레포 문서 (BE-121) ───────────────────────────────────

    List<String> savedDocuments(String fullName, DailyRun run) {
        return jdbc.queryForList(
                "select position || ' ' || kind || ' ' || path from repo_detail_document where snapshot_id = ?"
                        + " order by position",
                String.class,
                snapshot(fullName, run).getId());
    }

    @Test
    void 전체_소개_레포는_레포_문서_5개를_받은_순서대로_원문_전체로_저장한다() {
        FakeGitHubClient.RepoState cat = gitHub.repo("octo/cat");
        for (String folder : List.of("docs/", "docs/a/", "docs/b/")) {
            for (String name : List.of("examples", "guide", "faq", "pricing", "security")) {
                cat.docs.put(folder + name + ".md", "글");
            }
        }
        String longText = "가나다라마".repeat(4_000) + " 끝";
        cat.docs.put("docs/security.md", longText);
        DailyRun run = runOn(DAY1);
        Introduction intro = intro(run, "octo/cat", IntroVolume.FULL);

        step.run(run.getId());

        assertThat(savedDocuments("octo/cat", run))
                .containsExactly(
                        "1 SECURITY docs/security.md",
                        "2 COST docs/pricing.md",
                        "3 FAQ docs/faq.md",
                        "4 START docs/guide.md",
                        "5 EXAMPLE docs/examples.md");
        assertThat(jdbc.queryForObject("select content from repo_detail_document where position = 1", String.class))
                .isEqualTo(longText);
        assertUntouched(intro);

        gitHub.docCalls.clear();
        step.run(run.getId());
        assertThat(gitHub.docCalls).as("다시 실행해도 다시 받지 않음").isEmpty();
    }

    @Test
    void 다시_돌아온_소개와_계속_있는_레포에는_파일_목록_요청이_없다() {
        DailyRun run = runOn(DAY1);
        for (String fullName : List.of("octo/back", "octo/stay", "octo/full")) {
            gitHub.repo(fullName).docs.put("docs/security.md", "글");
        }
        intro(run, "octo/back", IntroVolume.RETURN);
        intro(run, "octo/stay", IntroVolume.LINE);
        intro(run, "octo/full", IntroVolume.FULL);

        step.run(run.getId());

        assertThat(gitHub.docCalls).containsExactly("files octo/full", "docs/security.md octo/full");
        assertThat(savedDocuments("octo/back", run)).isEmpty();
        assertThat(savedDocuments("octo/stay", run)).isEmpty();
        assertThat(savedDocuments("octo/full", run)).hasSize(1);
    }

    @Test
    void 지금_분량이_짧은_소개로_바뀐_행도_계획_분량이_전체_소개면_문서를_받는다() {
        gitHub.repo("octo/cat").docs.put("docs/security.md", "글");
        DailyRun run = runOn(DAY1);
        Introduction intro = intro(
                run,
                "octo/cat",
                IntroVolume.FULL,
                i -> i.downgradeToShort(ShortReason.AI_FAILED, AnalysisStatus.FAILED, clock.instant()));
        assertThat(reload(intro).getPlannedVolume()).isEqualTo(IntroVolume.FULL);
        assertThat(reload(intro).getVolume()).isEqualTo(IntroVolume.SHORT);

        step.run(run.getId());

        assertThat(savedDocuments("octo/cat", run)).containsExactly("1 SECURITY docs/security.md");
    }

    @Test
    void 파일_목록이나_문서_받기에_실패해도_상세_수집은_성공이고_분량이_그대로다() {
        DailyRun run = runOn(DAY1);
        Introduction list = introAt(run, "octo/list", 1);
        Introduction third = introAt(run, "octo/third", 2);
        Introduction broken = introAt(run, "octo/broken", 3);
        Introduction next = introAt(run, "octo/next", 4);
        for (String fullName : List.of("octo/list", "octo/third", "octo/broken", "octo/next")) {
            for (String name : List.of("security", "pricing", "faq", "guide")) {
                gitHub.repo(fullName).docs.put("docs/" + name + ".md", "글");
            }
        }
        gitHub.repo("octo/list").onDocCall = what -> {
            throw new GitHubClientException("403");
        };
        gitHub.repo("octo/third").onDocCall = what -> {
            if (what.equals("docs/faq.md")) {
                throw new GitHubClientException("503");
            }
        };
        gitHub.repo("octo/broken").onDocCall = what -> {
            throw new IllegalStateException("예기치 못한 모양");
        };
        gitHub.repo("octo/next").docs.put("docs/security.md", null);

        step.run(run.getId());

        assertThat(savedDocuments("octo/list", run)).isEmpty();
        assertThat(savedDocuments("octo/third", run))
                .containsExactly("1 SECURITY docs/security.md", "2 COST docs/pricing.md");
        assertThat(savedDocuments("octo/broken", run)).isEmpty();
        assertThat(savedDocuments("octo/next", run))
                .containsExactly("1 COST docs/pricing.md", "2 FAQ docs/faq.md", "3 START docs/guide.md");
        for (Introduction intro : List.of(list, third, broken, next)) {
            assertUntouched(intro);
        }
        for (String fullName : List.of("octo/list", "octo/third", "octo/broken", "octo/next")) {
            assertThat(snapshot(fullName, run).isSuccess()).isTrue();
        }
    }

    @Test
    void README가_없어_상세_수집이_실패한_레포에는_문서를_요청하지_않는다() {
        gitHub.repo("octo/cat").readme = null;
        DailyRun run = runOn(DAY1);
        intro(run, "octo/cat", IntroVolume.FULL);

        step.run(run.getId());

        assertThat(snapshot("octo/cat", run).isSuccess()).isFalse();
        assertThat(gitHub.docCalls).isEmpty();
    }

    @Test
    void 문서를_받다_인터럽트되면_중단하고_다시_부르면_문서까지_받는다() {
        DailyRun run = runOn(DAY1);
        Introduction intro = introAt(run, "octo/cat", 1);
        FakeGitHubClient.RepoState cat = gitHub.repo("octo/cat");
        cat.docs.put("docs/security.md", "글");
        cat.docs.put("docs/faq.md", "글");
        cat.onDocCall = what -> {
            if (what.equals("docs/faq.md")) {
                Thread.currentThread().interrupt();
                throw new GitHubClientException("Request was interrupted");
            }
        };

        assertThatThrownBy(() -> step.run(run.getId())).isInstanceOf(CancellationException.class);
        assertThat(Thread.interrupted()).isTrue();
        assertThat(hasSnapshot("octo/cat", run)).isFalse();
        assertUntouched(intro);

        cat.onDocCall = what -> {};
        step.run(run.getId());
        assertThat(savedDocuments("octo/cat", run)).hasSize(2);
        assertUntouched(intro);
    }
}
