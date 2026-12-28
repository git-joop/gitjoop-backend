package com.gitjoop.core.archive;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import com.gitjoop.core.digest.DigestAssembler;
import com.gitjoop.core.digest.DigestLoader;
import com.gitjoop.core.digest.DigestService;
import com.gitjoop.core.intro.EntryKind;
import com.gitjoop.core.intro.IntroVolume;
import com.gitjoop.core.intro.Introduction;
import com.gitjoop.core.repo.Release;
import com.gitjoop.core.repo.Repo;
import com.gitjoop.core.repoimage.RepoImageQuery;
import com.gitjoop.core.run.DailyRun;
import com.gitjoop.core.run.DailyRunStatus;
import com.gitjoop.core.testsupport.DatabaseCleaner;
import com.gitjoop.core.testsupport.IntroductionBuilder;
import com.gitjoop.core.testsupport.PostgresContainerConfiguration;
import com.gitjoop.core.trending.TrendingEntry;
import com.gitjoop.core.trending.TrendingPeriod;
import com.gitjoop.core.trending.TrendingSnapshot;
import com.gitjoop.core.view.ArchiveItemView;
import com.gitjoop.core.view.ArchiveListView;
import com.gitjoop.core.view.ArchiveMonthLinkView;
import com.gitjoop.core.view.ArchiveMonthView;
import com.gitjoop.core.view.CardKind;
import com.gitjoop.core.view.DigestView;
import com.gitjoop.core.view.HomePreviewView;
import com.gitjoop.core.view.IntroLogView;
import com.gitjoop.core.view.RepoCardView;
import com.gitjoop.core.view.RepoPageView;
import com.gitjoop.core.view.SiteView;
import jakarta.persistence.EntityManager;
import java.lang.reflect.RecordComponent;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * 수용 기준: 공개된 날(SENT, 미리보기 포함)만 조회되고 목록은 최신순이다.
 * 레포 상세는 공개된 날의 소개 이력과 가장 최근 전체 소개를 담고, 공개된 소개가 없으면 "없음"이다.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({
    PostgresContainerConfiguration.class,
    ArchiveQueryServiceTest.Beans.class,
    DigestLoader.class,
    DigestAssembler.class,
    DigestService.class,
    RepoImageQuery.class,
    RepoPageQuery.class,
    HomePreviewQuery.class,
    ArchiveQueryService.class
})
class ArchiveQueryServiceTest {

    private static final ZoneId KST = ZoneId.of("Asia/Seoul");
    private static final Instant NOW = Instant.parse("2026-11-29T00:00:00Z");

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
    JdbcTemplate jdbc;

    @Autowired
    ArchiveQueryService service;

    private final Map<LocalDate, TrendingSnapshot> snapshots = new HashMap<>();
    private Repo a;
    private Repo b;
    private Repo c;
    private Repo d;

    private static LocalDate nov(int day) {
        return LocalDate.of(2026, 11, day);
    }

    private DailyRun run(int day, DailyRunStatus status, Boolean preview) {
        DailyRun run = new DailyRun(nov(day), status, NOW);
        run.setPreview(preview);
        em.persist(run);
        TrendingSnapshot snapshot = new TrendingSnapshot(run, TrendingPeriod.DAILY, true, 25, NOW);
        em.persist(snapshot);
        snapshots.put(nov(day), snapshot);
        return run;
    }

    private Repo repo(String name, Instant createdAt) {
        Repo repo = new Repo("o", name, nov(1), NOW);
        repo.setGithubCreatedAt(createdAt);
        em.persist(repo);
        return repo;
    }

    private Introduction intro(
            DailyRun run,
            Repo repo,
            int rank,
            IntroVolume volume,
            boolean top10,
            boolean noPreviousRank,
            int todayStars,
            int totalStars) {
        em.persist(
                new TrendingEntry(snapshots.get(run.getRunDate()), repo, rank, "desc", "Java", totalStars, todayStars));
        IntroductionBuilder i = IntroductionBuilder.introduction(run, repo, rank, volume, NOW)
                .top10(top10)
                .previousRank(noPreviousRank ? null : rank + 1)
                .with(x -> x.fixFinalVolume(NOW));
        if (volume == IntroVolume.FULL) {
            i.hook(repo.getName() + " hook " + run.getRunDate()).oneLiner("한 줄").detail("자세한 분석");
        }
        return i.save(em);
    }

