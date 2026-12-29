package com.gitjoop.core.archive;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.core.digest.DigestAssembler;
import com.gitjoop.core.digest.DigestLoader;
import com.gitjoop.core.digest.DigestService;
import com.gitjoop.core.format.DisplayText;
import com.gitjoop.core.intro.EntryKind;
import com.gitjoop.core.intro.IntroVolume;
import com.gitjoop.core.intro.Introduction;
import com.gitjoop.core.repo.Release;
import com.gitjoop.core.repo.Repo;
import com.gitjoop.core.repoimage.RepoImageQuery;
import com.gitjoop.core.run.DailyRun;
import com.gitjoop.core.run.DailyRunStatus;
import com.gitjoop.core.testsupport.IntroductionBuilder;
import com.gitjoop.core.testsupport.PostgresContainerConfiguration;
import com.gitjoop.core.trending.TrendingEntry;
import com.gitjoop.core.trending.TrendingPeriod;
import com.gitjoop.core.trending.TrendingSnapshot;
import com.gitjoop.core.view.ArchiveItemView;
import com.gitjoop.core.view.ArchiveListView;
import com.gitjoop.core.view.DigestView;
import com.gitjoop.core.view.SiteView;
import com.gitjoop.core.view.StayLineView;
import jakarta.persistence.EntityManager;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.regex.Pattern;
import org.hibernate.SessionFactory;
import org.hibernate.resource.jdbc.spi.StatementInspector;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;

/**
 * BE-026 수용 기준.
 * <ul>
 *   <li>공개된 날 30일치에서 W8 목록 결과(날짜, headline, 레포 수, 링크)가 바뀌기 전 방식(날마다 digest 조립)과 같다.</li>
 *   <li>W8 목록 1번의 SQL 문 수가 공개된 날 수와 상관없이 3개 이하다(Hibernate 통계).</li>
 *   <li>digest 조립 중 {@code release.body}를 읽지 않는다(실행 SQL에 {@code body} 칸이 없음).</li>
 * </ul>
 */
@DataJpaTest(
        properties = {
            "spring.jpa.properties.hibernate.generate_statistics=true",
            "spring.jpa.properties.hibernate.session_factory.statement_inspector="
                    + "com.gitjoop.core.archive.ArchiveQueryCostTest$SqlRecorder"
        })
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({
    PostgresContainerConfiguration.class,
    ArchiveQueryCostTest.Beans.class,
    DigestLoader.class,
    DigestAssembler.class,
    DigestService.class,
    RepoImageQuery.class,
    RepoPageQuery.class,
    HomePreviewQuery.class,
    ArchiveQueryService.class
})
class ArchiveQueryCostTest {

    private static final ZoneId KST = ZoneId.of("Asia/Seoul");
    private static final Instant NOW = Instant.parse("2026-12-01T00:00:00Z");
    private static final LocalDate FIRST_DAY = LocalDate.of(2026, 10, 1);
    private static final Pattern BODY_COLUMN = Pattern.compile("\\bbody\\b");

    /** 실행되는 SQL을 모은다. Hibernate가 이름으로 만들어 쓰므로 static 큐에 담는다. */
    public static class SqlRecorder implements StatementInspector {
        static final Queue<String> SQL = new ConcurrentLinkedQueue<>();

