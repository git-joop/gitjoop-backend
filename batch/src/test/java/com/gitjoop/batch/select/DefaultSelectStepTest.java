package com.gitjoop.batch.select;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.gitjoop.core.intro.AnalysisStatus;
import com.gitjoop.core.intro.EntryKind;
import com.gitjoop.core.intro.IntroVolume;
import com.gitjoop.core.intro.Introduction;
import com.gitjoop.core.intro.IntroductionRepository;
import com.gitjoop.core.repo.Repo;
import com.gitjoop.core.repo.RepoRepository;
import com.gitjoop.core.run.DailyRun;
import com.gitjoop.core.run.DailyRunRepository;
import com.gitjoop.core.run.DailyRunStatus;
import com.gitjoop.core.testsupport.DatabaseCleaner;
import com.gitjoop.core.testsupport.PostgresContainerConfiguration;
import com.gitjoop.core.trending.TrendingEntry;
import com.gitjoop.core.trending.TrendingEntryRepository;
import com.gitjoop.core.trending.TrendingPeriod;
import com.gitjoop.core.trending.TrendingSnapshot;
import com.gitjoop.core.trending.TrendingSnapshotRepository;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;

/** BE-003·BE-015 수용 기준을 실제 DB(postgres:18, Flyway)로 확인한다. */
@DataJpaTest(properties = "spring.jpa.properties.hibernate.generate_statistics=true")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({PostgresContainerConfiguration.class, DefaultSelectStep.class})
@TestPropertySource(properties = "spring.jpa.hibernate.ddl-auto=validate")
class DefaultSelectStepTest {

    static final Instant NOW = SelectTestApplication.NOW;
    static final LocalDate D1 = LocalDate.of(2026, 11, 26);
    static final LocalDate D2 = D1.plusDays(1);
    static final LocalDate D3 = D1.plusDays(2);
    static final LocalDate TODAY = D1.plusDays(3);

    @Autowired
    SelectStep step;

    @Autowired
    DailyRunRepository runs;

    @Autowired
    RepoRepository repos;

    @Autowired
    TrendingSnapshotRepository snapshots;

    @Autowired
    TrendingEntryRepository entries;

    @Autowired
    IntroductionRepository introductions;

    @Autowired
    EntityManager em;

    @Autowired
    JdbcTemplate jdbc;

    /** DB 컨테이너는 다른 테스트 컨텍스트와 함께 쓰므로(TE-009) 남은 행을 비운다. 테스트 트랜잭션과 함께 되돌려진다. */
    @BeforeEach
    void clean() {
        new DatabaseCleaner(jdbc).clean();
    }

    final Map<String, Repo> repoByName = new LinkedHashMap<>();
    /** 이 테스트에서 성공 수집한 날. {@link #collect}가 수집 단계처럼 {@code previous_success_run_date}를 채우는 데 쓴다. */
    final TreeSet<LocalDate> successDates = new TreeSet<>();

    @Test
    void 오늘_목록이_25개면_1위부터_10위까지_10개가_계속_있는_레포_한_줄이고_trending_entry는_25개다() {
        collect(D3, true, names("r", 25));
        DailyRun today = collect(TODAY, true, names("r", 25));

        assertThat(step.run(today.getId())).isEqualTo(SelectStep.Result.SELECTED);

        Map<String, Introduction> intros = introductionsOf(today);
        assertThat(intros).containsOnlyKeys(names("r", 10));
        assertThat(intros.values()).allSatisfy(i -> {
            assertThat(i.getPlannedVolume()).isEqualTo(IntroVolume.LINE);
            assertThat(i.getVolume()).isEqualTo(IntroVolume.LINE);
            assertThat(i.getAnalysisStatus()).isEqualTo(AnalysisStatus.NOT_REQUIRED);
            assertThat(i.getShortReason()).isNull();
            assertThat(i.isTop10()).isTrue();
        });
        assertThat(intros.values())
                .extracting(Introduction::getRank)
                .containsExactlyInAnyOrder(1, 2, 3, 4, 5, 6, 7, 8, 9, 10);
        // 11위 아래도 기록은 모두 남는다 (DEC-25 ②)
        TrendingSnapshot snapshot = snapshots.findByRun(today).orElseThrow();
        assertThat(entries.findBySnapshotOrderByRankAsc(snapshot)).hasSize(25);
    }