    @BeforeEach
    void setUp() {
        // DB 컨테이너는 다른 테스트 컨텍스트와 함께 쓰므로(TE-009) 남은 행을 비운다. 테스트 트랜잭션과 함께 되돌려진다.
        new DatabaseCleaner(jdbc).clean();
        a = repo("a", Instant.parse("2022-03-01T00:00:00Z"));
        b = repo("b", null);
        c = repo("c", null);
        d = repo("d", null);

        // 11/20 미리보기로 보낸 날: 공개
        DailyRun d20 = run(20, DailyRunStatus.SENT, true);
        intro(d20, a, 1, IntroVolume.FULL, true, true, 100, 900);

        // 공개되지 않는 날들
        run(21, DailyRunStatus.COLLECT_FAILED, null);
        run(22, DailyRunStatus.MISSED, null);
        DailyRun d23 = run(23, DailyRunStatus.SEND_MISSED, false);
        intro(d23, a, 1, IntroVolume.FULL, true, false, 1, 1);
        intro(d23, c, 2, IntroVolume.FULL, true, true, 1, 1);

        // 11/24 정식 발송: B 전체 소개(근거 있음), A 계속 머무는 레포
        DailyRun d24 = run(24, DailyRunStatus.SENT, false);
        Introduction b24 = intro(d24, b, 1, IntroVolume.FULL, true, false, 3020, 12_400);
        IntroductionBuilder.saved(b24)
                .reason("v2.0이 나왔어요")
                .evidenceIds("[\"release:v2.0.0\",\"readme\"]")
                .save(em);
        em.persist(new Release(b, "v2.0.0", "v2.0.0", "notes", null, Instant.parse("2026-11-23T16:00:00Z"), NOW));
        intro(d24, a, 3, IntroVolume.SHORT, true, false, 50, 950);

        // 11/25 정식 발송: B 짧은 소개(1위), A 전체 소개, D 짧은 소개. A는 final_volume 없이 현재 분량만
        DailyRun d25 = run(25, DailyRunStatus.SENT, false);
        intro(d25, b, 1, IntroVolume.SHORT, true, false, 2000, 13_000);
        Introduction a25 = intro(d25, a, 2, IntroVolume.FULL, true, false, 812, 45_200);
        IntroductionBuilder.saved(a25).finalVolume(null).save(em);
        intro(d25, d, 9, IntroVolume.SHORT, true, false, 410, 5678);

        // 11/26 진행 중: 공개 안 됨
        DailyRun d26 = run(26, DailyRunStatus.ANALYZING, null);
        intro(d26, a, 1, IntroVolume.FULL, true, false, 1, 1);
        intro(d26, c, 2, IntroVolume.FULL, true, false, 1, 1);

        em.flush();
        em.clear();
    }

    @Test
    void 공개된_날만_조회되고_미리보기로_보낸_날도_조회된다() {
        assertThat(service.digest(nov(20))).get().satisfies(dg -> {
            assertThat(dg.preview()).isTrue();
            assertThat(dg.newRepos()).extracting(RepoCardView::fullName).containsExactly("o/a");
        });
        assertThat(service.digest(nov(24))).isPresent();
        assertThat(service.digest(nov(25))).isPresent();

        assertThat(service.digest(nov(21))).as("COLLECT_FAILED").isEmpty();
        assertThat(service.digest(nov(22))).as("MISSED").isEmpty();
        assertThat(service.digest(nov(23))).as("SEND_MISSED").isEmpty();
        assertThat(service.digest(nov(26))).as("진행 중").isEmpty();
        assertThat(service.digest(nov(27))).as("없는 날").isEmpty();
    }

    @Test
    void 아카이브_목록은_공개된_날만_최신순() {
        ArchiveListView archive = service.archive(null);

        assertThat(days(archive)).extracting(ArchiveItemView::date).containsExactly(nov(25), nov(24), nov(20));
        ArchiveItemView item24 = days(archive).get(1);
        assertThat(item24.dateLabel()).isEqualTo("11월 24일 (화)");
        assertThat(item24.url()).isEqualTo("/archive/2026-11-24");
        assertThat(item24.headline()).isEqualTo("b hook 2026-11-24");
        assertThat(item24.countLabel()).isEqualTo("새 저장소 2개");
        assertThat(days(archive).getFirst().headline()).isEqualTo("오늘의 새 저장소: o/b");
    }

    @Test
    void 첫_화면은_가장_최근_공개된_날() {
        assertThat(service.home())
                .get()
                .extracting(HomePreviewView::pageUrl)
                .isEqualTo("https://gitjoop.test/archive/" + nov(25));
    }

