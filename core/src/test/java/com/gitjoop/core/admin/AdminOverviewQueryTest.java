package com.gitjoop.core.admin;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.core.config.CoreConfiguration;
import com.gitjoop.core.delivery.DeliveryStatus;
import com.gitjoop.core.describe.DescriptionCallKind;
import com.gitjoop.core.describe.DescriptionCallStatus;
import com.gitjoop.core.describe.RepoDescriptionCall;
import com.gitjoop.core.intro.IntroVolume;
import com.gitjoop.core.repo.Repo;
import com.gitjoop.core.run.DailyRun;
import com.gitjoop.core.run.DailyRunStatus;
import com.gitjoop.core.subscription.Subscriber;
import com.gitjoop.core.testsupport.DeliveryBuilder;
import com.gitjoop.core.testsupport.IntroductionBuilder;
import com.gitjoop.core.testsupport.PostgresContainerConfiguration;
import com.gitjoop.core.testsupport.TestGitjoopProperties;
import com.gitjoop.core.view.admin.AdminChartDayView;
import com.gitjoop.core.view.admin.AdminDayNumbersView;
import com.gitjoop.core.view.admin.AdminOverviewView;
import com.gitjoop.core.view.admin.AdminTileView;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;

/** BE-152: 운영 현황 값 (F-060, 02-architecture.md §6.5 A8, 04-ui-design.md §10.3 "운영 현황 타일"). */
@DataJpaTest(properties = "spring.jpa.properties.hibernate.generate_statistics=true")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@TestPropertySource(
        properties = {
            TestGitjoopProperties.PUBLIC_BASE_URL,
            TestGitjoopProperties.OPERATOR_ADDRESS,
            TestGitjoopProperties.FROM_ADDRESS
        })
@Import({
    PostgresContainerConfiguration.class,
    CoreConfiguration.class,
    AdminOverviewQueryTest.Beans.class,
    AdminOverviewQuery.class
})
class AdminOverviewQueryTest {