    @Test
    void 어제_전체_소개한_레포가_오늘도_탑10이면_계속_있는_레포_한_줄이다() {
        DailyRun yesterday = collect(D3, true, names("r", 12));
        step.run(yesterday.getId());
        em.flush();
        assertThat(introductionsOf(yesterday).get("r1").getPlannedVolume()).isEqualTo(IntroVolume.FULL);
        DailyRun today = collect(TODAY, true, names("r", 12));

        step.run(today.getId());

        Introduction r1 = introductionsOf(today).get("r1");
        assertThat(r1.getPlannedVolume()).isEqualTo(IntroVolume.LINE);
        assertThat(r1.getVolume()).isEqualTo(IntroVolume.LINE);
        assertThat(r1.getPreviousRank()).isEqualTo(1);
    }

    @Test
    void 서비스의_첫_성공_수집한_날에도_소개_행이_10개_생긴다() {
        DailyRun today = collect(TODAY, true, names("r", 25));

        assertThat(step.run(today.getId())).isEqualTo(SelectStep.Result.SELECTED);

        assertFirstDay(introductionsOf(today));
    }

    @Test
    void 이전에_실패한_수집만_있었던_날도_첫_성공_수집한_날과_같다() {
        collect(D2, false, "r1", "r2");
        collect(D3, false, "r3");
        DailyRun today = collect(TODAY, true, names("r", 25));

        step.run(today.getId());

        assertFirstDay(introductionsOf(today));
    }

    private static void assertFirstDay(Map<String, Introduction> intros) {
        assertThat(intros).hasSize(10);
        assertThat(intros.values()).allSatisfy(i -> {
            assertThat(i.getPreviousRank()).isNull();
            assertThat(i.getPlannedVolume()).isEqualTo(IntroVolume.FULL);
            assertThat(i.getEntryKind()).isEqualTo(EntryKind.FIRST);
            assertThat(i.getStreakStartDate()).isEqualTo(TODAY);
            assertThat(i.getReturnCount()).isNull();
            assertThat(i.getLastIntroDate()).isNull();
        });
    }

    @Test
    void 직전_순위는_실패한_날을_건너뛰고_계산한다() {
        // 날짜 순서: d0 성공, D1 실패, D2 성공, D3 실패, 오늘 성공. 직전 성공 수집은 D2다.
        // a = §4.2 (성공 5위 → 실패 → 성공 12위 → 오늘 2위): 직전 순위 12
        // b = D2에 4위: 직전 순위 4 (실패한 D3에 있어도 쓰지 않음)
        // c = d0에만 있음: 직전 순위 null (직전 성공 수집 D2에 없음)
        // 실패 스냅샷(D1, D3)에 일부러 항목을 넣어 두어도 비교에 쓰지 않는다(실제 수집은 실패하면 항목을 만들지 않음, §2.5)
        LocalDate d0 = D1.minusDays(1);
        collect(d0, true, "x1", "x2", "x3", "c", "a", "x6", "x7", "x8", "x9", "x10");
        collect(D1, false, "a", "b");
        collect(D2, true, "x1", "x2", "x3", "b", "x5", "x6", "x7", "x8", "x9", "x10", "x11", "a");
        collect(D3, false, "b", "c");
        DailyRun today = collect(TODAY, true, "x1", "a", "b", "c", "x5", "x6", "x7", "x8", "x9", "x10");

        step.run(today.getId());

        Map<String, Introduction> intros = introductionsOf(today);
        assertThat(intros.get("a").getPreviousRank()).isEqualTo(12);
        assertThat(intros.get("b").getPreviousRank()).isEqualTo(4);
        assertThat(intros.get("c").getPreviousRank()).isNull();
        assertThat(intros.get("x1").getPreviousRank()).isEqualTo(1);
    }

    @Test
    void 같은_날_다시_실행해도_소개_행이_늘지_않는다() {
        collect(D3, true, names("r", 25));
        DailyRun today = collect(TODAY, true, names("r", 25));

        step.run(today.getId());
        em.flush();
        int first = countIntroductions(today);

        assertThat(step.run(today.getId())).isEqualTo(SelectStep.Result.SELECTED);
        em.flush();

        assertThat(first).isEqualTo(10);
        assertThat(countIntroductions(today)).isEqualTo(first);
    }