    @Test
    void 날짜별_digest는_그날_Trending_값과_근거_문구와_릴리스를_쓴다() {
        DigestView d24 = service.digest(nov(24)).orElseThrow();
        assertThat(d24.subject()).isEqualTo("[깃줍] 11/24 오늘 주운 저장소 2개");
        RepoCardView b24 = d24.newRepos().getFirst();
        assertThat(b24.kind()).isEqualTo(CardKind.FULL);
        assertThat(b24.todayStars()).isEqualTo("+3,020");
        assertThat(b24.totalStars()).isEqualTo("12.4k");
        assertThat(b24.reason()).isEqualTo("v2.0이 나왔어요");
        assertThat(b24.evidenceText()).isEqualTo("v2.0.0 릴리스 (11/24), README 업데이트");
        assertThat(d24.newRepos()).extracting(RepoCardView::fullName).containsExactly("o/b", "o/a");
        assertThat(d24.newRepos()).extracting(RepoCardView::kind).containsExactly(CardKind.FULL, CardKind.SHORT);

        DigestView d25 = service.digest(nov(25)).orElseThrow();
        assertThat(d25.newRepos()).extracting(RepoCardView::fullName).containsExactly("o/b", "o/a", "o/d");
        assertThat(d25.newRepos())
                .extracting(RepoCardView::kind)
                .containsExactly(CardKind.SHORT, CardKind.FULL, CardKind.SHORT);
        RepoCardView a25 = d25.newRepos().get(1);
        assertThat(a25.hook()).as("final_volume이 없으면 현재 분량").isEqualTo("a hook 2026-11-25");
        assertThat(a25.ageLabel()).isEqualTo("4년 차");
    }

    @Test
    void 레포_상세는_공개된_날의_이력과_가장_최근_전체_소개를_담는다() {
        RepoPageView page = service.repoPage("o", "a", null).orElseThrow();

        assertThat(page.fullName()).isEqualTo("o/a");
        assertThat(page.githubUrl()).isEqualTo("https://github.com/o/a");
        assertThat(page.info().starsLabel()).isEqualTo("45,200");
        assertThat(page.log())
                .extracting(IntroLogView::dateLabel)
                .containsExactly("2026년 11월 25일", "2026년 11월 24일", "2026년 11월 20일");
        assertThat(page.log()).extracting(IntroLogView::shortOnly).containsExactly(false, true, false);
        assertThat(page.log()).extracting(IntroLogView::rankLabel).containsExactly("2위", "3위", "1위");
        assertThat(page.log().getFirst().dayUrl()).isEqualTo("/archive/2026-11-25#o--a");
        assertThat(page.intro()).isNotNull();
        assertThat(page.intro().card().kind()).isEqualTo(CardKind.FULL);
        assertThat(page.intro().card().hook()).isEqualTo("a hook 2026-11-25");
        assertThat(page.intro().card().todayStars()).isEqualTo("+812");
        assertThat(page.intro().dayNote()).isEqualTo("11월 25일에 쓴 글이에요.");
    }

    /** W9 조립과 W10 "가장 최근 소개"가 같은 detailView를 낸다 (BE-044). */
    @Test
    void 자세한_분석_새_형식은_날짜별_화면과_레포_상세가_같다() {
        jdbc.update(
                "update introduction set detail_doc = ?, detail = ? where repo_id = ? and rank = 2",
                """
                {"version":1,"sections":[{"title":"어떤 프로젝트인가요","paragraphs":["**a**는 `b`"],"flow":null},
                {"title":"어떻게 쓰나요","paragraphs":["p"],"flow":[{"name":"설치","description":"`i`"},
                {"name":"실행","description":"r"},{"name":"확인","description":"c"}]}]}""",
                "줄글",
                a.getId());

        RepoCardView w9 = service.digest(nov(25)).orElseThrow().newRepos().get(1);
        RepoCardView w10 =
                service.repoPage("o", "a", null).orElseThrow().intro().card();

        assertThat(w9.fullName()).isEqualTo("o/a");
        assertThat(w9.detailView()).isNotNull();
        assertThat(w9.detail()).isNull();
        assertThat(w9.detailView().sections()).hasSize(2);
        assertThat(w10).isNotNull();
        assertThat(w10.detailView()).isEqualTo(w9.detailView());
        assertThat(w10.detail()).isNull();
    }

