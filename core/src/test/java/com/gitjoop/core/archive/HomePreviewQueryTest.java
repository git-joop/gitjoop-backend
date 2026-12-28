package com.gitjoop.core.archive;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.core.digest.DigestAssembler;
import com.gitjoop.core.digest.DigestLoader;
import com.gitjoop.core.intro.EntryKind;
import com.gitjoop.core.intro.IntroVolume;
import com.gitjoop.core.intro.IntroductionRepository;
import com.gitjoop.core.repo.Repo;
import com.gitjoop.core.run.DailyRun;
import com.gitjoop.core.run.DailyRunStatus;
import com.gitjoop.core.testsupport.DatabaseCleaner;
import com.gitjoop.core.testsupport.IntroductionBuilder;
import com.gitjoop.core.testsupport.PostgresContainerConfiguration;
import com.gitjoop.core.trending.TrendingEntry;
import com.gitjoop.core.trending.TrendingPeriod;
import com.gitjoop.core.trending.TrendingSnapshot;
import com.gitjoop.core.view.HomePreviewView;
import com.gitjoop.core.view.HomeRepoView;
import com.gitjoop.core.view.SiteView;
import jakarta.persistence.EntityManager;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Stream;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

/** BE-104 수용 기준: 첫 화면 값 조회 (02-architecture.md §6.3 "latest"). */
@DataJpaTest(properties = "spring.jpa.properties.hibernate.generate_statistics=true")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({
    PostgresContainerConfiguration.class,
    HomePreviewQueryTest.Beans.class,
    DigestLoader.class,
    DigestAssembler.class
})
class HomePreviewQueryTest {

    private static final ZoneId KST = ZoneId.of("Asia/Seoul");
    private static final Instant NOW = Instant.parse("2026-11-24T23:00:00Z");
    private static final LocalDate DAY = LocalDate.of(2026, 11, 25);
    private static final String NO_HOOK = "소개 글을 준비하지 못했어요";

    @TestConfiguration(proxyBeanMethods = false)
    static class Beans {
        @Bean
        SiteView siteView() {
            return new SiteView("깃줍", "https://gitjoop.test", null, "Resend, Inc.");
        }
    }

    @Autowired
    EntityManager em;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    IntroductionRepository introductions;

    @Autowired
    DigestLoader loader;

    @Autowired
    DigestAssembler assembler;

    private final Map<String, Repo> repos = new HashMap<>();
    private final Map<LocalDate, TrendingSnapshot> snapshots = new HashMap<>();

    @BeforeEach
    void setUp() {
        new DatabaseCleaner(jdbc).clean();
        repos.clear();
        snapshots.clear();
    }

    private HomePreviewQuery query(Instant now) {
        return new HomePreviewQuery(introductions, loader, assembler, Clock.fixed(now, ZoneOffset.UTC));
    }

    private HomePreviewView home() {
        em.flush();
        em.clear();
        return query(NOW).home().orElseThrow();
    }

    private static List<HomeRepoView> all(HomePreviewView view) {
        return Stream.concat(view.board().stream(), view.more().stream()).toList();
    }

    private static HomeRepoView named(HomePreviewView view, String name) {
        return all(view).stream().filter(r -> r.name().equals(name)).findFirst().orElseThrow();
    }

    private DailyRun run(LocalDate date, DailyRunStatus status) {
        DailyRun run = new DailyRun(date, status, NOW);
        em.persist(run);
        TrendingSnapshot snapshot = new TrendingSnapshot(run, TrendingPeriod.DAILY, true, 25, NOW);
        em.persist(snapshot);
        snapshots.put(date, snapshot);
        return run;
    }

    private Repo repo(String name) {
        return repos.computeIfAbsent(name, n -> {
            Repo repo = new Repo("o", n, DAY, NOW);
            em.persist(repo);
            return repo;
        });
    }

    private void entry(DailyRun run, String name, int rank, @Nullable String language) {
        em.persist(new TrendingEntry(
                snapshots.get(run.getRunDate()), repo(name), rank, null, language, 45_200 + rank, 1_000 + rank));
    }