    @Test
    void 첫_성공_수집한_날도_같은_날_다시_실행하면_소개_행이_늘지_않는다() {
        DailyRun today = collect(TODAY, true, names("r", 25));

        step.run(today.getId());
        em.flush();
        step.run(today.getId());
        em.flush();

        assertThat(countIntroductions(today)).isEqualTo(10);
    }

    @Test
    void 직전_성공_수집_날짜_칸은_쓰지_않는다() {
        // previous_success_run_date는 CollectStep(BE-002)만 채운다(§2.3). 실제 직전 성공일(D3)과 다른 값을 넣어 두고
        // 선별 뒤에도 그대로인지 본다.
        collect(D3, true, "a", "y2", "y3", "y4", "y5", "y6", "y7", "y8", "y9", "y10");
        DailyRun today = collect(TODAY, true, "a", "y2", "y3", "y4", "y5", "y6", "y7", "y8", "y9", "y10");
        today.setPreviousSuccessRunDate(D1);
        em.flush();

        assertThat(step.run(today.getId())).isEqualTo(SelectStep.Result.SELECTED);
        em.flush();
        em.clear();

        assertThat(runs.findById(today.getId()).orElseThrow().getPreviousSuccessRunDate())
                .isEqualTo(D1);
    }

    @Test
    void 첫_성공_수집한_날에도_직전_성공_수집_날짜_칸은_쓰지_않는다() {
        DailyRun today = collect(TODAY, true, "a", "b");

        step.run(today.getId());
        em.flush();
        em.clear();

        assertThat(runs.findById(today.getId()).orElseThrow().getPreviousSuccessRunDate())
                .isNull();
    }

    @Test
    void 직전_순위는_previous_success_run_date의_스냅샷에서_읽고_날짜를_다시_계산하지_않는다() {
        // BE-028: 실제 가장 최근 성공일은 D3지만 칸에는 D2가 들어 있다. 선별은 칸 값(D2)만 읽는다.
        collect(D2, true, "x1", "x2", "a");
        collect(D3, true, "a", "x2", "x3");
        DailyRun today = collect(TODAY, true, "x1", "a", "b");
        today.setPreviousSuccessRunDate(D2);
        em.flush();

        step.run(today.getId());

        Map<String, Introduction> intros = introductionsOf(today);
        assertThat(intros.get("a").getPreviousRank()).isEqualTo(3);
        assertThat(intros.get("x1").getPreviousRank()).isEqualTo(1);
        assertThat(intros.get("b").getPreviousRank()).isNull();
    }

    @Test
    void previous_success_run_date가_null이면_과거_성공_수집이_있어도_직전_순위는_모두_null이다() {
        collect(D3, true, "a", "b", "c");
        DailyRun today = collect(TODAY, true, "a", "b", "c");
        today.setPreviousSuccessRunDate(null);
        em.flush();

        step.run(today.getId());

        assertThat(introductionsOf(today).values())
                .hasSize(3)
                .allSatisfy(i -> assertThat(i.getPreviousRank()).isNull());
    }

    @Test
    void 오늘_수집이_실패했으면_선별하지_않는다() {
        collect(D3, true, "a");
        DailyRun today = collect(TODAY, false, "a");

        assertThatThrownBy(() -> step.run(today.getId())).isInstanceOf(IllegalStateException.class);
    }

    // ── 새로 들어온 레포와 계속 있는 레포 (BE-079, §2.5) ─────────────

    static LocalDate dec(int day) {
        return LocalDate.of(2026, 12, day);
    }

    static LocalDate nov(int day) {
        return LocalDate.of(2026, 11, day);
    }

    /** 이름 하나를 1위에 두고 나머지 9칸을 그날만의 레포로 채운 탑10을 수집한다. */
    private DailyRun collectWith(LocalDate date, String top) {
        String[] names = new String[10];
        names[0] = top;
        for (int i = 1; i < names.length; i++) {
            names[i] = "f" + date + "-" + i;
        }
        return collect(date, true, names);
    }

    /** 그날 선별하고 공개된 날(SENT)로 만든다. */
    private DailyRun selectAndPublish(DailyRun run) {
        step.run(run.getId());
        run.setStatus(DailyRunStatus.SENT);
        em.flush();
        return run;
    }

