package com.gitjoop.batch.repoinfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertTimeout;

import com.gitjoop.batch.schedule.RepoInfoScheduler;
import com.gitjoop.batch.support.Pauser;
import com.gitjoop.core.config.CoreConfiguration;
import com.gitjoop.core.intro.EntryKind;
import com.gitjoop.core.intro.IntroVolume;
import com.gitjoop.core.intro.Introduction;
import com.gitjoop.core.intro.IntroductionRepository;
import com.gitjoop.core.port.AlertType;
import com.gitjoop.core.port.OperatorAlertPort;
import com.gitjoop.core.repo.Repo;
import com.gitjoop.core.repo.RepoInfo;
import com.gitjoop.core.repo.RepoRepository;
import com.gitjoop.core.run.DailyRun;
import com.gitjoop.core.run.DailyRunRepository;
import com.gitjoop.core.run.DailyRunStatus;
import com.gitjoop.core.testsupport.DatabaseCleaner;
import com.gitjoop.core.testsupport.MutableClock;
import com.gitjoop.core.testsupport.PostgresContainerConfiguration;
import com.gitjoop.core.testsupport.TestGitjoopProperties;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.IntStream;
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

/**
 * BE-067 수용 기준: 03:30 레포 정보 갱신(02-architecture.md §2.7 ①). 실제 postgres:18, 메모리 가짜 GraphQL 클라이언트, 바꿀 수 있는
 * Clock, 실제로 기다리지 않는 대기 도구로 확인한다. 03:30 작업은 직접 부른다.
 */
@SpringBootTest(
        classes = RepoInfoRefresherTest.App.class,
        properties = {
            TestGitjoopProperties.PUBLIC_BASE_URL,
            TestGitjoopProperties.OPERATOR_ADDRESS,
            TestGitjoopProperties.FROM_ADDRESS
        })
@Import(PostgresContainerConfiguration.class)
class RepoInfoRefresherTest {

    static final LocalDate SENT_DAY = LocalDate.of(2026, 12, 1);
    static final LocalDate TODAY = LocalDate.of(2026, 12, 12);

    @SpringBootConfiguration
    @EnableAutoConfiguration
    @AutoConfigurationPackage(basePackages = "com.gitjoop.core")
    @Import({CoreConfiguration.class, RepoInfoRefresher.class, RepoImageFetcher.class})
    static class App {

        @Bean
        FakeRepoImageClient fakeRepoImageClient() {
            return new FakeRepoImageClient();
        }

        @Bean
        FakeRepoInfoClient fakeRepoInfoClient() {
            return new FakeRepoInfoClient();
        }

        @Bean
        RecordingAlerts recordingAlerts() {
            return new RecordingAlerts();
        }

        @Bean
        RecordingPauser recordingPauser() {
            return new RecordingPauser();
        }

        @Bean
        @Primary
        MutableClock testClock() {
            return new MutableClock(Instant.parse("2026-12-11T18:30:00Z"));
        }
    }

    record Alert(AlertType type, LocalDate date, String message) {}

    static class RecordingAlerts implements OperatorAlertPort {
        final List<Alert> sent = Collections.synchronizedList(new ArrayList<>());

        @Override
        public void sendAlert(AlertType type, LocalDate date, String message) {
            sent.add(new Alert(type, date, message));
        }

        @Override
        public void checkConnection() {}
    }

    static class RecordingPauser implements Pauser {
        final List<Duration> pauses = Collections.synchronizedList(new ArrayList<>());

        @Override
        public void pause(Duration duration) {
            pauses.add(duration);
        }

        @Override
        public long nanoTime() {
            return 0;
        }
    }

    @Autowired
    RepoInfoRefresher refresher;

    @Autowired
    FakeRepoInfoClient client;

    @Autowired
    RecordingAlerts alerts;

    @Autowired
    RecordingPauser pauser;

    @Autowired
    MutableClock clock;

    @Autowired
    RepoRepository repos;

    @Autowired
    DailyRunRepository runs;

    @Autowired
    IntroductionRepository introductions;