    /** 오늘(KST) 2026-12-29 00:30. UTC로는 아직 12/28이다. */
    private static final Instant NOW =
            LocalDateTime.of(2026, 12, 29, 0, 30).atZone(CoreConfiguration.ZONE).toInstant();

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 29);
    private static final LocalDate FIRST_OF_MONTH = LocalDate.of(2026, 11, 30);
    private static final LocalDate FIRST_OF_WEEK = LocalDate.of(2026, 12, 23);
    private static final String NONE = "기록 없음";

    @TestConfiguration(proxyBeanMethods = false)
    static class Beans {
        @Bean
        @Primary
        Clock fixedClock() {
            return Clock.fixed(NOW, CoreConfiguration.ZONE);
        }
    }

    @Autowired
    EntityManager em;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    AdminOverviewQuery query;

    private Repo repo;
    private int subscriberSeq;

    @BeforeEach
    void setUp() {
        repo = new Repo("owner", "Repo", TODAY, NOW);
        em.persist(repo);
    }

    private DailyRun run(LocalDate date, DailyRunStatus status) {
        DailyRun run = new DailyRun(date, status, NOW);
        em.persist(run);
        return run;
    }

    private void intro(DailyRun run, String cost) {
        IntroductionBuilder.introduction(run, repo, 1, IntroVolume.FULL, NOW)
                .costUsd(new BigDecimal(cost))
                .save(em);
    }

    private void describeCall(LocalDate date, String cost) {
        RepoDescriptionCall call = new RepoDescriptionCall(
                repo.getId(), DescriptionCallKind.NEW, date, DescriptionCallStatus.OK, null, NOW);
        if (cost != null) {
            call.recordResponse("claude-opus-5-5", 100, 200, new BigDecimal(cost), "{}");
        }
        em.persist(call);
    }

    private void stat(
            LocalDate date, Integer active, Integer joined, Integer left, Integer failures, Integer searches) {
        jdbc.update(
                "insert into daily_ops_stat (stat_date, active_subscribers, new_subscribers, left_subscribers,"
                        + " send_failures, empty_searches) values (?, ?, ?, ?, ?, ?)",
                date,
                active,
                joined,
                left,
                failures,
                searches);
    }

    private Subscriber subscriber(boolean active) {
        int n = subscriberSeq++;
        Subscriber s = new Subscriber("s" + n + "@example.com", "token-" + n, NOW);
        em.persist(s);
        em.flush();
        if (active) {
            jdbc.update("update subscriber set status = 'ACTIVE' where id = ?", s.getId());
        }
        return s;
    }

    private AdminOverviewView overview() {
        em.flush();
        em.clear();
        return query.overview();
    }

    private static AdminTileView tile(AdminOverviewView view, String label) {
        return view.tiles().stream()
                .filter(t -> t.label().equals(label))
                .findFirst()
                .orElseThrow();
    }

    private AdminTileView todayMail() {
        return tile(overview(), "오늘 메일");
    }

    private static String costTip(AdminOverviewView view, LocalDate date) {
        String prefix = date.getMonthValue() + "/" + date.getDayOfMonth() + " · ";
        return view.costChart().days().stream()
                .map(AdminChartDayView::tip)
                .filter(t -> t.startsWith(prefix))
                .findFirst()
                .orElseThrow();
    }

    // ── AI 비용 ───────────────────────────────────────────────

    @Test
    void 그날_비용은_소개와_레포_설명을_나눠_보이고_합계는_합친_뒤_반올림한다() {
        intro(run(TODAY.minusDays(3), DailyRunStatus.SENT), "0.668");
        describeCall(TODAY.minusDays(3), "2.221");
        describeCall(TODAY.minusDays(3), null);

        AdminOverviewView view = overview();

        AdminDayNumbersView day = view.days().get(3);
        assertThat(day.dateLabel()).isEqualTo("12월 26일 (토)");
        assertThat(day.introCost()).isEqualTo("$0.67");
        assertThat(day.describeCost()).isEqualTo("$2.22");
        assertThat(day.totalCost()).isEqualTo("$2.89");
        assertThat(costTip(view, TODAY.minusDays(3))).isEqualTo("12/26 · 소개 글 $0.67 · 저장소 설명 $2.22 · 합계 $2.89");
        assertThat(tile(view, "AI 비용 (30일)"))
                .isEqualTo(new AdminTileView("AI 비용 (30일)", "$2.89", "오늘 $0.00 / 한도 $5.00"));
    }

    @Test
    void daily_run_행이_없고_레포_설명_비용만_있는_날도_들어간다() {
        run(TODAY.minusDays(5), DailyRunStatus.SENT);
        describeCall(TODAY, "1.345");

        AdminOverviewView view = overview();

        assertThat(view.days().getFirst().describeCost()).isEqualTo("$1.35");
        assertThat(view.days().getFirst().introCost()).isEqualTo("$0.00");
        assertThat(tile(view, "AI 비용 (30일)").value()).isEqualTo("$1.35");
        assertThat(tile(view, "AI 비용 (30일)").note()).isEqualTo("오늘 $1.35 / 한도 $5.00");
    }

    @Test
    void 첫_daily_run보다_앞_날짜의_비용은_기록_없음이고_합계에도_없다() {
        run(TODAY.minusDays(2), DailyRunStatus.SENT);
        describeCall(TODAY.minusDays(3), "4");

        AdminOverviewView view = overview();

        assertThat(view.days())
                .extracting(AdminDayNumbersView::totalCost)
                .containsExactly("$0.00", "$0.00", "$0.00", NONE, NONE, NONE, NONE);
        assertThat(costTip(view, TODAY.minusDays(3))).isEqualTo("12/26 · 기록 없음");
        assertThat(view.costChart().sinceLabel()).isEqualTo("12/27부터 기록이 있어요.");
        assertThat(tile(view, "AI 비용 (30일)").value()).isEqualTo("$0.00");
    }

    @Test
    void 기간은_오늘을_포함한_30일과_7일이고_31일_전_값은_없다() {
        for (LocalDate date : new LocalDate[] {FIRST_OF_MONTH.minusDays(1), FIRST_OF_MONTH, TODAY}) {
            run(date, DailyRunStatus.MISSED);
            describeCall(date, date.isBefore(FIRST_OF_MONTH) ? "100" : "1");
            stat(date, 1, 1, 1, date.isBefore(FIRST_OF_MONTH) ? 100 : 1, 1);
        }
        stat(FIRST_OF_WEEK.minusDays(1), 1, 100, 100, 1, 100);
        stat(FIRST_OF_WEEK, 1, 1, 1, 1, 1);

        AdminOverviewView view = overview();

        assertThat(tile(view, "AI 비용 (30일)").value()).isEqualTo("$2.00");
        assertThat(tile(view, "발송 실패 (30일)"))
                .isEqualTo(new AdminTileView("발송 실패 (30일)", "4통", "수집 실패·놓침 2일 (12/29, 11/30)"));
        assertThat(tile(view, "활성 구독자").note()).isEqualTo("최근 7일 새 구독 2 · 해지 2");
        assertThat(tile(view, "결과 없는 검색 (7일)").value()).isEqualTo("2번");
        assertThat(view.costChart().days()).hasSize(30);
        assertThat(view.costChart().days().getFirst().tip()).startsWith("11/30 · ");
        assertThat(view.costChart().days().getLast().tip()).startsWith("12/29 · ");
        assertThat(view.costChart().sinceLabel()).isNull();
        assertThat(view.costChart().lines().getLast().label()).isEqualTo("$1");
        assertThat(view.days())
                .hasSize(7)
                .extracting(AdminDayNumbersView::dateLabel)
                .startsWith("12월 29일 (화)")
                .endsWith("12월 23일 (수)");
    }

    // ── 오늘 메일 ─────────────────────────────────────────────

    @Test
    void 오늘_행이_없으면_오늘_메일은_기록_없음이다() {
        run(TODAY.minusDays(1), DailyRunStatus.SENT);

        assertThat(todayMail()).isEqualTo(new AdminTileView("오늘 메일", NONE, null));
    }

    @ParameterizedTest
    @CsvSource({"ANALYZING,AI 분석 중", "READY,발송 대기", "COLLECT_FAILED,수집 실패", "MISSED,수집 놓침", "SEND_MISSED,발송 놓침"})
    void 발송을_시작하지_않았으면_상태_라벨이고_작은_글씨가_없다(DailyRunStatus status, String label) {
        run(TODAY, status);

        assertThat(todayMail()).isEqualTo(new AdminTileView("오늘 메일", label, null));
    }

    private DailyRun startedRun(DailyRunStatus status) {
        DailyRun run = run(TODAY, status);
        run.setPreview(false);
        run.setSendStartedAt(LocalDateTime.of(2026, 12, 29, 8, 0)
                .atZone(CoreConfiguration.ZONE)
                .toInstant());
        return run;
    }

    @Test
    void 발송을_시작했으면_시작_시각과_보낸_수가_있고_끝나면_보냄이다() {
        DailyRun run = startedRun(DailyRunStatus.SENDING);
        DeliveryBuilder.forSubscriber(run, subscriber(true), NOW)
                .status(DeliveryStatus.SENT)
                .save(em);
        DeliveryBuilder.forSubscriber(run, subscriber(true), NOW)
                .status(DeliveryStatus.SENT)
                .save(em);
        DeliveryBuilder.forSubscriber(run, subscriber(true), NOW)
                .status(DeliveryStatus.FAILED)
                .save(em);
        assertThat(todayMail()).isEqualTo(new AdminTileView("오늘 메일", "발송 중", "08:00 · 2통"));

        em.find(DailyRun.class, run.getId()).setStatus(DailyRunStatus.SENT);
        assertThat(todayMail()).isEqualTo(new AdminTileView("오늘 메일", "보냄", "08:00 · 2통"));

        em.find(DailyRun.class, run.getId()).setSendInterrupted(true);
        assertThat(todayMail()).isEqualTo(new AdminTileView("오늘 메일", "보냄 (중단)", "08:00 · 2통"));
    }

    @Test
    void 미리보기면_작은_글씨에_미리보기라고_쓴다() {
        DailyRun run = startedRun(DailyRunStatus.SENT);
        run.setPreview(true);
        DeliveryBuilder.forOperator(run, NOW).status(DeliveryStatus.SENT).save(em);

        assertThat(todayMail()).isEqualTo(new AdminTileView("오늘 메일", "보냄", "08:00 · 미리보기 1통"));
    }

    // ── 수집 실패·놓침 ─────────────────────────────────────────

    @ParameterizedTest
    @CsvSource(
            delimiter = '|',
            value = {
                "0 | 수집 실패·놓침 없음",
                "3 | 수집 실패·놓침 3일 (12/28, 12/27, 12/26)",
                "4 | 수집 실패·놓침 4일 (12/28, 12/27, 12/26 외)"
            })
    void 수집_실패와_놓침은_최신순_3개까지_날짜를_쓴다(int days, String note) {
        run(TODAY, DailyRunStatus.SEND_MISSED);
        for (int ago = 1; ago <= days; ago++) {
            run(TODAY.minusDays(ago), ago % 2 == 0 ? DailyRunStatus.COLLECT_FAILED : DailyRunStatus.MISSED);
        }

        assertThat(tile(overview(), "발송 실패 (30일)").note()).isEqualTo(note);
    }

    // ── 하루 운영 숫자 ─────────────────────────────────────────

    @Test
    void 기록이_하나도_없으면_모두_기록_없음이고_활성_구독자만_지금_수다() {
        subscriber(true);
        subscriber(true);
        subscriber(false);

        AdminOverviewView view = overview();

        assertThat(view.tiles())
                .containsExactly(
                        new AdminTileView("오늘 메일", NONE, null),
                        new AdminTileView("활성 구독자", "2명", "최근 7일 기록 없음"),
                        new AdminTileView("AI 비용 (30일)", NONE, "오늘 기록 없음 / 한도 $5.00"),
                        new AdminTileView("발송 실패 (30일)", NONE, "수집 실패·놓침 없음"),
                        new AdminTileView("결과 없는 검색 (7일)", NONE, "검색어는 저장하지 않아요"));
        assertThat(view.costChart().sinceLabel()).isEqualTo("아직 기록이 없어요.");
        assertThat(view.subscriberChart().sinceLabel()).isEqualTo("아직 기록이 없어요.");
        assertThat(view.days())
                .hasSize(7)
                .allSatisfy(d -> assertThat(d)
                        .isEqualTo(new AdminDayNumbersView(
                                d.dateLabel(), NONE, NONE, NONE, NONE, NONE, NONE, NONE, NONE)));
    }

    @Test
    void 행이_없는_날과_null_칸은_기록_없음이고_있는_날만_더한다() {
        stat(TODAY, 12, 3, 0, 2, null);
        stat(TODAY.minusDays(2), 9, null, 1, 0, 4);
        stat(TODAY.minusDays(3), null, null, null, null, null);

        AdminOverviewView view = overview();

        assertThat(view.days().get(0))
                .isEqualTo(new AdminDayNumbersView("12월 29일 (화)", "12", "3", "0", "2", NONE, NONE, NONE, NONE));
        assertThat(view.days().get(1))
                .isEqualTo(new AdminDayNumbersView("12월 28일 (월)", NONE, NONE, NONE, NONE, NONE, NONE, NONE, NONE));
        assertThat(view.days().get(2))
                .isEqualTo(new AdminDayNumbersView("12월 27일 (일)", "9", NONE, "1", "0", "4", NONE, NONE, NONE));
        assertThat(tile(view, "활성 구독자").note()).isEqualTo("최근 7일 새 구독 3 · 해지 1");
        assertThat(tile(view, "발송 실패 (30일)").value()).isEqualTo("2통");
        assertThat(tile(view, "결과 없는 검색 (7일)").value()).isEqualTo("4번");
        assertThat(view.subscriberChart().sinceLabel()).isEqualTo("12/27부터 기록이 있어요.");
        assertThat(view.subscriberChart().days().get(26).tip()).isEqualTo("12/26 · 기록 없음");
        assertThat(view.subscriberChart().days().getLast().tip()).isEqualTo("12/29 · 활성 12명");
    }

    @Test
    void 조회_수는_날짜_수와_상관없이_같다() {
        fill(0, 1);
        long few = statementsOfOverview();
        fill(1, 40);
        long many = statementsOfOverview();

        assertThat(many).isEqualTo(few).isLessThanOrEqualTo(6);
    }

    private void fill(int fromAgo, int toAgo) {
        for (int ago = fromAgo; ago < toAgo; ago++) {
            LocalDate date = TODAY.minusDays(ago);
            intro(run(date, DailyRunStatus.SENT), "0.5");
            describeCall(date, "0.5");
            stat(date, 1, 1, 1, 1, 1);
        }
    }

    private long statementsOfOverview() {
        em.flush();
        em.clear();
        Statistics stats =
                em.getEntityManagerFactory().unwrap(SessionFactory.class).getStatistics();
        stats.clear();
        query.overview();
        return stats.getPrepareStatementCount();
    }
}