    private Introduction selectedTop(DailyRun run, String name) {
        step.run(run.getId());
        return introductionsOf(run).get(name);
    }

    @Test
    void 마지막_탑10이_12월_1일이면_12월_7일은_계속_있는_레포고_사이에_수집_실패한_날이_있어도_같다() {
        selectAndPublish(collectWith(dec(1), "a"));
        collect(dec(3), false, "a");
        collect(dec(5), false, "a");

        Introduction a = selectedTop(collectWith(dec(7), "a"), "a");

        assertThat(a.getEntryKind()).isEqualTo(EntryKind.STAYING);
        assertThat(a.getPlannedVolume()).isEqualTo(IntroVolume.LINE);
        assertThat(a.getVolume()).isEqualTo(IntroVolume.LINE);
        assertThat(a.getAnalysisStatus()).isEqualTo(AnalysisStatus.NOT_REQUIRED);
        assertThat(a.getStreakStartDate()).isEqualTo(dec(1));
        assertThat(a.getReturnCount()).isNull();
        assertThat(a.getLastIntroDate()).isNull();
    }

    @Test
    void 마지막_탑10이_12월_1일이면_12월_8일은_다시_돌아온_레포고_사이에_수집_실패한_날이_있어도_같다() {
        selectAndPublish(collectWith(dec(1), "a"));
        collect(dec(3), false, "a");
        collect(dec(7), false, "a");

        Introduction a = selectedTop(collectWith(dec(8), "a"), "a");

        assertThat(a.getEntryKind()).isEqualTo(EntryKind.RETURNED);
        assertThat(a.getPlannedVolume()).isEqualTo(IntroVolume.RETURN);
        assertThat(a.getAnalysisStatus()).isEqualTo(AnalysisStatus.PENDING);
        assertThat(a.getStreakStartDate()).isEqualTo(dec(8));
        assertThat(a.getReturnCount()).isEqualTo(1);
        assertThat(a.getLastIntroDate()).isEqualTo(dec(1));
    }

    @Test
    void 마지막_탑10이_12월_1일이면_12월_9일도_다시_돌아온_레포다() {
        selectAndPublish(collectWith(dec(1), "a"));

        Introduction a = selectedTop(collectWith(dec(9), "a"), "a");

        assertThat(a.getEntryKind()).isEqualTo(EntryKind.RETURNED);
        assertThat(a.getPlannedVolume()).isEqualTo(IntroVolume.RETURN);
    }

    @Test
    void 빠졌다가_7일_안에_다시_들어오면_연속_구간이_처음_들어온_날부터_이어진다() {
        DailyRun d3 = selectAndPublish(collectWith(dec(3), "a"));
        assertThat(introductionsOf(d3).get("a").getEntryKind()).isEqualTo(EntryKind.FIRST);
        selectAndPublish(collectWith(dec(4), "a"));
        selectAndPublish(collectWith(dec(5), "x"));
        selectAndPublish(collectWith(dec(6), "y"));

        Introduction a = selectedTop(collectWith(dec(7), "a"), "a");

        assertThat(a.getEntryKind()).isEqualTo(EntryKind.STAYING);
        assertThat(a.getStreakStartDate()).isEqualTo(dec(3));
    }

    @Test
    void 연속_구간이_7일_이상_끊겼다가_이어지면_다시_돌아온_날부터_센다() {
        selectAndPublish(collectWith(nov(20), "a"));
        selectAndPublish(collectWith(nov(27), "a"));
        DailyRun back = selectAndPublish(collectWith(nov(28), "a"));
        assertThat(introductionsOf(back).get("a").getStreakStartDate()).isEqualTo(nov(27));

        Introduction a = selectedTop(collectWith(dec(2), "a"), "a");

        assertThat(a.getEntryKind()).isEqualTo(EntryKind.STAYING);
        assertThat(a.getStreakStartDate()).isEqualTo(nov(27));
    }