    @Test
    void 레포_상세는_나이를_보여_주지_않고_카드의_나이는_그날_기준이다() {
        Repo young = repo("young", Instant.parse("2026-10-27T15:30:00Z")); // 10/28 00:30 KST
        DailyRun d27 = run(27, DailyRunStatus.SENT, false);
        intro(d27, young, 1, IntroVolume.FULL, true, false, 10, 100);
        em.flush();
        em.clear();

        RepoPageView page = service.repoPage("o", "young", null).orElseThrow();

        assertThat(page.intro().dayNote()).isEqualTo("11월 27일에 쓴 글이에요.");
        assertThat(page.intro().card().ageLabel()).as("카드는 그날 기준").isEqualTo("생긴 지 30일");
        assertThat(Arrays.stream(RepoPageView.class.getRecordComponents()).map(RecordComponent::getName))
                .as("W10은 레포 나이를 보여 주지 않는다(F-013)")
                .doesNotContain("ageLabel");
    }

    @Test
    void 전체_소개가_없는_레포는_이력만_있다() {
        RepoPageView page = service.repoPage("o", "d", null).orElseThrow();
        assertThat(page.intro()).isNull();
        assertThat(page.log()).extracting(IntroLogView::shortOnly).containsExactly(true);
        assertThat(page.log()).extracting(IntroLogView::line).containsOnlyNulls();
    }

    @Test
    void 공개된_소개가_없으면_없음() {
        assertThat(service.repoPage("o", "c", null)).as("공개되지 않은 날에만 소개됨").isEmpty();
        assertThat(service.repoPage("o", "nope", null)).as("모르는 레포").isEmpty();
    }

    @Test
    void 레포_이름은_대소문자를_구분하지_않는다() {
        assertThat(service.repoPage("O", "A", null))
                .get()
                .extracting(RepoPageView::fullName)
                .isEqualTo("o/a");
    }

    /** owner가 이름의 대소문자만 바꿔 레포 행이 2개가 된 경우: 결과가 정해진다. */
    @Test
    void 대소문자만_다른_레포가_여럿이면_같은_이름_다음은_나중에_만든_행() {
        Repo upper = repo("A", null);
        DailyRun d27 = run(27, DailyRunStatus.SENT, false);
        intro(d27, upper, 1, IntroVolume.FULL, true, true, 10, 46_000);
        em.flush();
        em.clear();

        assertThat(service.repoPage("o", "a", null))
                .get()
                .extracting(RepoPageView::fullName)
                .as("똑같은 이름")
                .isEqualTo("o/a");
        assertThat(service.repoPage("o", "A", null))
                .get()
                .extracting(RepoPageView::fullName)
                .as("똑같은 이름")
                .isEqualTo("o/A");
        assertThat(service.repoPage("O", "A", null))
                .get()
                .extracting(RepoPageView::fullName)
                .as("나중에 만든 행")
                .isEqualTo("o/A");
    }

    /** 수용 기준: W10은 가장 최근 공개된 날(이 레포가 Trending에 있었던 SENT 날)의 총 스타를 쓴다. */
    @Test
    void 총_스타는_소개_없이_Trending에만_있던_공개일의_값도_쓴다() {
        // 11/27 정식 발송: A는 Trending 20위에 있지만 소개 행 없음(탑10 밖, 새 레포 아님)
        DailyRun d27 = run(27, DailyRunStatus.SENT, false);
        em.persist(new TrendingEntry(snapshots.get(d27.getRunDate()), a, 20, "desc", "Java", 47_000, 30));
        // 11/28 진행 중: A가 Trending에 있지만 공개 안 됨 → 쓰지 않음
        run(28, DailyRunStatus.ANALYZING, null);
        em.persist(new TrendingEntry(snapshots.get(nov(28)), a, 5, "desc", "Java", 99_000, 900));
        em.flush();
        em.clear();

        RepoPageView page = service.repoPage("o", "a", null).orElseThrow();
        assertThat(page.info().starsLabel()).isEqualTo("47,000");
        assertThat(page.info().starsAsOfLabel()).isEqualTo("2026년 11월 27일 기준");
        assertThat(page.log())
                .extracting(IntroLogView::dateLabel)
                .as("이력은 소개 행만")
                .containsExactly("2026년 11월 25일", "2026년 11월 24일", "2026년 11월 20일");
    }

    @Test
    void 총_스타는_공개된_날의_Trending에_없으면_없음() {
        // E는 공개된 날에 소개됐지만 그날 Trending 행이 없음(비정상 데이터)
        Repo e = repo("e", null);
        DailyRun d27 = run(27, DailyRunStatus.SENT, false);
        Introduction i = new Introduction(d27, e, 3, IntroVolume.SHORT, NOW);
        i.setTop10(true);
        em.persist(i);
        em.flush();
        em.clear();

        assertThat(service.repoPage("o", "e", null))
                .get()
                .extracting(p -> p.info().starsLabel())
                .isNull();
    }