    @Autowired
    JdbcTemplate jdbc;

    DailyRun sentRun;

    @BeforeEach
    void setUp() {
        new DatabaseCleaner(jdbc).clean();
        client.reset();
        alerts.sent.clear();
        pauser.pauses.clear();
        clock.set(TODAY, LocalTime.of(3, 30));
        sentRun = runs.save(new DailyRun(SENT_DAY, DailyRunStatus.SENT, clock.instant()));
    }

    @AfterEach
    void clearInterrupt() {
        Thread.interrupted();
    }

    // ── 대상과 저장 ─────────────────────────────────────────

    @Test
    void 아카이브_레포만_대상이고_받은_값으로_정보_칸과_오늘_info_date를_덮어쓴다() {
        archived("octo/cat", true);
        DailyRun missed = runs.save(new DailyRun(SENT_DAY.plusDays(1), DailyRunStatus.SEND_MISSED, clock.instant()));
        Repo onlyMissed = repo("octo/missed", true);
        introductions.save(new Introduction(missed, onlyMissed, 1, IntroVolume.FULL, clock.instant()));
        repo("octo/never", true);

        Optional<RepoInfoRefresher.Summary> summary = refresher.refresh();

        assertThat(summary).contains(new RepoInfoRefresher.Summary(1, 1, 0, 0));
        assertThat(client.calls).containsExactly(List.of("ids", "octo/cat"));
        Repo cat = reload("octo/cat");
        RepoInfo expected = client.infoOf("octo/cat");
        assertThat(cat.getStars()).isEqualTo(expected.stars());
        assertThat(cat.getLicenseSpdx()).isEqualTo("MIT");
        assertThat(cat.getLicenseName()).isEqualTo("MIT License");
        assertThat(cat.getTopics()).containsExactly("topic-octo/cat");
        assertThat(cat.getLanguage()).isEqualTo("Go");
        assertThat(cat.getGithubDescription()).isEqualTo("about octo/cat");
        assertThat(cat.getInfoDate()).isEqualTo(TODAY);
        assertThat(cat.getInfoFailStreak()).isZero();
        assertThat(cat.getFullName()).isEqualTo("octo/cat");
        for (String other : List.of("octo/missed", "octo/never")) {
            assertThat(reload(other).getInfoDate()).isNull();
            assertThat(reload(other).getStars()).isNull();
        }
        assertThat(alerts.sent).isEmpty();
    }

    /** BE-096: 공개된 날 계속 있는 레포(STAYING) 행만 있는 레포는 아카이브 레포가 아니라 정보를 받지 않는다(02 §2.7). */
    @Test
    void 계속_있는_레포_행만_있는_레포는_정보를_받지_않는다() {
        archived("octo/cat", true);
        Repo staying = repo("octo/staying", true);
        Introduction stay = new Introduction(sentRun, staying, 2, IntroVolume.LINE, clock.instant());
        stay.recordEntry(EntryKind.STAYING, SENT_DAY.minusDays(3), null, null);
        introductions.save(stay);

        Optional<RepoInfoRefresher.Summary> summary = refresher.refresh();

        assertThat(summary).contains(new RepoInfoRefresher.Summary(1, 1, 0, 0));
        assertThat(client.calls).containsExactly(List.of("ids", "octo/cat"));
        assertThat(reload("octo/staying").getInfoDate()).isNull();
    }

    @Test
    void 다시_받으면_이전_값을_덮어쓴다() {
        archived("octo/cat", true);
        refresher.refresh();
        client.stars = 999;
        clock.set(TODAY.plusDays(1), LocalTime.of(3, 30));

        refresher.refresh();

        assertThat(reload("octo/cat").getStars()).isEqualTo(999);
        assertThat(reload("octo/cat").getInfoDate()).isEqualTo(TODAY.plusDays(1));
    }