    @Test
    void 두_번째로_돌아오면_다시_돌아온_횟수는_2이고_마지막_소개일은_가장_최근_공개된_새_소개일이다() {
        selectAndPublish(collectWith(nov(1), "a"));
        DailyRun nov20 = selectAndPublish(collectWith(nov(20), "a"));
        Introduction first = introductionsOf(nov20).get("a");
        assertThat(first.getEntryKind()).isEqualTo(EntryKind.RETURNED);
        assertThat(first.getReturnCount()).isEqualTo(1);
        assertThat(first.getLastIntroDate()).isEqualTo(nov(1));

        Introduction a = selectedTop(collectWith(dec(8), "a"), "a");

        assertThat(a.getEntryKind()).isEqualTo(EntryKind.RETURNED);
        assertThat(a.getPlannedVolume()).isEqualTo(IntroVolume.RETURN);
        assertThat(a.getReturnCount()).isEqualTo(2);
        assertThat(a.getLastIntroDate()).isEqualTo(nov(20));
    }

    @Test
    void 마지막_소개일은_공개된_날의_처음_다시_돌아온_소개만_보고_계속_있는_레포_행과_공개되지_않은_날은_보지_않는다() {
        selectAndPublish(collectWith(nov(10), "a"));
        selectAndPublish(collectWith(nov(11), "a"));
        DailyRun unpublished = collectWith(nov(25), "a");
        step.run(unpublished.getId());
        unpublished.setStatus(DailyRunStatus.SEND_MISSED);
        em.flush();
        assertThat(introductionsOf(unpublished).get("a").getEntryKind()).isEqualTo(EntryKind.RETURNED);

        Introduction a = selectedTop(collectWith(dec(8), "a"), "a");

        assertThat(a.getEntryKind()).isEqualTo(EntryKind.RETURNED);
        assertThat(a.getLastIntroDate()).as("11/11은 계속 있는 레포 행, 11/25는 공개되지 않음").isEqualTo(nov(10));
    }

    @Test
    void 마지막_소개일이_없는_다시_돌아온_레포는_전체_소개다() {
        DailyRun missed = collectWith(dec(1), "a");
        step.run(missed.getId());
        missed.setStatus(DailyRunStatus.SEND_MISSED);
        em.flush();

        Introduction a = selectedTop(collectWith(dec(8), "a"), "a");

        assertThat(a.getEntryKind()).isEqualTo(EntryKind.RETURNED);
        assertThat(a.getPlannedVolume()).isEqualTo(IntroVolume.FULL);
        assertThat(a.getAnalysisStatus()).isEqualTo(AnalysisStatus.PENDING);
        assertThat(a.getLastIntroDate()).isNull();
        assertThat(a.getReturnCount()).isEqualTo(1);
    }

    @Test
    void 순위가_11위_아래였던_날과_수집_실패한_날은_탑10에_있었던_날로_세지_않는다() {
        String[] eleventh = names("z", 11);
        eleventh[10] = "a";
        collect(dec(5), true, eleventh);
        collect(dec(6), false, "a");

        Introduction a = selectedTop(collectWith(dec(7), "a"), "a");

        assertThat(a.getEntryKind()).isEqualTo(EntryKind.FIRST);
        assertThat(a.getPlannedVolume()).isEqualTo(IntroVolume.FULL);
        assertThat(a.getStreakStartDate()).isEqualTo(dec(7));
    }

    @Test
    void 같은_날_다시_실행하면_구분을_다시_계산하지_않고_행도_늘지_않는다() {
        selectAndPublish(collectWith(dec(1), "a"));
        DailyRun today = collectWith(dec(2), "a");
        step.run(today.getId());
        em.flush();
        Introduction before = introductionsOf(today).get("a");

        step.run(today.getId());
        em.flush();

        assertThat(countIntroductions(today)).isEqualTo(10);
        Introduction after = introductionsOf(today).get("a");
        assertThat(after.getId()).isEqualTo(before.getId());
        assertThat(after.getEntryKind()).isEqualTo(EntryKind.STAYING);
        assertThat(after.getStreakStartDate()).isEqualTo(dec(1));
    }

    @Test
    void 선별_조회_수는_탑10_레포_수와_이력_길이에_따라_늘지_않는다() {
        for (int d = 1; d <= 6; d++) {
            selectAndPublish(collect(nov(d), true, names("m", 10)));
        }
        DailyRun few = collect(dec(1), true, "m1", "m2");
        DailyRun many = collect(dec(2), true, names("m", 10));

        long fewQueries = queriesOf(few);
        long manyQueries = queriesOf(many);

        assertThat(countIntroductions(few)).isEqualTo(2);
        assertThat(countIntroductions(many)).isEqualTo(10);
        assertThat(manyQueries)
                .as("탑10 10개(%d) = 탑10 2개(%d)", manyQueries, fewQueries)
                .isEqualTo(fewQueries);
    }

