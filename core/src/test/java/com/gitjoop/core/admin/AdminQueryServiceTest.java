package com.gitjoop.core.admin;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.core.config.CoreConfiguration;
import com.gitjoop.core.delivery.DeliveryStatus;
import com.gitjoop.core.describe.DescriptionCallKind;
import com.gitjoop.core.describe.DescriptionCallStatus;
import com.gitjoop.core.describe.RepoDescriptionCall;
import com.gitjoop.core.digest.DigestAssembler;
import com.gitjoop.core.digest.DigestLoader;
import com.gitjoop.core.digest.DigestService;
import com.gitjoop.core.inquiry.InquiryAdminService;
import com.gitjoop.core.intro.AnalysisStatus;
import com.gitjoop.core.intro.EntryKind;
import com.gitjoop.core.intro.IntroVolume;
import com.gitjoop.core.intro.Introduction;
import com.gitjoop.core.intro.ShortReason;
import com.gitjoop.core.port.AdminPrompt;
import com.gitjoop.core.repo.Repo;
import com.gitjoop.core.repo.RepoDetailSnapshot;
import com.gitjoop.core.run.DailyRun;
import com.gitjoop.core.run.DailyRunStatus;
import com.gitjoop.core.site.SiteViewConfiguration;
import com.gitjoop.core.subscription.Subscriber;
import com.gitjoop.core.testsupport.DeliveryBuilder;
import com.gitjoop.core.testsupport.PostgresContainerConfiguration;
import com.gitjoop.core.testsupport.TestGitjoopProperties;
import com.gitjoop.core.trending.TrendingEntry;
import com.gitjoop.core.trending.TrendingPeriod;
import com.gitjoop.core.trending.TrendingSnapshot;
import com.gitjoop.core.view.admin.AdminAnalysisInputView;
import com.gitjoop.core.view.admin.AdminRepoView;
import com.gitjoop.core.view.admin.AdminRunDetailView;
import com.gitjoop.core.view.admin.AdminRunListView;
import com.gitjoop.core.view.admin.AdminRunRowView;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.test.context.TestPropertySource;

/**
 * BE-039 수용 기준: 관리 페이지 A1·A2 조회 값(02-architecture.md §6.5 "조회", 05-tickets.md §10.2 주석)과 A1 쿼리 수.
 */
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
    SiteViewConfiguration.class,
    AdminQueryServiceTest.Beans.class,
    DigestLoader.class,
    DigestAssembler.class,
    DigestService.class,
    InquiryAdminService.class,
    AdminQueryService.class
})
class AdminQueryServiceTest {