    @Test
    void node_id가_없는_레포는_owner_name으로_받고_응답의_id로_node_id를_채운다() {
        archived("octo/withid", true);
        archived("octo/noid", false);

        refresher.refresh();

        assertThat(client.calls).containsExactly(List.of("ids", "octo/withid"), List.of("names", "octo/noid"));
        Repo noId = reload("octo/noid");
        assertThat(noId.getGithubNodeId()).isEqualTo(FakeRepoInfoClient.nodeIdOf("octo/noid"));
        assertThat(noId.getInfoDate()).isEqualTo(TODAY);
        assertThat(noId.getFullName()).isEqualTo("octo/noid");
    }

    /** BE-074: 저장된 id가 응답 id와 다르면(옛 형식) 응답 id로 바꾸고, 같으면 그대로 둔다. 이름은 바꾸지 않는다. */
    @Test
    void 저장된_node_id가_응답_id와_다르면_응답_id로_바꾸고_같으면_그대로_둔다() {
        String legacy = "MDEwOlJlcG9zaXRvcnkxMjM0NQ==";
        Repo old = repo("octo/old", false);
        old.setGithubNodeId(legacy);
        repos.save(old);
        introductions.save(new Introduction(sentRun, old, 1, IntroVolume.FULL, clock.instant()));
        client.legacyIds.put(legacy, "octo/old");
        archived("octo/same", true);

        assertThat(refresher.refresh()).contains(new RepoInfoRefresher.Summary(2, 2, 0, 0));

        assertThat(client.calls).containsExactly(List.of("ids", "octo/old", "octo/same"));
        assertThat(reload("octo/old").getGithubNodeId()).isEqualTo(FakeRepoInfoClient.nodeIdOf("octo/old"));
        assertThat(reload("octo/old").getFullName()).isEqualTo("octo/old");
        assertThat(reload("octo/same").getGithubNodeId()).isEqualTo(FakeRepoInfoClient.nodeIdOf("octo/same"));
    }

    /** BE-074: 응답에 없는(null) 레포는 저장된 id를 그대로 둔다. */
    @Test
    void 응답이_null인_레포는_저장된_node_id를_그대로_둔다() {
        String legacy = "MDEwOlJlcG9zaXRvcnk5OTk=";
        Repo gone = repo("octo/gone", false);
        gone.setGithubNodeId(legacy);
        repos.save(gone);
        introductions.save(new Introduction(sentRun, gone, 1, IntroVolume.FULL, clock.instant()));
        client.legacyIds.put(legacy, "octo/gone");
        client.missing.add("octo/gone");

        refresher.refresh();

        assertThat(reload("octo/gone").getGithubNodeId()).isEqualTo(legacy);
    }

    // ── 묶음 ──────────────────────────────────────────────

    @Test
    void 대상이_50개를_넘으면_50개씩_나눠_부르고_두_번_모두_실패한_묶음만_그대로_둔다() {
        List<String> names = IntStream.rangeClosed(1, 120)
                .mapToObj(i -> String.format("octo/r%03d", i))
                .toList();
        names.forEach(n -> archived(n, true));
        Repo before = reload("octo/r060");
        jdbc.update("update repository set stars = 5, info_date = ? where full_name = 'octo/r060'", SENT_DAY);
        client.failingCalls.addAll(List.of(2, 3));

        Optional<RepoInfoRefresher.Summary> summary = refresher.refresh();

        assertThat(client.calls).extracting(List::size).containsExactly(51, 51, 51, 21);
        assertThat(client.calls.get(1)).isEqualTo(client.calls.get(2));
        assertThat(pauser.pauses).containsExactly(Duration.ofSeconds(30));
        assertThat(summary).contains(new RepoInfoRefresher.Summary(120, 70, 0, 50));
        assertThat(reload("octo/r001").getInfoDate()).isEqualTo(TODAY);
        assertThat(reload("octo/r120").getInfoDate()).isEqualTo(TODAY);
        assertThat(reload("octo/r051").getInfoDate()).isNull();
        Repo failed = reload("octo/r060");
        assertThat(failed.getStars()).isEqualTo(5);
        assertThat(failed.getInfoDate()).isEqualTo(SENT_DAY);
        assertThat(failed.getInfoFailStreak()).isEqualTo(before.getInfoFailStreak());
        assertThat(alerts.sent).as("일부만 실패한 날은 알림이 없다").isEmpty();
    }