    @Test
    void _11위_아래에만_있던_레포가_어제_주간_3위였어도_탑10에_있었던_날로_세지_않는다() {
        String[] yesterdayNames = names("r", 12);
        DailyRun yesterday = collect(D3, true, yesterdayNames);
        weekly(yesterday, "w1", "w2", "r12", "r1");
        String[] todayNames = names("r", 12);
        todayNames[1] = "r12";
        todayNames[11] = "r2";
        DailyRun today = collect(TODAY, true, todayNames);
        weekly(today, "w1", "r12", "w2");

        step.run(today.getId());

        Map<String, Introduction> intros = introductionsOf(today);
        assertThat(intros).containsOnlyKeys("r1", "r12", "r3", "r4", "r5", "r6", "r7", "r8", "r9", "r10");
        assertThat(intros.get("r12").getEntryKind()).isEqualTo(EntryKind.FIRST);
        assertThat(intros.get("r12").getRank()).isEqualTo(2);
        assertThat(intros.get("r12").getPreviousRank()).as("어제 daily 순위").isEqualTo(12);
        assertThat(intros.get("r1").getEntryKind()).isEqualTo(EntryKind.STAYING);
        assertThat(intros.get("r1").getPreviousRank()).isEqualTo(1);
    }

    /** 그날 주간 목록을 저장한다. 이름 순서가 순위다. */
    private void weekly(DailyRun run, String... names) {
        TrendingSnapshot snapshot =
                snapshots.save(new TrendingSnapshot(run, TrendingPeriod.WEEKLY, true, names.length, NOW));
        for (int i = 0; i < names.length; i++) {
            Repo repo =
                    repoByName.computeIfAbsent(names[i], n -> repos.save(new Repo("owner", n, run.getRunDate(), NOW)));
            entries.save(new TrendingEntry(snapshot, repo, i + 1, null, null, 100, 10));
        }
        em.flush();
    }

    private long queriesOf(DailyRun run) {
        em.flush();
        em.clear();
        Statistics stats =
                em.getEntityManagerFactory().unwrap(SessionFactory.class).getStatistics();
        stats.clear();
        step.run(run.getId());
        em.flush();
        return stats.getQueryExecutionCount();
    }

    /** prefix1, prefix2, … prefixN */
    private static String[] names(String prefix, int count) {
        return IntStream.rangeClosed(1, count).mapToObj(i -> prefix + i).toArray(String[]::new);
    }

    /**
     * 그날 수집을 저장한다. 이름 순서가 순위다. 성공한 날은 수집 단계(BE-002)처럼 {@code previous_success_run_date}에
     * 이 테스트에서 그보다 앞서 성공한 가장 최근 날을 채운다(02-architecture.md §2.3).
     */
    private DailyRun collect(LocalDate date, boolean success, String... names) {
        DailyRun newRun = new DailyRun(date, success ? DailyRunStatus.SELECTING : DailyRunStatus.COLLECT_FAILED, NOW);
        if (success) {
            newRun.setPreviousSuccessRunDate(successDates.lower(date));
            successDates.add(date);
        }
        DailyRun run = runs.save(newRun);
        TrendingSnapshot snapshot =
                snapshots.save(new TrendingSnapshot(run, TrendingPeriod.DAILY, success, names.length, NOW));
        for (int i = 0; i < names.length; i++) {
            Repo repo = repoByName.computeIfAbsent(names[i], n -> repos.save(new Repo("owner", n, date, NOW)));
            entries.save(new TrendingEntry(snapshot, repo, i + 1, null, null, 100, 10));
        }
        em.flush();
        return run;
    }

    private Map<String, Introduction> introductionsOf(DailyRun run) {
        em.flush();
        List<Introduction> list = introductions.findByRunOrderByRankAsc(run);
        return list.stream().collect(Collectors.toMap(i -> i.getRepo().getName(), Function.identity()));
    }

    private int countIntroductions(DailyRun run) {
        return introductions.findByRunOrderByRankAsc(run).size();
    }
}