    private void intro(DailyRun run, String name, int rank, EntryKind kind, IntroVolume volume, @Nullable String hook) {
        introWithEasy(run, name, rank, kind, volume, hook, null);
    }

    private void introWithEasy(
            DailyRun run,
            String name,
            int rank,
            EntryKind kind,
            IntroVolume volume,
            @Nullable String hook,
            @Nullable String easy) {
        IntroductionBuilder.introduction(run, repo(name), rank, volume, NOW)
                .with(i -> i.recordEntry(kind, run.getRunDate(), null, null))
                .with(i -> i.fixFinalVolume(NOW))
                .hook(hook)
                .easyExplanation(easy)
                .save(em);
    }

    private DailyRun dayOfTen() {
        DailyRun run = run(DAY, DailyRunStatus.SENT);
        for (int rank = 10; rank >= 1; rank--) {
            boolean fresh = rank % 2 == 1;
            entry(run, "r" + rank, rank, "Java");
            intro(
                    run,
                    "r" + rank,
                    rank,
                    fresh ? EntryKind.FIRST : EntryKind.STAYING,
                    fresh ? IntroVolume.FULL : IntroVolume.LINE,
                    fresh ? "hook " + rank : null);
        }
        return run;
    }

    @Test
    void 탑10을_순위순으로_나누고_계속_있는_레포도_담고_수집_값을_쓴다() {
        dayOfTen();

        HomePreviewView view = home();

        assertThat(view.board()).extracting(HomeRepoView::name).containsExactly("r1", "r2", "r3");
        assertThat(view.more())
                .extracting(HomeRepoView::name)
                .containsExactly("r4", "r5", "r6", "r7", "r8", "r9", "r10");
        assertThat(view.pageUrl()).isEqualTo("https://gitjoop.test/archive/2026-11-25");
        assertThat(view.dateLabel()).isEqualTo("11월 25일 (수)");
        assertThat(view.board().get(1)).satisfies(r -> {
            assertThat(r.language()).isEqualTo("Java");
            assertThat(r.languageTone()).isEqualTo("java");
            assertThat(r.totalStars()).isEqualTo("45.2k");
            assertThat(r.todayStars()).isEqualTo("+1,002");
            assertThat(r.detailUrl()).isEqualTo("https://gitjoop.test/archive/2026-11-25#o--r2");
        });
    }

    @Test
    void 새로_들어온_레포가_없는_최근_날은_건너뛰고_그런_날이_없으면_비어_있다() {
        DailyRun staying = run(DAY, DailyRunStatus.SENT);
        intro(staying, "a", 1, EntryKind.STAYING, IntroVolume.LINE, null);
        em.flush();
        em.clear();
        assertThat(query(NOW).home()).isEmpty();

        DailyRun before = run(DAY.minusDays(1), DailyRunStatus.SENT);
        intro(before, "a", 1, EntryKind.FIRST, IntroVolume.FULL, "hook");
        assertThat(home().pageUrl()).endsWith("/archive/2026-11-24");
    }

    @Test
    void 판_제목은_KST_자정에_바뀐다() {
        dayOfTen();
        em.flush();
        em.clear();
        Instant midnight = DAY.plusDays(1).atStartOfDay(KST).toInstant();

        assertThat(query(midnight.minusSeconds(60)).home().orElseThrow().boardTitle())
                .as("23:59")
                .isEqualTo("오늘 주운 저장소");
        assertThat(query(midnight).home().orElseThrow().boardTitle())
                .as("00:00")
                .isEqualTo("최근에 주운 저장소");
        assertThat(query(DAY.atStartOfDay(KST).toInstant()).home().orElseThrow().boardTitle())
                .as("당일 00:00")
                .isEqualTo("오늘 주운 저장소");
    }