    /** 06 §6-2(BE-081): 미리보기 문구는 새로 들어온 레포 중 가장 높은 순위 행 기준이다. 전에는 Trending 1위 이름을 썼다. */
    @Test
    void 미리보기_문구는_Trending_1위가_실리지_않은_날에도_새로_들어온_레포_중_최고_순위_hook을_쓴다() {
        // 11/27: Trending 1위 Z는 소개 행이 없고(비정상), 2위 A만 hook과 함께 실림
        Repo z = repo("z", null);
        DailyRun d27 = run(27, DailyRunStatus.SENT, false);
        em.persist(new TrendingEntry(snapshots.get(d27.getRunDate()), z, 1, "desc", "Java", 10, 1));
        intro(d27, a, 2, IntroVolume.FULL, true, false, 10, 46_000);
        em.flush();
        em.clear();

        assertThat(service.digest(nov(27)))
                .get()
                .extracting(DigestView::preheader)
                .isEqualTo("a hook 2026-11-27");
    }

    // ── 새로 들어온 레포 / 계속 있는 레포 (BE-081) ─────────────────

    private DailyRun stayingOnlyDay(int day) {
        DailyRun run = run(day, DailyRunStatus.SENT, false);
        intro(run, a, 1, IntroVolume.LINE, true, false, 1, 1).recordEntry(EntryKind.STAYING, nov(day - 1), null, null);
        intro(run, b, 2, IntroVolume.LINE, true, false, 1, 1).recordEntry(EntryKind.STAYING, nov(day - 2), null, null);
        return run;
    }

    @Test
    void 첫_화면은_새로_들어온_레포가_있는_가장_최근_공개된_날이다() {
        stayingOnlyDay(27);
        em.flush();
        em.clear();

        assertThat(service.home())
                .get()
                .extracting(HomePreviewView::pageUrl)
                .isEqualTo("https://gitjoop.test/archive/" + nov(25));
    }

    @Test
    void 새로_들어온_레포가_있는_공개된_날이_없으면_첫_화면_미리보기가_없다() {
        new DatabaseCleaner(jdbc).clean();
        a = repo("a", null);
        b = repo("b", null);
        stayingOnlyDay(27);
        em.flush();
        em.clear();

        assertThat(service.home()).isEmpty();
    }

    @Test
    void 날짜별_목록은_새로_들어온_레포_수와_미리보기_문구를_새_규칙으로_만든다() {
        stayingOnlyDay(27);
        DailyRun d28 = run(28, DailyRunStatus.SENT, false);
        intro(d28, a, 1, IntroVolume.LINE, true, false, 1, 1).recordEntry(EntryKind.STAYING, nov(27), null, null);
        intro(d28, b, 2, IntroVolume.SHORT, true, true, 1, 1);
        Introduction back = intro(d28, c, 3, IntroVolume.FULL, true, true, 1, 1);
        back.recordEntry(EntryKind.RETURNED, nov(28), 1, null);
        em.flush();
        em.clear();

        List<ArchiveItemView> items = days(service.archive(null));

        assertThat(items.get(0).date()).isEqualTo(nov(28));
        assertThat(items.get(0).countLabel()).isEqualTo("새 저장소 2개");
        assertThat(items.get(0).headline()).as("최고 순위 새 레포가 짧은 소개").isEqualTo("오늘의 새 저장소: o/b");
        assertThat(items.get(1).date()).isEqualTo(nov(27));
        assertThat(items.get(1).countLabel()).isEqualTo("새 저장소 없음");
        assertThat(items.get(1).headline()).isEqualTo("오늘 탑10은 모두 계속 있던 저장소예요");
        assertThat(items.get(2).countLabel()).isEqualTo("새 저장소 3개");
        for (ArchiveItemView item : items) {
            DigestView digest = service.digest(item.date()).orElseThrow();
            assertThat(item.headline()).as("digest와 같은 문구 %s", item.date()).isEqualTo(digest.preheader());
        }
    }

    private static List<ArchiveItemView> days(ArchiveListView archive) {
        return archive.months().stream()
                .flatMap(month -> month.items().stream())
                .toList();
    }