    @Test
    void 묶음이_한_번_실패하고_30초_뒤_다시_보내_받으면_저장한다() {
        archived("octo/cat", true);
        client.failingCalls.add(1);

        assertThat(refresher.refresh()).contains(new RepoInfoRefresher.Summary(1, 1, 0, 0));

        assertThat(client.calls).hasSize(2);
        assertThat(pauser.pauses).containsExactly(Duration.ofSeconds(30));
        assertThat(reload("octo/cat").getInfoDate()).isEqualTo(TODAY);
    }

    // ── null 응답 ──────────────────────────────────────────

    @Test
    void 응답이_null인_레포는_info_fail_streak만_1_늘고_다음_성공_때_0이_된다() {
        archived("octo/cat", true);
        archived("octo/gone", true);
        refresher.refresh();
        client.missing.add("octo/gone");
        clock.set(TODAY.plusDays(1), LocalTime.of(3, 30));
        client.stars = 1;

        refresher.refresh();
        refresher.refresh();

        Repo gone = reload("octo/gone");
        assertThat(gone.getInfoFailStreak()).isEqualTo(2);
        assertThat(gone.getStars()).isEqualTo(777);
        assertThat(gone.getInfoDate()).isEqualTo(TODAY);
        assertThat(alerts.sent).isEmpty();

        client.missing.clear();
        refresher.refresh();

        assertThat(reload("octo/gone").getInfoFailStreak()).isZero();
        assertThat(reload("octo/gone").getInfoDate()).isEqualTo(TODAY.plusDays(1));
    }

    // ── 알림 ──────────────────────────────────────────────

    @Test
    void 대상이_있는데_하나도_받지_못하면_REPO_INFO_FAILED를_1번_보낸다() {
        archived("octo/cat", true);
        archived("octo/dog", false);
        client.failAll = true;

        refresher.refresh();

        assertThat(alerts.sent)
                .containsExactly(new Alert(
                        AlertType.REPO_INFO_FAILED,
                        TODAY,
                        "저장소 정보를 하나도 받지 못했습니다. 대상 2개. 첫 실패 이유: 묶음 요청 실패 (RepoInfoClientException)"));
        assertThat(AlertType.REPO_INFO_FAILED.label()).isEqualTo("저장소 정보 갱신 실패");
    }

    @Test
    void 모든_레포가_null이어도_알림을_보낸다() {
        archived("octo/gone", true);
        client.missing.add("octo/gone");

        refresher.refresh();

        assertThat(alerts.sent).singleElement().satisfies(a -> {
            assertThat(a.type()).isEqualTo(AlertType.REPO_INFO_FAILED);
            assertThat(a.message())
                    .isEqualTo("저장소 정보를 하나도 받지 못했습니다. 대상 1개. 첫 실패 이유:" + " 응답에 저장소 없음(삭제·비공개·접근 불가) octo/gone");
        });
    }

    @Test
    void 대상이_없으면_부르지도_알리지도_않는다() {
        assertThat(refresher.refresh()).contains(new RepoInfoRefresher.Summary(0, 0, 0, 0));

        assertThat(client.calls).isEmpty();
        assertThat(alerts.sent).isEmpty();
    }

    // ── 잠금·중단 ───────────────────────────────────────────