    @Test
    void 제목은_기준_날짜까지_공개된_가장_최근_hook이다() {
        DailyRun older = run(DAY.minusDays(9), DailyRunStatus.SENT);
        intro(older, "stay", 1, EntryKind.FIRST, IntroVolume.FULL, "더 예전 제목");
        intro(older, "short", 2, EntryKind.FIRST, IntroVolume.FULL, "짧은 소개 레포의 `예전` 제목");
        DailyRun old = run(DAY.minusDays(3), DailyRunStatus.SENT);
        intro(old, "stay", 1, EntryKind.RETURNED, IntroVolume.RETURN, "**최근** 제목");
        DailyRun blank = run(DAY.minusDays(2), DailyRunStatus.SENT);
        intro(blank, "stay", 1, EntryKind.FIRST, IntroVolume.FULL, "** `");
        DailyRun hidden = run(DAY.minusDays(1), DailyRunStatus.SEND_MISSED);
        intro(hidden, "stay", 1, EntryKind.FIRST, IntroVolume.FULL, "공개되지 않은 제목");
        intro(hidden, "never", 2, EntryKind.FIRST, IntroVolume.FULL, "공개되지 않은 제목");
        DailyRun day = run(DAY, DailyRunStatus.SENT);
        entry(day, "never", 4, "Elixir");
        intro(day, "new", 1, EntryKind.FIRST, IntroVolume.FULL, "오늘 **제목**");
        intro(day, "stay", 2, EntryKind.STAYING, IntroVolume.LINE, null);
        intro(day, "short", 3, EntryKind.RETURNED, IntroVolume.SHORT, "보내지 않은 제목");
        intro(day, "never", 4, EntryKind.STAYING, IntroVolume.LINE, null);
        DailyRun later = run(DAY.plusDays(1), DailyRunStatus.ANALYZING);
        intro(later, "stay", 1, EntryKind.FIRST, IntroVolume.FULL, "뒤 날짜 제목");

        HomePreviewView view = home();

        assertThat(named(view, "new").title()).isEqualTo("오늘 제목");
        assertThat(named(view, "stay").title()).isEqualTo("최근 제목");
        assertThat(named(view, "short").title()).isEqualTo("짧은 소개 레포의 예전 제목");
        assertThat(named(view, "never")).satisfies(r -> {
            assertThat(r.title()).isEqualTo(NO_HOOK);
            assertThat(r.owner()).isEqualTo("o");
            assertThat(r.language()).isEqualTo("Elixir");
            assertThat(r.languageTone()).isEqualTo("other");
            assertThat(r.totalStars()).isEqualTo("45.2k");
        });
    }

    /** 기준 날짜보다 뒤의 공개된 날(새 레포 0개라 건너뛴 날)에 다시 분석된 hook도 쓰지 않는다. */
    @Test
    void 기준_날짜보다_뒤의_공개된_날_hook은_쓰지_않는다() {
        DailyRun day = run(DAY, DailyRunStatus.SENT);
        intro(day, "new", 1, EntryKind.FIRST, IntroVolume.FULL, "새 제목");
        intro(day, "stay", 2, EntryKind.STAYING, IntroVolume.LINE, null);
        DailyRun later = run(DAY.plusDays(1), DailyRunStatus.SENT);
        intro(later, "stay", 1, EntryKind.STAYING, IntroVolume.FULL, "뒤 날짜 제목");

        HomePreviewView view = home();

        assertThat(view.pageUrl()).endsWith("/archive/2026-11-25");
        assertThat(named(view, "stay").title()).isEqualTo(NO_HOOK);
    }

    @Test
    void 그날_수집_값이_없는_레포도_목록에_있고_네_값만_null이다() {
        DailyRun day = run(DAY, DailyRunStatus.SENT);
        intro(day, "a", 1, EntryKind.FIRST, IntroVolume.FULL, "제목");

        assertThat(home().board()).singleElement().satisfies(r -> {
            assertThat(r.title()).isEqualTo("제목");
            assertThat(r.language()).isNull();
            assertThat(r.languageTone()).isNull();
            assertThat(r.totalStars()).isNull();
            assertThat(r.todayStars()).isNull();
        });
    }