    private void publicDay(LocalDate date, EntryKind kind) {
        DailyRun run = new DailyRun(date, DailyRunStatus.SENT, NOW);
        em.persist(run);
        TrendingSnapshot snapshot = new TrendingSnapshot(run, TrendingPeriod.DAILY, true, 25, NOW);
        em.persist(snapshot);
        snapshots.put(date, snapshot);
        intro(run, a, 1, IntroVolume.LINE, true, false, 1, 1).recordEntry(kind, date, null, null);
    }

    @Test
    void 날짜별_목록은_달마다_최신순으로_묶고_해가_바뀌면_다른_달이다() {
        publicDay(LocalDate.of(2026, 12, 8), EntryKind.FIRST);
        publicDay(LocalDate.of(2026, 12, 17), EntryKind.STAYING);
        publicDay(LocalDate.of(2027, 1, 1), EntryKind.STAYING);
        publicDay(LocalDate.of(2025, 12, 31), EntryKind.RETURNED);
        em.flush();
        em.clear();

        ArchiveListView archive = service.archive(null);

        assertThat(archive.months()).extracting(ArchiveMonthView::label).containsExactly("2027년 1월", "2026년 12월");
        assertThat(archive.months().get(1).items())
                .extracting(ArchiveItemView::date, ArchiveItemView::dayLabel, ArchiveItemView::weekdayLabel)
                .containsExactly(
                        tuple(LocalDate.of(2026, 12, 17), "17", "목"), tuple(LocalDate.of(2026, 12, 8), "8", "화"));
        ArchiveListView november = service.archive("2026-11");
        assertThat(november.months()).extracting(ArchiveMonthView::label).containsExactly("2026년 11월");
        assertThat(days(november)).extracting(ArchiveItemView::date).containsExactly(nov(25), nov(24), nov(20));
        ArchiveListView lastYear = service.archive("2025-12");
        assertThat(lastYear.months()).extracting(ArchiveMonthView::label).containsExactly("2025년 12월");
        assertThat(days(lastYear)).extracting(ArchiveItemView::date).containsExactly(LocalDate.of(2025, 12, 31));
        assertThat(days(archive))
                .extracting(ArchiveItemView::date)
                .containsExactly(LocalDate.of(2027, 1, 1), LocalDate.of(2026, 12, 17), LocalDate.of(2026, 12, 8));
        assertThat(days(archive))
                .filteredOn(ArchiveItemView::latest)
                .extracting(ArchiveItemView::date)
                .containsExactly(LocalDate.of(2027, 1, 1));
        assertThat(days(archive))
                .filteredOn(i -> !i.hasNew())
                .extracting(ArchiveItemView::date)
                .containsExactly(LocalDate.of(2027, 1, 1), LocalDate.of(2026, 12, 17));
    }

    @Test
    void 공개된_날이_없으면_달이_없다() {
        new DatabaseCleaner(jdbc).clean();

        assertThat(service.archive(null).months()).isEmpty();
    }

    @Test
    void 계속_있는_레포_한_줄로만_공개된_레포는_레포_상세가_없다() {
        Repo e = repo("e", null);
        DailyRun d27 = stayingOnlyDay(27);
        intro(d27, e, 3, IntroVolume.LINE, true, false, 1, 1).recordEntry(EntryKind.STAYING, nov(20), null, null);
        em.flush();
        em.clear();

        assertThat(service.repoPage("o", "e", null)).isEmpty();
    }

    /** BE-101: 꾸밈 기호는 화면 값을 만들 때만 지우고 DB 값은 AI가 준 글 그대로다 (02-architecture.md §6.3). */
    @Test
    void 꾸밈_기호는_그날_제목과_카드에서_지워지고_DB_값은_그대로다() {
        DailyRun d28 = run(28, DailyRunStatus.SENT, false);
        em.persist(new TrendingEntry(snapshots.get(nov(28)), a, 1, "desc", "Java", 1, 1));
        Introduction saved = IntroductionBuilder.introduction(d28, a, 1, IntroVolume.FULL, NOW)
                .with(x -> x.fixFinalVolume(NOW))
                .top10(true)
                .hook("**Codex** hook `plugins`")
                .oneLiner("**Codex** 한 줄 `plugins`")
                .easyExplanation("**Codex** 쉽게 `plugins`")
                .reason("**Codex** 이유 `plugins`")
                .save(em);
        em.flush();
        em.clear();

        DigestView digest = service.digest(nov(28)).orElseThrow();
        RepoCardView card = digest.newRepos().getFirst();
        assertThat(List.of(card.hook(), card.oneLiner(), card.easyExplanation(), card.reason()))
                .containsExactly("Codex hook plugins", "Codex 한 줄 plugins", "Codex 쉽게 plugins", "Codex 이유 plugins");
        assertThat(digest.preheader()).isEqualTo("Codex hook plugins");
        assertThat(days(service.archive(null)).getFirst().headline()).isEqualTo("Codex hook plugins");

        em.flush();
        assertThat(jdbc.queryForMap(
                        "select hook, one_liner, easy_explanation, reason from introduction where id = ?",
                        saved.getId()))
                .containsEntry("hook", "**Codex** hook `plugins`")
                .containsEntry("one_liner", "**Codex** 한 줄 `plugins`")
                .containsEntry("easy_explanation", "**Codex** 쉽게 `plugins`")
                .containsEntry("reason", "**Codex** 이유 `plugins`");
    }