        @Override
        public String inspect(String sql) {
            SQL.add(sql);
            return sql;
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class Beans {
        @Bean
        SiteView siteView() {
            return new SiteView("깃줍", "https://gitjoop.test", null, "Resend, Inc.");
        }

        @Bean
        Clock clock() {
            return Clock.fixed(NOW, KST);
        }
    }

    @Autowired
    EntityManager em;

    @Autowired
    ArchiveQueryService service;

    @Autowired
    DigestService digests;

    private final List<Repo> repos = new ArrayList<>();
    private int nextDay;

    @BeforeEach
    void setUp() {
        nextDay = 0;
        repos.clear();
        for (int n = 0; n < 12; n++) {
            Repo repo = new Repo("o", "r" + n, FIRST_DAY, NOW);
            repo.setGithubCreatedAt(Instant.parse("2024-01-01T00:00:00Z"));
            em.persist(repo);
            repos.add(repo);
        }
    }

    /** 공개된 날(SENT) {@code days}개와 공개되지 않는 날 몇 개를 여러 모양으로 만든다. */
    private void publicDays(int days) {
        for (int n = 0; n < days; n++) {
            LocalDate date = FIRST_DAY.plusDays(nextDay++);
            DailyRun run = new DailyRun(date, DailyRunStatus.SENT, NOW);
            run.setPreview(n % 7 == 0);
            // daily_run 저장값은 일부러 다르게 넣어 둔다: W8은 이것을 읽지 않는다(#23).
            run.setSubject("저장된 제목 " + n);
            run.setPreheader("저장된 미리보기 " + n);
            em.persist(run);
            TrendingSnapshot snapshot = new TrendingSnapshot(run, TrendingPeriod.DAILY, true, 25, NOW);
            em.persist(snapshot);

            int shape = n % 6;
            if (shape == 5) {
                // 소개 행도 Trending 값도 없는 날(비정상): headline 없음, 레포 0개
                continue;
            }
            int count = 1 + (n % 10);
            for (int rank = 1; rank <= count; rank++) {
                Repo repo = repos.get((n + rank) % repos.size());
                em.persist(new TrendingEntry(snapshot, repo, rank, "desc", "Java", 1000 + rank, 10 * rank));
                if (shape == 4 && rank == 1) {
                    // Trending 1위가 실리지 않은 날(비정상)
                    continue;
                }
                IntroVolume volume = switch (shape) {
                    case 1 -> IntroVolume.SHORT; // 1위 짧은 소개: hook이 있어도 쓰지 않음
                    default -> rank % 2 == 1 ? IntroVolume.FULL : IntroVolume.SHORT;
                };
                IntroductionBuilder i = IntroductionBuilder.introduction(run, repo, rank, volume, NOW)
                        .hook(shape == 2 && rank == 1 ? "  " : repo.getName() + " hook " + date);
                if (shape == 3 && rank == 1) {
                    // final_volume 없이 현재 분량만
                    i.finalVolume(null);
                } else {
                    i.with(x -> x.fixFinalVolume(NOW));
                }
                if ((shape == 0 && n % 12 == 0) || rank % 3 == 0) {
                    i.with(x -> x.recordEntry(EntryKind.STAYING, date.minusDays(1), null, null));
                } else if (rank % 4 == 0) {
                    i.with(x -> x.recordEntry(EntryKind.RETURNED, date, 2, date.minusDays(10)));
                }
                i.save(em);
            }
        }
        // 공개되지 않는 날: 목록에 나오지 않음
        for (DailyRunStatus status :
                List.of(DailyRunStatus.SEND_MISSED, DailyRunStatus.ANALYZING, DailyRunStatus.COLLECT_FAILED)) {
            DailyRun run = new DailyRun(FIRST_DAY.plusDays(nextDay++), status, NOW);
            em.persist(run);
            em.persist(new Introduction(run, repos.getFirst(), 1, IntroVolume.FULL, NOW));
        }
        em.flush();
        em.clear();
    }

    /** 바뀌기 전 방식: 공개된 날마다 digest 전체를 조립해 목록 한 줄을 만든다. */
    private List<ArchiveItemView> legacyArchive() {
        List<DailyRun> runs = em.createQuery(
                        "select r from DailyRun r where r.status = :status order by r.runDate desc", DailyRun.class)
                .setParameter("status", DailyRunStatus.SENT)
                .getResultList();
        LocalDate latest = runs.getFirst().getRunDate();
        return runs.stream()
                .map(digests::build)
                .map(d -> new ArchiveItemView(
                        d.date(),
                        d.dateLabel(),
                        "/archive/" + d.date(),
                        DisplayText.dayOfMonthLabel(d.date()),
                        DisplayText.weekdayLabel(d.date()),
                        d.date().equals(latest),
                        d.preheader(),
                        DisplayText.archiveCountLabel(d.newCount()),
                        d.newCount() > 0))
                .toList();
    }

    private Statistics statistics() {
        Statistics stats =
                em.getEntityManagerFactory().unwrap(SessionFactory.class).getStatistics();
        stats.clear();
        return stats;
    }

    private static List<ArchiveItemView> days(ArchiveListView archive) {
        return archive.months().stream()
                .flatMap(month -> month.items().stream())
                .toList();
    }

    @Test
    void 공개된_날_30일치_목록이_날마다_digest를_조립한_결과와_같다() {
        publicDays(30);

        List<ArchiveItemView> expected = legacyArchive();
        em.clear();
        List<ArchiveItemView> actual = days(service.archive(null));

        assertThat(expected).hasSize(30);
        assertThat(actual).containsExactlyElementsOf(expected);
        // 여러 모양이 실제로 섞였는지
        assertThat(actual)
                .extracting(ArchiveItemView::headline)
                .anyMatch(h -> h == null)
                .anyMatch(h -> h != null && h.startsWith("오늘의 새 저장소: "))
                .anyMatch("오늘 탑10은 모두 계속 있던 저장소예요"::equals)
                .anyMatch(h -> h != null && h.contains(" hook "))
                .noneMatch(h -> h != null && h.startsWith("저장된"));
        assertThat(actual).extracting(ArchiveItemView::countLabel).contains("새 저장소 없음", "새 저장소 1개");
    }

    @Test
    void 목록_1번의_SQL_문_수는_공개된_날_수와_상관없이_3개_이하다() {
        publicDays(3);
        Statistics stats = statistics();
        assertThat(days(service.archive(null))).hasSize(3);
        long fewDays = stats.getPrepareStatementCount();

        publicDays(30);
        em.clear();
        stats = statistics();
        assertThat(days(service.archive(null))).hasSize(33);
        long manyDays = stats.getPrepareStatementCount();

        assertThat(fewDays).isLessThanOrEqualTo(3);
        assertThat(manyDays).isLessThanOrEqualTo(3).isEqualTo(fewDays);
    }

    @Test
    void 달로_묶은_목록은_날짜_조회_1개와_집계_조회_1개로_만든다() {
        publicDays(40);
        Statistics stats = statistics();

        assertThat(service.archive(null).months()).hasSize(2);

        assertThat(stats.getPrepareStatementCount()).isEqualTo(2);
    }

    /** BE-142 */
    @Test
    void 공개된_날이_100개여도_어느_달이든_조회는_2개고_집계는_1개다() {
        publicDays(100);

        for (String month : Arrays.asList(null, "2026-10", "2026-12", "2027-01", "2026-09", "abc")) {
            em.clear();
            Statistics stats = statistics();
            SqlRecorder.SQL.clear();

            assertThat(days(service.archive(month))).as("month=%s", month).isNotEmpty();

            assertThat(stats.getPrepareStatementCount()).as("month=%s", month).isEqualTo(2);
            assertThat(SqlRecorder.SQL)
                    .as("month=%s", month)
                    .hasSize(2)
                    .filteredOn(sql -> sql.contains("introduction"))
                    .singleElement()
                    .satisfies(sql -> assertThat(sql).contains("between"));
        }
    }

    @Test
    void digest_조립은_릴리스_본문을_읽지_않고_근거_문구의_발행일은_그대로다() {
        DailyRun run = new DailyRun(FIRST_DAY, DailyRunStatus.SENT, NOW);
        em.persist(run);
        TrendingSnapshot snapshot = new TrendingSnapshot(run, TrendingPeriod.DAILY, true, 25, NOW);
        em.persist(snapshot);
        Repo repo = repos.getFirst();
        em.persist(new TrendingEntry(snapshot, repo, 1, "desc", "Java", 100, 10));
        IntroductionBuilder.introduction(run, repo, 1, IntroVolume.FULL, NOW)
                .with(i -> i.fixFinalVolume(NOW))
                .hook("hook")
                .reason("새 릴리스가 나왔어요")
                .evidenceIds("[\"release:v2.0.0\",\"readme\"]")
                .save(em);
        em.persist(
                new Release(repo, "v2.0.0", "v2.0.0", "아주 긴 릴리스 본문", null, Instant.parse("2026-09-30T16:00:00Z"), NOW));
        em.persist(
                new Release(repo, "v1.0.0", "v1.0.0", "근거에 없는 릴리스", null, Instant.parse("2026-01-01T00:00:00Z"), NOW));
        em.flush();
        em.clear();

        SqlRecorder.SQL.clear();
        DigestView digest = digests.build(run);
        List<String> sql = List.copyOf(SqlRecorder.SQL);

        assertThat(digest.newRepos().getFirst().evidenceText()).isEqualTo("v2.0.0 릴리스 (10/1), README 업데이트");
        assertThat(sql).as("릴리스는 읽음").anyMatch(s -> s.toLowerCase(Locale.ROOT).contains("from release"));
        assertThat(sql)
                .as("body 칸 없음")
                .noneMatch(s -> BODY_COLUMN.matcher(s.toLowerCase(Locale.ROOT)).find());
    }

    @Test
    void 릴리스_근거가_없으면_릴리스를_조회하지_않는다() {
        DailyRun run = new DailyRun(FIRST_DAY, DailyRunStatus.SENT, NOW);
        em.persist(run);
        em.persist(new TrendingSnapshot(run, TrendingPeriod.DAILY, true, 25, NOW));
        IntroductionBuilder.introduction(run, repos.get(0), 1, IntroVolume.FULL, NOW)
                .reason("이유")
                .evidenceIds("[\"changelog\"]")
                .save(em);
        IntroductionBuilder.introduction(run, repos.get(1), 2, IntroVolume.FULL, NOW)
                .reason("이유")
                .evidenceIds("[\"readme\"]")
                .save(em);
        em.flush();
        em.clear();

        SqlRecorder.SQL.clear();
        DigestView digest = digests.build(run);

        assertThat(digest.newRepos())
                .extracting(c -> c.evidenceText())
                .containsExactly("CHANGELOG 업데이트", "README 업데이트");
        assertThat(SqlRecorder.SQL).noneMatch(s -> s.toLowerCase(Locale.ROOT).contains("from release"));
    }

    /** 앞선 공개일 {@code pastDays}개에 새로 들어온 뒤 마지막 날에는 모두 계속 있는 레포인 날. */
    private DailyRun stayingDay(int repoCount, int pastDays, IntroVolume pastVolume) {
        for (int n = 0; n < pastDays; n++) {
            DailyRun past = new DailyRun(FIRST_DAY.plusDays(nextDay++), DailyRunStatus.SENT, NOW);
            em.persist(past);
            for (int r = 0; r < repoCount; r++) {
                IntroductionBuilder.introduction(past, repos.get(r), r + 1, pastVolume, NOW)
                        .hook("hook " + n)
                        .save(em);
            }
        }
        DailyRun run = new DailyRun(FIRST_DAY.plusDays(nextDay++), DailyRunStatus.SENT, NOW);
        em.persist(run);
        for (int r = 0; r < repoCount; r++) {
            IntroductionBuilder.introduction(run, repos.get(r), r + 1, IntroVolume.LINE, NOW)
                    .with(i -> i.recordEntry(EntryKind.STAYING, run.getRunDate().minusDays(1), null, null))
                    .save(em);
        }
        em.flush();
        em.clear();
        return run;
    }

    private long digestStatements(DailyRun run, int repoCount) {
        em.clear();
        Statistics stats = statistics();
        assertThat(digests.build(run).stayRepos()).hasSize(repoCount);
        return stats.getPrepareStatementCount();
    }

    /** BE-118: 지난 소개 1번 + 제목이 정해지지 않은 레포가 있을 때만 레포 설명 1번. */
    @Test
    void 하루_digest의_조회_수는_레포_수와_지난_소개_수에_상관없이_일정하다() {
        long small = digestStatements(stayingDay(1, 1, IntroVolume.SHORT), 1);
        long large = digestStatements(stayingDay(10, 20, IntroVolume.SHORT), 10);
        long titled = digestStatements(stayingDay(10, 20, IntroVolume.FULL), 10);

        assertThat(small).as("소개 행, Trending 값, Trending 1위, 지난 소개, 레포 설명").isEqualTo(5);
        assertThat(large).isEqualTo(small);
        assertThat(titled).as("제목이 모두 있으면 레포 설명을 읽지 않음").isEqualTo(small - 1);
    }

    /** BE-153: 고친 값은 레포 설명과 한 조회로 읽는다. */
    @Test
    void 고친_레포가_몇_개든_하루_digest의_조회_수는_그대로다() {
        DailyRun run = stayingDay(10, 1, IntroVolume.SHORT);
        long plain = digestStatements(run, 10);
        describeAndCorrectAll();

        assertThat(digestStatements(run, 10)).isEqualTo(plain);
        assertThat(digests.build(run).stayRepos())
                .extracting(StayLineView::title)
                .containsOnly("고친 문장");
    }

    private void describeAndCorrectAll() {
        em.createNativeQuery("insert into repo_detail_snapshot (repo_id, run_id, success, fetched_at)"
                        + " select p.id, (select min(id) from daily_run), true, now() from repository p")
                .executeUpdate();
        em.createNativeQuery("insert into repo_description (repo_id, kind, description_date, summary, features,"
                        + " category, what, how, who, source_snapshot_id, is_current, created_at)"
                        + " select s.repo_id, 'NEW', current_date, 'AI 문장', '[]', 'DOCS', '[]',"
                        + " '{\"paragraphs\": []}', '[]', s.id, true, now() from repo_detail_snapshot s")
                .executeUpdate();
        em.createNativeQuery("insert into repo_correction (repo_id, summary, summary_date)"
                        + " select id, '고친 문장', current_date from repository")
                .executeUpdate();
    }

    /** BE-118: W1은 지난 소개 날짜와 레포 설명을 읽지 않는다. */
    @Test
    void W1의_조회_수는_그대로_4개다() {
        publicDays(30);
        Statistics stats = statistics();
        SqlRecorder.SQL.clear();

        assertThat(service.home()).isPresent();

        assertThat(stats.getPrepareStatementCount()).isEqualTo(4);
        assertThat(SqlRecorder.SQL).noneMatch(s -> s.contains("repo_description"));
    }
}