    /** 오늘(KST) 2026-12-03 09:00. */
    private static final Instant NOW =
            LocalDateTime.of(2026, 12, 3, 9, 0).atZone(CoreConfiguration.ZONE).toInstant();

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 3);
    private static final LocalDate DAY = LocalDate.of(2026, 12, 2);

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
    AdminQueryService service;

    private final List<Repo> repos = new ArrayList<>();
    private int subscriberSeq;

    @BeforeEach
    void setUp() {
        repos.clear();
        for (int n = 1; n <= 10; n++) {
            Repo repo = new Repo("owner" + n, "Repo" + n, DAY, NOW);
            em.persist(repo);
            repos.add(repo);
        }
    }

    // ── 데이터 만들기 ─────────────────────────────────────────

    private DailyRun run(LocalDate date, DailyRunStatus status) {
        DailyRun run = new DailyRun(date, status, NOW);
        em.persist(run);
        return run;
    }

    private TrendingSnapshot snapshot(DailyRun run, boolean success, int count, String failureReason) {
        TrendingSnapshot s = new TrendingSnapshot(run, TrendingPeriod.DAILY, success, count, NOW);
        s.setFailureReason(failureReason);
        em.persist(s);
        return s;
    }

    private Introduction intro(DailyRun run, int rank, IntroVolume finalVolume, ShortReason reason, String cost) {
        Introduction i = new Introduction(run, repos.get(rank - 1), rank, IntroVolume.FULL, NOW);
        if (finalVolume == IntroVolume.SHORT) {
            AnalysisStatus status = switch (reason) {
                case DETAIL_FAILED -> AnalysisStatus.NOT_REQUIRED;
                case AI_FAILED -> AnalysisStatus.FAILED;
                case DEADLINE_PASSED -> AnalysisStatus.DEADLINE_PASSED;
                case COST_LIMIT -> AnalysisStatus.COST_LIMIT;
            };
            if (reason == ShortReason.AI_FAILED) {
                i.failAnalysis("응답이 REFUSAL로 끝남", NOW);
            } else {
                i.downgradeToShort(reason, status, NOW);
            }
        } else {
            i.recordAnalysis("hook" + rank, null, "한 줄", "쉬운 설명", null, "[]", null, NOW);
        }
        if (cost != null) {
            i.recordResponse(100, 200, new BigDecimal(cost), "{\"hook\":\"원본 " + rank + "\"}", NOW);
        }
        i.fixFinalVolume(NOW);
        em.persist(i);
        return i;
    }

    private void deliveries(DailyRun run, DeliveryStatus status, int count) {
        for (int n = 0; n < count; n++) {
            Subscriber s = new Subscriber("s" + subscriberSeq++ + "@example.com", "token-" + subscriberSeq, NOW);
            em.persist(s);
            DeliveryBuilder.forSubscriber(run, s, NOW).status(status).save(em);
        }
    }

    private void alert(DailyRun run, String key, LocalDateTime kst) {
        em.createNativeQuery("insert into run_alert (run_id, alert_key, alerted_at) values (?1, ?2, ?3)")
                .setParameter(1, run.getId())
                .setParameter(2, key)
                .setParameter(3, kst.atZone(CoreConfiguration.ZONE).toInstant())
                .executeUpdate();
    }

    private void detail(DailyRun run, Repo repo, boolean success, String failureReason) {
        RepoDetailSnapshot s = new RepoDetailSnapshot(repo, run, success, NOW);
        s.setFailureReason(failureReason);
        em.persist(s);
    }

    /** 소개 10개(전체 7, 짧은 소개 3: AI 실패 1·비용 한도 2), 비용 합 1.234, 구독자 보냄 12·실패 1인 SENT 날. */
    private DailyRun sentDay(LocalDate date) {
        DailyRun run = run(date, DailyRunStatus.SENT);
        run.setPreview(false);
        run.setSubject("[깃줍] 제목");
        snapshot(run, true, 25, null);
        String[] costs = {"0.2", "0.2", "0.2", "0.2", "0.2", "0.1", "0.034", null, "0.1", null};
        for (int rank = 1; rank <= 10; rank++) {
            IntroVolume volume = rank <= 7 ? IntroVolume.FULL : IntroVolume.SHORT;
            ShortReason reason = switch (rank) {
                case 8 -> ShortReason.AI_FAILED;
                case 9, 10 -> ShortReason.COST_LIMIT;
                default -> null;
            };
            intro(run, rank, volume, reason, costs[rank - 1]);
        }
        deliveries(run, DeliveryStatus.SENT, 12);
        deliveries(run, DeliveryStatus.FAILED, 1);
        return run;
    }

    private void flush() {
        em.flush();
        em.clear();
    }

    private AdminRunRowView onlyRow() {
        return service.runList(Set.of()).rows().getFirst();
    }

    // ── A1 ────────────────────────────────────────────────────

    @Test
    void 발송_끝난_날의_A1_행은_개수_사유_비용_발송_결과를_보여_준다() {
        sentDay(DAY);
        flush();

        AdminRunRowView row = onlyRow();

        assertThat(row.date()).isEqualTo(DAY);
        assertThat(row.dateLabel()).isEqualTo("12월 2일 (수)");
        assertThat(row.url()).isEqualTo("/admin/runs/2026-12-02");
        assertThat(row.status()).isEqualTo("SENT");
        assertThat(row.statusLabel()).isEqualTo("발송 끝");
        assertThat(row.fullCount()).isEqualTo(7);
        assertThat(row.shortCount()).isEqualTo(3);
        assertThat(row.shortReasons()).isEqualTo("AI 실패 1 · 비용 한도 2");
        assertThat(row.aiCost()).isEqualTo("$1.23");
        assertThat(row.sendSummary()).isEqualTo("구독자 12통 보냄 · 실패 1");
        assertThat(row.collectSummary()).isEqualTo("성공 (25개)");
        assertThat(row.preview()).isFalse();
        assertThat(row.running()).isFalse();
        assertThat(row.alerts()).isEmpty();
    }

    @Test
    void 발송이_중단된_날은_발송_끝_중단이고_발송_결과가_중단으로_시작한다() {
        DailyRun run = sentDay(DAY);
        run.setSendInterrupted(true);
        deliveries(run, DeliveryStatus.PENDING, 3);
        flush();

        AdminRunRowView row = onlyRow();

        assertThat(row.statusLabel()).isEqualTo("발송 끝 (중단)");
        assertThat(row.sendSummary()).startsWith("중단 · ").isEqualTo("중단 · 구독자 12통 보냄 · 실패 1 · 남음 3");
    }

    @Test
    void 수집_실패한_날은_실패_이유와_알림_기록을_보여_주고_running에_넘긴_날짜만_실행_중이다() {
        DailyRun failed = run(DAY, DailyRunStatus.COLLECT_FAILED);
        snapshot(failed, false, 7, "Trending에서 저장소 7개만 읽었어요(10개 미만)");
        DailyRun analyzing = run(TODAY, DailyRunStatus.ANALYZING);
        snapshot(analyzing, true, 25, null);
        flush();
        alert(analyzing, "STEP_FAILED:ANALYZING", LocalDateTime.of(2026, 12, 3, 6, 12));
        alert(analyzing, "ALL_SHORT", LocalDateTime.of(2026, 12, 3, 7, 55));

        AdminRunListView list = service.runList(Set.of(TODAY, LocalDate.of(2026, 1, 1)));

        assertThat(list.todayValue()).isEqualTo("2026-12-03");
        assertThat(list.rows()).extracting(AdminRunRowView::date).containsExactly(TODAY, DAY);
        AdminRunRowView today = list.rows().get(0);
        AdminRunRowView day = list.rows().get(1);
        assertThat(day.collectSummary()).isEqualTo("실패: Trending에서 저장소 7개만 읽었어요(10개 미만)");
        assertThat(day.statusLabel()).isEqualTo("수집 실패");
        assertThat(day.running()).isFalse();
        assertThat(day.sendSummary()).isEqualTo("발송 전");
        assertThat(day.aiCost()).isEqualTo("$0.00");
        assertThat(day.shortReasons()).isNull();
        assertThat(today.running()).isTrue();
        assertThat(today.statusLabel()).isEqualTo("AI 분석 중");
        assertThat(today.alerts()).containsExactly("STEP_FAILED:ANALYZING 06:12", "ALL_SHORT 07:55");
    }

    @Test
    void 미리보기로_보낸_날과_수집_전인_날() {
        DailyRun preview = run(DAY, DailyRunStatus.SENT);
        preview.setPreview(true);
        DeliveryBuilder.forOperator(preview, NOW).status(DeliveryStatus.SENT).save(em);
        run(DAY.minusDays(1), DailyRunStatus.MISSED);
        flush();

        List<AdminRunRowView> rows = service.runList(Set.of()).rows();

        assertThat(rows.get(0).sendSummary()).isEqualTo("미리보기 1통 보냄");
        assertThat(rows.get(0).preview()).isTrue();
        assertThat(rows.get(1).collectSummary()).isEqualTo("수집 전");
        assertThat(rows.get(1).statusLabel()).isEqualTo("수집 놓침");
    }

    @Test
    void daily_run이_하나도_없으면_날짜별_상태가_빈_목록이다() {
        assertThat(service.runList(Set.of()).rows()).isEmpty();
    }

    @Test
    void daily_run이_70행이면_최신_60행이고_쿼리_수는_10개_이하로_행_수와_상관없다() {
        for (int n = 0; n < 3; n++) {
            sentDay(TODAY.minusDays(n));
        }
        flush();
        Statistics stats = statistics();
        assertThat(service.runList(Set.of()).rows()).hasSize(3);
        long few = stats.getPrepareStatementCount();

        for (int n = 3; n < 70; n++) {
            DailyRun run = sentDay(TODAY.minusDays(n));
            alert(run, "ALL_SHORT", LocalDateTime.of(2026, 12, 3, 7, 0));
            flush();
        }
        stats = statistics();
        List<AdminRunRowView> rows = service.runList(Set.of()).rows();
        long many = stats.getPrepareStatementCount();

        assertThat(rows).hasSize(60);
        assertThat(rows.getFirst().date()).isEqualTo(TODAY);
        assertThat(rows.getLast().date()).isEqualTo(TODAY.minusDays(59));
        assertThat(rows).allSatisfy(r -> assertThat(r.fullCount()).isEqualTo(7));
        assertThat(many).isLessThanOrEqualTo(10).isEqualTo(few);
    }

    // ── BE-152 하루 AI 비용은 소개와 레포 설명 호출의 합 (02-architecture.md §4.2) ──────

    private void describeCall(LocalDate date, String cost) {
        RepoDescriptionCall call = new RepoDescriptionCall(
                repos.getFirst().getId(), DescriptionCallKind.NEW, date, DescriptionCallStatus.OK, null, NOW);
        if (cost != null) {
            call.recordResponse("claude-opus-5-5", 100, 200, new BigDecimal(cost), "{}");
        }
        em.persist(call);
    }

    @Test
    void A1과_A2_요약의_AI_비용은_소개와_레포_설명을_합친_뒤_반올림한다() {
        intro(run(DAY, DailyRunStatus.SENT), 1, IntroVolume.FULL, null, "0.668");
        describeCall(DAY, "2.0");
        describeCall(DAY, "0.221");
        describeCall(DAY, null);
        describeCall(DAY.plusDays(1), "9");
        flush();

        assertThat(onlyRow().aiCost()).isEqualTo("$2.89");
        assertThat(service.runDetail(DAY, Set.of()).summary().aiCost()).isEqualTo("$2.89");
    }

    @Test
    void 반올림은_합친_값에_한_번만_한다() {
        intro(run(DAY, DailyRunStatus.SENT), 1, IntroVolume.FULL, null, "0.004");
        describeCall(DAY, "0.004");
        flush();

        assertThat(onlyRow().aiCost()).isEqualTo("$0.01");
    }

    @Test
    void daily_run이_없는_날의_A2도_레포_설명_비용을_보여_준다() {
        describeCall(DAY, "2.221");
        flush();

        AdminRunDetailView detail = service.runDetail(DAY, Set.of());

        assertThat(detail.exists()).isFalse();
        assertThat(detail.summary().aiCost()).isEqualTo("$2.22");
    }

    private Statistics statistics() {
        Statistics stats =
                em.getEntityManagerFactory().unwrap(SessionFactory.class).getStatistics();
        stats.clear();
        return stats;
    }

    // ── A2 ────────────────────────────────────────────────────

    @Test
    void A2_레포_행은_짧은_소개_이유와_AI_출력과_다시_분석_가능_여부를_보여_준다() {
        DailyRun run = sentDay(DAY);
        for (int rank = 1; rank <= 10; rank++) {
            detail(run, repos.get(rank - 1), rank != 3, rank == 3 ? "README를 찾을 수 없음 (404)" : null);
        }
        // 3위는 상세 수집 실패로 짧은 소개
        flush();
        Introduction third = em.createQuery("select i from Introduction i where i.rank = 3", Introduction.class)
                .getSingleResult();
        third.downgradeToShort(ShortReason.DETAIL_FAILED, AnalysisStatus.NOT_REQUIRED, NOW);
        third.fixFinalVolume(NOW);
        flush();

        AdminRunDetailView detail = service.runDetail(DAY, Set.of());

        assertThat(detail.exists()).isTrue();
        assertThat(detail.mailUrl()).isEqualTo("/admin/runs/2026-12-02/mail");
        assertThat(detail.previewResendable()).isTrue();
        assertThat(detail.batchRunnable()).isFalse();
        assertThat(detail.summary().shortReasons()).isEqualTo("상세 수집 실패 1 · AI 실패 1 · 비용 한도 2");
        assertThat(detail.repos()).extracting(AdminRepoView::rank).containsExactly(1, 2, 3, 4, 5, 6, 7, 8, 9, 10);

        AdminRepoView first = detail.repos().get(0);
        assertThat(first.rankLabel()).isEqualTo("1위");
        assertThat(first.fullName()).isEqualTo("owner1/Repo1");
        assertThat(first.githubUrl()).isEqualTo("https://github.com/owner1/Repo1");
        assertThat(first.anchorId()).isEqualTo("owner1--Repo1");
        assertThat(first.volumeLabel()).isEqualTo("전체 소개");
        assertThat(first.shortReasonLabel()).isNull();
        assertThat(first.shortReasonDetail()).isNull();
        assertThat(first.analysisStatus()).isEqualTo("DONE");
        assertThat(first.aiRawOutput()).isEqualTo("{\"hook\":\"원본 1\"}");
        assertThat(first.aiFailureReason()).isNull();
        assertThat(first.cost()).isEqualTo("$0.20");
        assertThat(first.analyzedAtLabel()).isEqualTo("12/3 09:00");
        assertThat(first.inputUrl()).isEqualTo("/admin/runs/2026-12-02/repos/owner1/Repo1/input");
        assertThat(first.reanalyzeUrl()).isEqualTo("/admin/runs/2026-12-02/repos/owner1/Repo1/reanalyze");
        assertThat(first.reanalyzable()).isTrue();

        AdminRepoView detailFailed = detail.repos().get(2);
        assertThat(detailFailed.volumeLabel()).isEqualTo("짧은 소개");
        assertThat(detailFailed.shortReasonLabel()).isEqualTo("상세 수집 실패");
        assertThat(detailFailed.shortReasonDetail()).isEqualTo("README를 찾을 수 없음 (404)");
        assertThat(detailFailed.reanalyzable()).isFalse();

        AdminRepoView aiFailed = detail.repos().get(7);
        assertThat(aiFailed.shortReasonLabel()).isEqualTo("AI 실패");
        assertThat(aiFailed.shortReasonDetail()).isEqualTo("응답이 REFUSAL로 끝남");
        assertThat(aiFailed.aiFailureReason()).isEqualTo("응답이 REFUSAL로 끝남");
        assertThat(aiFailed.analysisStatus()).isEqualTo("FAILED");
        assertThat(aiFailed.cost()).isNull();
        assertThat(aiFailed.aiRawOutput()).isNull();
        assertThat(aiFailed.reanalyzable()).isTrue();

        AdminRepoView costLimit = detail.repos().get(8);
        assertThat(costLimit.shortReasonLabel()).isEqualTo("비용 한도");
        assertThat(costLimit.shortReasonDetail()).isNull();
    }

    @ParameterizedTest
    @EnumSource(DailyRunStatus.class)
    void 다시_분석은_SENT_SEND_MISSED이고_상세_수집이_성공한_레포만_가능하다(DailyRunStatus status) {
        DailyRun run = run(DAY, status);
        intro(run, 1, IntroVolume.FULL, null, "0.1");
        intro(run, 2, IntroVolume.FULL, null, "0.1");
        intro(run, 3, IntroVolume.FULL, null, "0.1");
        detail(run, repos.get(0), true, null);
        detail(run, repos.get(1), false, "GitHub 오류");
        // 3위는 상세 수집 기록 없음
        flush();

        List<AdminRepoView> views = service.runDetail(DAY, Set.of()).repos();

        boolean allowed = status == DailyRunStatus.SENT || status == DailyRunStatus.SEND_MISSED;
        assertThat(views).extracting(AdminRepoView::reanalyzable).containsExactly(allowed, false, false);
    }

    // ── BE-082 구분·새로 들어온 레포 개수·AI를 부르지 않은 이유 ──────────

    /**
     * 처음 들어온 2개(1위 전체 소개, 2위 AI 실패 짧은 소개), 다시 돌아온 2개(3위 변화 없음, 4위 변화 있어 AI 실패),
     * 계속 있는 6개(5~10위)인 SENT 날. 모든 레포의 상세 수집은 성공.
     */
    private DailyRun mixedDay(boolean withChangedReturn) {
        DailyRun run = run(DAY, DailyRunStatus.SENT);
        snapshot(run, true, 25, null);
        Introduction full = entry(run, 1, IntroVolume.FULL, EntryKind.FIRST);
        full.recordAnalysis("hook1", null, "한 줄", "쉬운 설명", null, "[]", null, NOW);
        Introduction failed = entry(run, 2, IntroVolume.FULL, EntryKind.FIRST);
        failed.failAnalysis("응답이 REFUSAL로 끝남", NOW);
        Introduction unchanged = entry(run, 3, IntroVolume.RETURN, EntryKind.RETURNED);
        unchanged.recordNoChange(null, "한 줄", NOW);
        int firstStaying = 4;
        if (withChangedReturn) {
            Introduction changed = entry(run, 4, IntroVolume.RETURN, EntryKind.RETURNED);
            changed.failAnalysis("호출 실패: Read timed out", NOW);
            firstStaying = 5;
        }
        for (int rank = firstStaying; rank <= 10; rank++) {
            entry(run, rank, IntroVolume.LINE, EntryKind.STAYING);
        }
        for (int rank = 1; rank <= 10; rank++) {
            detail(run, repos.get(rank - 1), true, null);
        }
        return run;
    }

    private Introduction entry(DailyRun run, int rank, IntroVolume planned, EntryKind kind) {
        Introduction i = new Introduction(run, repos.get(rank - 1), rank, planned, NOW);
        i.recordEntry(
                kind, DAY, kind == EntryKind.RETURNED ? 1 : null, kind == EntryKind.RETURNED ? DAY.minusDays(9) : null);
        em.persist(i);
        return i;
    }

    @Test
    void A1_행은_새로_들어온_레포를_분량별로_세고_계속_있는_레포를_따로_센다() {
        mixedDay(false);
        flush();

        AdminRunRowView row = onlyRow();

        assertThat(row.newCount()).isEqualTo(3);
        assertThat(row.fullCount()).isEqualTo(1);
        assertThat(row.returnCount()).isEqualTo(1);
        assertThat(row.shortCount()).isEqualTo(1);
        assertThat(row.stayCount()).isEqualTo(7);
        assertThat(row.shortReasons()).isEqualTo("AI 실패 1");
    }

    @Test
    void A2_레포_행은_구분과_분량과_AI를_부르지_않은_이유를_라벨로_보여_준다() {
        mixedDay(true);
        flush();

        List<AdminRepoView> views = service.runDetail(DAY, Set.of()).repos();

        AdminRepoView first = views.get(0);
        assertThat(first.kindLabel()).isEqualTo("처음 들어온 저장소");
        assertThat(first.volumeLabel()).isEqualTo("전체 소개");
        assertThat(first.skipLabel()).isNull();
        assertThat(first.reanalyzable()).isTrue();

        AdminRepoView aiFailed = views.get(1);
        assertThat(aiFailed.kindLabel()).isEqualTo("처음 들어온 저장소");
        assertThat(aiFailed.volumeLabel()).isEqualTo("짧은 소개");
        assertThat(aiFailed.skipLabel()).isNull();
        assertThat(aiFailed.reanalyzable()).isTrue();

        AdminRepoView unchanged = views.get(2);
        assertThat(unchanged.kindLabel()).isEqualTo("다시 돌아온 저장소");
        assertThat(unchanged.volumeLabel()).isEqualTo("다시 돌아온 소개");
        assertThat(unchanged.skipLabel()).isEqualTo("마지막 소개일 이후 변화가 없어 AI를 부르지 않았어요");
        assertThat(unchanged.reanalyzable()).isFalse();

        AdminRepoView changed = views.get(3);
        assertThat(changed.kindLabel()).isEqualTo("다시 돌아온 저장소");
        assertThat(changed.skipLabel()).isNull();
        assertThat(changed.reanalyzable()).isTrue();

        AdminRepoView staying = views.get(4);
        assertThat(staying.kindLabel()).isEqualTo("계속 있는 저장소");
        assertThat(staying.volumeLabel()).isEqualTo("계속 있는 저장소 한 줄");
        assertThat(staying.skipLabel()).isEqualTo("계속 있는 저장소라 AI를 부르지 않아요");
        assertThat(staying.reanalyzable()).isFalse();
    }

    @Test
    void 관리_화면의_새_라벨에는_enum_이름이_나오지_않는다() {
        mixedDay(true);
        flush();

        Set<String> names = new HashSet<>();
        for (Enum<?>[] values : List.<Enum<?>[]>of(EntryKind.values(), IntroVolume.values(), AnalysisStatus.values())) {
            for (Enum<?> value : values) {
                names.add(value.name());
            }
        }
        for (AdminRepoView view : service.runDetail(DAY, Set.of()).repos()) {
            assertThat(names).doesNotContain(view.kindLabel(), view.volumeLabel(), view.skipLabel());
        }
    }

    @Test
    void 메일_준비가_끝나지_않은_날은_미리보기를_다시_보낼_수_없다() {
        DailyRun run = run(DAY, DailyRunStatus.READY);
        intro(run, 1, IntroVolume.FULL, null, null);
        flush();

        assertThat(service.runDetail(DAY, Set.of()).previewResendable()).isFalse();
    }

    @Test
    void 행이_없는_날은_빈_상세이고_배치를_실행할_수_있다() {
        AdminRunDetailView detail = service.runDetail(DAY, Set.of());

        assertThat(detail.exists()).isFalse();
        assertThat(detail.repos()).isEmpty();
        assertThat(detail.mailUrl()).isNull();
        assertThat(detail.previewResendable()).isFalse();
        assertThat(detail.batchRunnable()).isTrue();
        AdminRunRowView summary = detail.summary();
        assertThat(summary.status()).isNull();
        assertThat(summary.statusLabel()).isEqualTo("기록 없음");
        assertThat(summary.date()).isEqualTo(DAY);
        assertThat(summary.url()).isEqualTo("/admin/runs/2026-12-02");
        assertThat(summary.collectSummary()).isEqualTo("수집 전");
        assertThat(summary.sendSummary()).isEqualTo("발송 전");
        assertThat(summary.aiCost()).isEqualTo("$0.00");
        assertThat(summary.alerts()).isEmpty();
    }

    @ParameterizedTest
    @EnumSource(DailyRunStatus.class)
    void 배치_실행_버튼은_SENT_SENDING이_아닌_지난_날짜이고_실행_중이_아닐_때만_보인다(DailyRunStatus status) {
        run(DAY, status);
        flush();

        boolean expected = status != DailyRunStatus.SENT && status != DailyRunStatus.SENDING;
        assertThat(service.runDetail(DAY, Set.of()).batchRunnable()).isEqualTo(expected);
        assertThat(service.runDetail(DAY, Set.of(DAY)).batchRunnable()).isFalse();
        assertThat(service.runDetail(DAY, Set.of(DAY)).summary().running()).isTrue();
    }

    @Test
    void 배치_실행_버튼은_오늘까지만이고_미래_날짜는_없다() {
        assertThat(service.runDetail(TODAY, Set.of()).batchRunnable()).isTrue();
        assertThat(service.runDetail(TODAY.plusDays(1), Set.of()).batchRunnable())
                .isFalse();
        assertThat(service.runDetail(TODAY, Set.of(TODAY)).batchRunnable()).isFalse();
    }

    // ── A3·A4 ─────────────────────────────────────────────────

    @Test
    void 메일_digest는_소개_행이_있는_날만_있다() {
        DailyRun run = sentDay(DAY);
        snapshotEntries(run);
        run(DAY.minusDays(1), DailyRunStatus.COLLECT_FAILED);
        flush();

        assertThat(service.mailDigest(DAY)).hasValueSatisfying(d -> {
            assertThat(d.date()).isEqualTo(DAY);
            assertThat(d.newRepos()).hasSize(10);
        });
        assertThat(service.mailDigest(DAY.minusDays(1))).isEmpty();
        assertThat(service.mailDigest(DAY.minusDays(2))).isEmpty();
    }

    private void snapshotEntries(DailyRun run) {
        TrendingSnapshot s = em.createQuery(
                        "select s from TrendingSnapshot s where s.run = :run", TrendingSnapshot.class)
                .setParameter("run", run)
                .getSingleResult();
        for (int rank = 1; rank <= 10; rank++) {
            em.persist(new TrendingEntry(s, repos.get(rank - 1), rank, "desc", "Java", 1000, 10));
        }
    }

    @Test
    void AI_입력_화면은_소개_행이_있는_레포만이고_이름은_대소문자를_가리지_않는다() {
        DailyRun run = run(DAY, DailyRunStatus.SENT);
        intro(run, 1, IntroVolume.FULL, null, null);
        flush();

        Optional<AdminAnalysisInputView> view =
                service.inputView(DAY, "OWNER1/repo1", Optional.of(new AdminPrompt("시스템", "사용자")));
        assertThat(view).hasValueSatisfying(v -> {
            assertThat(v.fullName()).isEqualTo("owner1/Repo1");
            assertThat(v.dateLabel()).isEqualTo("12월 2일 (수)");
            assertThat(v.backUrl()).isEqualTo("/admin/runs/2026-12-02#owner1--Repo1");
            assertThat(v.systemPrompt()).isEqualTo("시스템");
            assertThat(v.userPrompt()).isEqualTo("사용자");
        });
        assertThat(service.inputView(DAY, "owner1/Repo1", Optional.empty()))
                .hasValueSatisfying(v -> assertThat(v.systemPrompt()).isNull());
        assertThat(service.inputView(DAY, "owner2/Repo2", Optional.empty())).isEmpty();
        assertThat(service.inputView(DAY, "nobody/none", Optional.empty())).isEmpty();
        assertThat(service.inputView(TODAY, "owner1/Repo1", Optional.empty())).isEmpty();
    }

    // ── BE-107 AI 모델·거절 표시 (DEC-45, 02-architecture.md §6.5) ──────────

    @Test
    void A2_거절_뒤_다시_요청_모델이_쓴_행은_글을_쓴_모델과_거절을_보인다() {
        DailyRun run = run(DAY, DailyRunStatus.SENT);
        intro(run, 1, IntroVolume.FULL, null, "0.3")
                .recordModel("claude-opus-4-8", "claude-opus-5-5", "cyber", "보안 공격 방법으로 읽힐 수 있어요");
        intro(run, 2, IntroVolume.FULL, null, "0.2").recordModel("claude-opus-5-5", null, null, null);
        intro(run, 3, IntroVolume.SHORT, ShortReason.DETAIL_FAILED, null);
        flush();

        List<AdminRepoView> views = service.runDetail(DAY, Set.of()).repos();

        assertThat(views.get(0).aiModel()).isEqualTo("claude-opus-4-8");
        assertThat(views.get(0).refusal()).isEqualTo("claude-opus-5-5 거절 · cyber · 보안 공격 방법으로 읽힐 수 있어요");
        assertThat(views.get(1).aiModel()).isEqualTo("claude-opus-5-5");
        assertThat(views.get(1).refusal()).isNull();
        assertThat(views.get(2).aiModel()).isNull();
        assertThat(views.get(2).refusal()).isNull();
    }

    @Test
    void A2_분류가_없는_거절은_분류_없음이고_설명이_없으면_설명_부분이_빠진다() {
        DailyRun run = run(DAY, DailyRunStatus.SENT);
        intro(run, 1, IntroVolume.FULL, null, "0.3").recordModel("claude-opus-4-8", "claude-opus-5-5", null, "설명만 있음");
        intro(run, 2, IntroVolume.FULL, null, "0.3").recordModel("claude-opus-4-8", "claude-opus-5-5", "cyber", null);
        intro(run, 3, IntroVolume.SHORT, ShortReason.AI_FAILED, "0.1")
                .recordModel("claude-opus-4-8", "claude-opus-5-5", null, null);
        flush();

        List<AdminRepoView> views = service.runDetail(DAY, Set.of()).repos();

        assertThat(views)
                .extracting(AdminRepoView::refusal)
                .containsExactly(
                        "claude-opus-5-5 거절 · 분류 없음 · 설명만 있음",
                        "claude-opus-5-5 거절 · cyber",
                        "claude-opus-5-5 거절 · 분류 없음");
    }

    @Test
    void 확인_화면_값() {
        var confirm = service.confirm(DAY);
        assertThat(confirm.dateLabel()).isEqualTo("12월 2일 (수)");
        assertThat(confirm.dateValue()).isEqualTo("2026-12-02");
        assertThat(confirm.actionUrl()).isEqualTo("/admin/batch");
        assertThat(confirm.cancelUrl()).isEqualTo("/admin/runs/2026-12-02");
    }
}