    // ── 한 달씩 (BE-142, F-011, DEC-58) ───────────────────────────────

    private static ArchiveMonthLinkView link(int year, int month) {
        return new ArchiveMonthLinkView(
                year + "년 " + month + "월", "/archive/dates?month=%d-%02d".formatted(year, month));
    }

    private static List<String> labels(ArchiveListView archive) {
        return archive.months().stream().map(ArchiveMonthView::label).toList();
    }

    /** 공개된 날이 이것뿐인 상태로 만든다. */
    private void onlyPublicDays(LocalDate... dates) {
        new DatabaseCleaner(jdbc).clean();
        em.clear();
        snapshots.clear();
        a = repo("a", null);
        for (LocalDate date : dates) {
            publicDay(date, EntryKind.FIRST);
        }
        em.flush();
        em.clear();
    }

    /** 메일이 있는 달: 12월(1일·31일), 11월(1일·30일), 9월(30일). */
    private void decemberNovemberSeptember() {
        onlyPublicDays(
                LocalDate.of(2026, 9, 30), nov(1), nov(30), LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31));
    }

    @Test
    void 처음_화면은_최근_2개_달이고_메일이_없는_달을_건너뛴_이전_달만_있다() {
        decemberNovemberSeptember();

        ArchiveListView first = service.archive(null);

        assertThat(labels(first)).containsExactly("2026년 12월", "2026년 11월");
        assertThat(days(first))
                .extracting(ArchiveItemView::date)
                .containsExactly(LocalDate.of(2026, 12, 31), LocalDate.of(2026, 12, 1), nov(30), nov(1));
        assertThat(first.selectedMonth()).isNull();
        assertThat(first.olderMonth()).isEqualTo(link(2026, 9));
        assertThat(first.newerMonth()).isNull();
        assertThat(first.repoArchiveUrl()).isEqualTo("/archive");
    }

    @Test
    void 처음_화면의_2개_달은_메일이_없는_달을_사이에_둘_수_있다() {
        onlyPublicDays(LocalDate.of(2026, 7, 1), LocalDate.of(2026, 9, 30), LocalDate.of(2026, 12, 1));

        ArchiveListView first = service.archive(null);

        assertThat(labels(first)).containsExactly("2026년 12월", "2026년 9월");
        assertThat(first.olderMonth()).isEqualTo(link(2026, 7));
    }

    @Test
    void 달을_고르면_그_달만_있고_이전_달과_다음_달은_메일이_있는_가장_가까운_달이다() {
        decemberNovemberSeptember();

        ArchiveListView november = service.archive("2026-11");
        assertThat(labels(november)).containsExactly("2026년 11월");
        assertThat(days(november)).extracting(ArchiveItemView::date).containsExactly(nov(30), nov(1));
        assertThat(november.selectedMonth()).isEqualTo("2026년 11월");
        assertThat(november.olderMonth()).isEqualTo(link(2026, 9));
        assertThat(november.newerMonth()).isEqualTo(link(2026, 12));

        ArchiveListView september = service.archive("2026-09");
        assertThat(labels(september)).containsExactly("2026년 9월");
        assertThat(september.selectedMonth()).isEqualTo("2026년 9월");
        assertThat(september.olderMonth()).isNull();
        assertThat(september.newerMonth()).isEqualTo(link(2026, 11));

        ArchiveListView december = service.archive("2026-12");
        assertThat(labels(december)).containsExactly("2026년 12월");
        assertThat(december.selectedMonth()).isEqualTo("2026년 12월");
        assertThat(december.olderMonth()).isEqualTo(link(2026, 11));
        assertThat(december.newerMonth()).isNull();
    }

    @Test
    void 해가_바뀌어도_이전_달과_다음_달이_이어진다() {
        onlyPublicDays(nov(30), LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31), LocalDate.of(2027, 1, 1));

        ArchiveListView first = service.archive(null);
        assertThat(labels(first)).containsExactly("2027년 1월", "2026년 12월");
        assertThat(first.olderMonth()).isEqualTo(link(2026, 11));

        ArchiveListView december = service.archive("2026-12");
        assertThat(days(december))
                .extracting(ArchiveItemView::date)
                .containsExactly(LocalDate.of(2026, 12, 31), LocalDate.of(2026, 12, 1));
        assertThat(december.newerMonth()).isEqualTo(link(2027, 1));

        ArchiveListView january = service.archive("2027-01");
        assertThat(days(january)).extracting(ArchiveItemView::date).containsExactly(LocalDate.of(2027, 1, 1));
        assertThat(january.olderMonth()).isEqualTo(link(2026, 12));
        assertThat(january.newerMonth()).isNull();
    }

    @Test
    void 메일이_있는_달이_1개면_두_링크가_모두_없다() {
        for (String month : Arrays.asList(null, "2026-11")) {
            ArchiveListView archive = service.archive(month);
            assertThat(labels(archive)).containsExactly("2026년 11월");
            assertThat(archive.olderMonth()).isNull();
            assertThat(archive.newerMonth()).isNull();
        }
    }

    @Test
    void 메일이_하나도_없으면_달을_골라도_빈_목록이고_링크가_없다() {
        onlyPublicDays();

        for (String month : Arrays.asList(null, "2026-11", "abc")) {
            assertThat(service.archive(month)).isEqualTo(new ArchiveListView(List.of(), null, null, null, "/archive"));
        }
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(
            strings = {
                "",
                " ",
                "2026-10",
                "2026-13",
                "2026-00",
                "2026-1",
                "2026-9",
                "abc",
                "2027-01",
                "9999-12",
                "202611",
                "2026-11-01",
                " 2026-11",
                "2026-11 ",
                "+2026-11",
                "-2026-11",
                "+12026-11",
                "2026/11",
                "２０２６-11",
                "2026-11,2026-12",
                "99999999999999999999-11",
                "\0"
            })
    void 형식이_틀리거나_메일이_없는_달은_처음_화면과_같다(@Nullable String month) {
        decemberNovemberSeptember();

        assertThat(service.archive(month)).isEqualTo(service.archive(null));
        assertThat(service.archive(month).selectedMonth()).isNull();
    }

    @Test
    void 가장_최근_날_표시는_그날이_든_화면에만_있다() {
        decemberNovemberSeptember();
        LocalDate latest = LocalDate.of(2026, 12, 31);

        for (String month : Arrays.asList(null, "2026-12", "abc")) {
            assertThat(days(service.archive(month)))
                    .filteredOn(ArchiveItemView::latest)
                    .extracting(ArchiveItemView::date)
                    .containsExactly(latest);
        }
        for (String month : List.of("2026-11", "2026-09")) {
            assertThat(days(service.archive(month))).noneMatch(ArchiveItemView::latest);
        }
    }

    @Test
    void 공개되지_않은_날은_목록에도_달_링크에도_나오지_않는다() {
        onlyPublicDays(nov(20), LocalDate.of(2026, 9, 30));
        em.persist(new DailyRun(LocalDate.of(2026, 8, 31), DailyRunStatus.SEND_MISSED, NOW));
        em.persist(new DailyRun(LocalDate.of(2026, 10, 15), DailyRunStatus.COLLECT_FAILED, NOW));
        em.persist(new DailyRun(nov(21), DailyRunStatus.ANALYZING, NOW));
        em.persist(new DailyRun(LocalDate.of(2026, 12, 1), DailyRunStatus.READY, NOW));
        em.flush();
        em.clear();

        ArchiveListView first = service.archive(null);
        assertThat(days(first)).extracting(ArchiveItemView::date).containsExactly(nov(20), LocalDate.of(2026, 9, 30));
        assertThat(days(first).getFirst().latest()).isTrue();
        assertThat(first.olderMonth()).isNull();

        ArchiveListView november = service.archive("2026-11");
        assertThat(days(november)).extracting(ArchiveItemView::date).containsExactly(nov(20));
        assertThat(november.olderMonth()).isEqualTo(link(2026, 9));
        assertThat(november.newerMonth()).isNull();
        assertThat(service.archive("2026-09").olderMonth()).isNull();

        for (String hidden : List.of("2026-12", "2026-10", "2026-08")) {
            assertThat(service.archive(hidden)).as(hidden).isEqualTo(first);
        }
    }
}