    @Test
    void 소개_글은_1위가_짧은_소개면_전체_소개인_다음_순위다() {
        DailyRun day = run(DAY, DailyRunStatus.SENT);
        introWithEasy(day, "short", 1, EntryKind.FIRST, IntroVolume.SHORT, "제목", "쉬운 설명");
        introWithEasy(day, "stay", 2, EntryKind.STAYING, IntroVolume.LINE, null, null);
        introWithEasy(day, "third", 3, EntryKind.FIRST, IntroVolume.FULL, "제목 3", "쉬운 설명 3");
        introWithEasy(day, "fourth", 4, EntryKind.FIRST, IntroVolume.FULL, "제목 4", "쉬운 설명 4");

        HomePreviewView view = home();

        assertThat(Objects.requireNonNull(view.sample()).repo()).isEqualTo(named(view, "third"));
        assertThat(view.sample().card().easyParagraphs()).containsExactly("쉬운 설명 3");
    }

    @Test
    void 쿼리_수는_레포_수와_상관없다() {
        DailyRun day = run(DAY.minusDays(1), DailyRunStatus.SENT);
        entry(day, "r1", 1, "Java");
        intro(day, "r1", 1, EntryKind.FIRST, IntroVolume.FULL, "제목");
        long one = statements();
        dayOfTen();

        assertThat(statements()).isEqualTo(one).isEqualTo(4);
    }

    /** 기준 날짜, 소개 행, 수집 행, 최근 제목에 하나씩. */
    private long statements() {
        em.flush();
        em.clear();
        Statistics stats =
                em.getEntityManagerFactory().unwrap(SessionFactory.class).getStatistics();
        stats.clear();
        assertThat(query(NOW).home()).isPresent();
        return stats.getPrepareStatementCount();
    }

    /** BE-142 */
    @Test
    void 소개_글은_1위가_다시_돌아온_소개면_전체_소개인_3위다() {
        DailyRun day = run(DAY, DailyRunStatus.SENT);
        introWithEasy(day, "back", 1, EntryKind.RETURNED, IntroVolume.RETURN, "제목", "쉬운 설명");
        introWithEasy(day, "short", 2, EntryKind.FIRST, IntroVolume.SHORT, "제목 2", "쉬운 설명 2");
        introWithEasy(day, "third", 3, EntryKind.FIRST, IntroVolume.FULL, "제목 3", "쉬운 설명 3");

        HomePreviewView view = home();

        assertThat(Objects.requireNonNull(view.sample()).repo()).isEqualTo(named(view, "third"));
        assertThat(view.sample().card().full()).isTrue();
        assertThat(view.sample().pickedNote()).isEqualTo("11월 25일 아침에 주운 저장소예요.");
    }

    /** BE-142 */
    @Test
    void 소개_글은_쉬운_설명이_비어_있어도_전체_소개면_고른다() {
        DailyRun day = run(DAY, DailyRunStatus.SENT);
        introWithEasy(day, "first", 1, EntryKind.FIRST, IntroVolume.FULL, "제목", null);
        introWithEasy(day, "second", 2, EntryKind.FIRST, IntroVolume.FULL, "제목 2", "쉬운 설명 2");

        HomePreviewView view = home();

        assertThat(Objects.requireNonNull(view.sample()).repo()).isEqualTo(named(view, "first"));
        assertThat(view.sample().card().easyParagraphs()).isEmpty();
    }

    /** BE-142 */
    @Test
    void 전체_소개가_없으면_소개_글이_null이다() {
        DailyRun day = run(DAY, DailyRunStatus.SENT);
        introWithEasy(day, "back", 1, EntryKind.RETURNED, IntroVolume.RETURN, "제목", "쉬운 설명");
        introWithEasy(day, "short", 2, EntryKind.FIRST, IntroVolume.SHORT, "제목 2", "쉬운 설명 2");

        assertThat(home().sample()).isNull();
    }
}