    @Test
    void 같은_작업을_두_번_동시에_부르면_하나만_돈다() throws Exception {
        archived("octo/cat", true);
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        client.onCall = () -> {
            entered.countDown();
            try {
                release.await(10, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        };
        CompletableFuture<Optional<RepoInfoRefresher.Summary>> first =
                CompletableFuture.supplyAsync(refresher::refresh);
        assertThat(entered.await(10, TimeUnit.SECONDS)).isTrue();

        assertThat(refresher.isRunning()).isTrue();
        assertThat(refresher.refresh()).as("두 번째 호출은 돌지 않는다").isEmpty();
        assertThat(refresher.startIn(Runnable::run)).isFalse();

        release.countDown();
        assertThat(first.get(10, TimeUnit.SECONDS)).isPresent();
        assertThat(client.calls).hasSize(1);
        assertThat(refresher.isRunning()).isFalse();
    }

    @Test
    void 인터럽트되면_받은_묶음도_저장하지_않고_끝낸다() {
        archived("octo/cat", true);
        client.onCall = () -> Thread.currentThread().interrupt();

        assertThatThrownBy(() -> refresher.refresh()).isInstanceOf(CancellationException.class);

        Thread.interrupted();
        assertThat(reload("octo/cat").getInfoDate()).isNull();
        assertThat(refresher.isRunning()).isFalse();
        assertThat(alerts.sent).isEmpty();
    }

    /** BE-116: 03:30 작업이 도는 중에 빈이 닫히면 바로 인터럽트한다. 이미 커밋한 묶음은 남고 알리지 않는다(02 §2.7 "앱 종료"). */
    @Test
    void 갱신_중에_빈을_닫으면_바로_인터럽트되고_커밋한_묶음은_남으며_알림이_없다() throws Exception {
        archived("octo/withid", true);
        archived("octo/noid", false);
        CountDownLatch secondChunk = new CountDownLatch(1);
        AtomicBoolean interrupted = new AtomicBoolean();
        client.onCall = () -> {
            if (client.calls.size() < 2) {
                return;
            }
            secondChunk.countDown();
            try {
                new CountDownLatch(1).await();
            } catch (InterruptedException e) {
                interrupted.set(true);
                Thread.currentThread().interrupt();
            }
        };
        RepoInfoScheduler scheduler = new RepoInfoScheduler(refresher);

        scheduler.refresh();
        assertThat(secondChunk.await(30, TimeUnit.SECONDS)).isTrue();
        assertTimeout(Duration.ofSeconds(10), scheduler::destroy, "30초를 기다리지 않고 바로 인터럽트한다");

        assertThat(interrupted).isTrue();
        assertThat(refresher.isRunning()).isFalse();
        assertThat(reload("octo/withid").getInfoDate()).isEqualTo(TODAY);
        assertThat(reload("octo/noid").getInfoDate()).isNull();
        assertThat(alerts.sent).isEmpty();
    }

    // ── 도우미 ──────────────────────────────────────────────

    // ── 첫 정보 받기 (BE-069, §2.7 ② 1) ─────────────────────────

    @Test
    void 첫_정보_받기는_info_date가_빈_아카이브_레포만_받고_모두_못_받아도_알림이_없다() {
        archived("octo/known", true);
        archived("octo/new", true);
        jdbc.update("update repository set info_date = ? where full_name = 'octo/known'", SENT_DAY);

        Optional<RepoInfoRefresher.Summary> summary = refresher.refreshUnfetched();

        assertThat(summary).contains(new RepoInfoRefresher.Summary(1, 1, 0, 0));
        assertThat(client.calls).containsExactly(List.of("ids", "octo/new"));
        assertThat(reload("octo/new").getInfoDate()).isEqualTo(TODAY);
        assertThat(reload("octo/known").getInfoDate()).isEqualTo(SENT_DAY);

        archived("octo/newer", true);
        client.failAll = true;

        assertThat(refresher.refreshUnfetched()).contains(new RepoInfoRefresher.Summary(1, 0, 0, 1));
        assertThat(alerts.sent).isEmpty();
    }

    Repo repo(String fullName, boolean withNodeId) {
        String[] parts = fullName.split("/", -1);
        Repo repo = new Repo(parts[0], parts[1], SENT_DAY, clock.instant());
        if (withNodeId) {
            repo.setGithubNodeId(FakeRepoInfoClient.nodeIdOf(fullName));
        }
        return repos.save(repo);
    }

    void archived(String fullName, boolean withNodeId) {
        Repo repo = repo(fullName, withNodeId);
        introductions.save(new Introduction(sentRun, repo, 1, IntroVolume.FULL, clock.instant()));
    }

    Repo reload(String fullName) {
        return repos.findByFullName(fullName).orElseThrow();
    }
}
