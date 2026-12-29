package com.gitjoop.core.archive;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import com.gitjoop.core.describe.DescriptionCategory;
import com.gitjoop.core.describe.DescriptionHow;
import com.gitjoop.core.describe.DescriptionKind;
import com.gitjoop.core.describe.RepoDescription;
import com.gitjoop.core.describe.RepoDescriptionContent;
import com.gitjoop.core.digest.DigestAssembler;
import com.gitjoop.core.digest.DigestLoader;
import com.gitjoop.core.format.DisplayText;
import com.gitjoop.core.intro.DetailDoc;
import com.gitjoop.core.intro.EntryKind;
import com.gitjoop.core.intro.IntroVolume;
import com.gitjoop.core.intro.Introduction;
import com.gitjoop.core.repo.Repo;
import com.gitjoop.core.repo.RepoDetailSnapshot;
import com.gitjoop.core.repo.RepoInfo;
import com.gitjoop.core.repoimage.RepoImage;
import com.gitjoop.core.repoimage.RepoImageQuery;
import com.gitjoop.core.run.DailyRun;
import com.gitjoop.core.run.DailyRunStatus;
import com.gitjoop.core.testsupport.DatabaseCleaner;
import com.gitjoop.core.testsupport.IntroductionBuilder;
import com.gitjoop.core.testsupport.PostgresContainerConfiguration;
import com.gitjoop.core.trending.TrendingEntry;
import com.gitjoop.core.trending.TrendingPeriod;
import com.gitjoop.core.trending.TrendingSnapshot;
import com.gitjoop.core.view.IntroArticleView;
import com.gitjoop.core.view.IntroDayView;
import com.gitjoop.core.view.IntroLogView;
import com.gitjoop.core.view.MoleFace;
import com.gitjoop.core.view.RepoImageView;
import com.gitjoop.core.view.RepoPageView;
import com.gitjoop.core.view.SimilarRepoView;
import com.gitjoop.core.view.SiteView;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * BE-072 수용 기준 (02-architecture.md §6.7 W10 모델).
 * <ul>
 *   <li>이미지는 숨김이면 null, 라이선스 {@code NOASSERTION}은 "기타 라이선스"·없으면 null, 별 기준일은 {@code info_date}(없으면 마지막 공개 수집일).</li>
 *   <li>레포 설명은 현재 판의 한 문장과 분류만 쓴다(FE-055). 판 목록은 관리 화면 A7이 보인다.</li>
 *   <li>소개 기록의 짧은 소개 날은 {@code shortOnly}이고 한 줄이 없다.</li>
 *   <li>비슷한 레포: 같은 분류·겹치는 토픽 → 토픽 → 언어 순으로 최대 3개, 자기 자신 없음.</li>
 *   <li>레포 설명이 없으면 분류가 없고 한 문장은 최근 전체 소개의 한 줄 소개다.</li>
 *   <li>조회 수가 소개 기록 수와 상관없이 일정하다(Hibernate 통계).</li>
 * </ul>
 */
@DataJpaTest(properties = "spring.jpa.properties.hibernate.generate_statistics=true")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({
    PostgresContainerConfiguration.class,
    RepoPageQueryTest.Beans.class,
    DigestLoader.class,
    DigestAssembler.class,
    RepoImageQuery.class,
    RepoPageQuery.class
})
class RepoPageQueryTest {

    private static final Instant NOW = Instant.parse("2026-12-12T00:00:00Z");
    private static final LocalDate DAY = LocalDate.of(2026, 12, 9);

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
    RepoPageQuery query;

    private final Map<LocalDate, DailyRun> runs = new HashMap<>();
    private final Map<LocalDate, TrendingSnapshot> snapshots = new HashMap<>();
    private final Map<String, Repo> repos = new HashMap<>();
    private final Map<String, RepoDetailSnapshot> detailSnapshots = new HashMap<>();

    @BeforeEach
    void setUp() {
        new DatabaseCleaner(jdbc).clean();
        runs.clear();
        snapshots.clear();
        repos.clear();
        detailSnapshots.clear();
    }

    // ── 준비 도우미 ───────────────────────────────────────────

    private static LocalDate day(int n) {
        return DAY.minusDays(n);
    }

    private DailyRun run(LocalDate date, DailyRunStatus status) {
        return runs.computeIfAbsent(date, d -> {
            DailyRun run = new DailyRun(d, status, NOW);
            em.persist(run);
            TrendingSnapshot snapshot = new TrendingSnapshot(run, TrendingPeriod.DAILY, true, 25, NOW);
            em.persist(snapshot);
            snapshots.put(d, snapshot);
            return run;
        });
    }

    private Repo repo(String fullName) {
        return repos.computeIfAbsent(fullName, n -> {
            int slash = n.indexOf('/');
            Repo repo = new Repo(n.substring(0, slash), n.substring(slash + 1), DAY, NOW);
            em.persist(repo);
            return repo;
        });
    }

    private long id(String fullName) {
        return Objects.requireNonNull(repo(fullName).getId());
    }

    private Introduction intro(String fullName, LocalDate date, int rank, IntroVolume volume) {
        return intro(fullName, date, rank, volume, DailyRunStatus.SENT, 1000, "Java");
    }

    private Introduction intro(
            String fullName,
            LocalDate date,
            int rank,
            IntroVolume volume,
            DailyRunStatus status,
            int totalStars,
            @Nullable String language) {
        DailyRun run = run(date, status);
        Repo repo = repo(fullName);
        em.persist(new TrendingEntry(snapshots.get(date), repo, rank, null, language, totalStars, 10));
        IntroductionBuilder i = IntroductionBuilder.introduction(run, repo, rank, volume, NOW)
                .with(x -> x.fixFinalVolume(NOW))
                .previousRank(rank + 1);
        if (volume == IntroVolume.FULL) {
            i.hook(fullName + " hook " + date)
                    .oneLiner(fullName + " 한 줄 " + date)
                    .detailParagraph(fullName + " 자세한 분석 " + date);
        }
        return i.save(em);
    }

    private RepoDescription describe(
            String fullName,
            DescriptionKind kind,
            LocalDate date,
            DescriptionCategory category,
            @Nullable String changeNote) {
        Repo repo = repo(fullName);
        em.createQuery("update RepoDescription d set d.current = false where d.repoId = :id")
                .setParameter("id", repo.getId())
                .executeUpdate();
        RepoDetailSnapshot snapshot = detailSnapshots.computeIfAbsent(fullName, n -> {
            RepoDetailSnapshot made =
                    new RepoDetailSnapshot(repo, runs.values().iterator().next(), true, NOW);
            em.persist(made);
            return made;
        });
        RepoDescription d = new RepoDescription(
                Objects.requireNonNull(repo.getId()),
                kind,
                date,
                new RepoDescriptionContent(
                        fullName + " 설명 " + date,
                        List.of("기능 하나", "기능 둘"),
                        category,
                        List.of("**굵은** 무엇"),
                        new DescriptionHow(
                                List.of("`명령`으로 동작"),
                                List.of(new DetailDoc.FlowStep("설치", "`npm i`"), new DetailDoc.FlowStep("실행", "끝"))),
                        List.of("누구"),
                        changeNote),
                Objects.requireNonNull(snapshot.getId()),
                NOW);
        em.persist(d);
        em.flush();
        return d;
    }

    private void correct(String fullName, @Nullable DescriptionCategory category, @Nullable String summary) {
        em.flush();
        jdbc.update(
                "insert into repo_correction (repo_id, category, category_date, summary, summary_date)"
                        + " values (?, ?, ?, ?, ?)",
                id(fullName),
                category == null ? null : category.name(),
                category == null ? null : DAY,
                summary,
                summary == null ? null : DAY);
    }

    private void info(String fullName, int stars, @Nullable String license, List<String> topics, String language) {
        repo(fullName).updateInfo(new RepoInfo(stars, license, null, topics, language, null), day(0));
    }

    private void flush() {
        em.flush();
        em.clear();
    }

    private RepoPageView page(String fullName) {
        return page(fullName, null);
    }

    private RepoPageView page(String fullName, @Nullable LocalDate date) {
        int slash = fullName.indexOf('/');
        return query.repoPage(fullName.substring(0, slash), fullName.substring(slash + 1), date)
                .orElseThrow();
    }

    // ── 머리·정보 ─────────────────────────────────────────────

    @Test
    void 머리와_정보_칸이_레포_정보와_현재_설명에서_온다() {
        intro("acme/lint", day(5), 4, IntroVolume.SHORT);
        intro("acme/lint", day(1), 2, IntroVolume.FULL);
        describe("acme/lint", DescriptionKind.NEW, day(3), DescriptionCategory.DEV_TOOLS, null);
        info("acme/lint", 213_894, "MIT", List.of("lint", "js"), "TypeScript");
        em.persist(new RepoImage(id("acme/lint"), new byte[] {1, 2, 3}, RepoImage.PNG, 1280, 640, "https://img", NOW));
        flush();

        RepoPageView page = page("acme/lint");

        assertThat(page.fullName()).isEqualTo("acme/lint");
        assertThat(page.owner()).isEqualTo("acme");
        assertThat(page.name()).isEqualTo("lint");
        assertThat(page.githubUrl()).isEqualTo("https://github.com/acme/lint");
        assertThat(page.image()).isNotNull();
        assertThat(page.image().url())
                .startsWith("/repo-images/" + id("acme/lint") + "-")
                .endsWith(".png");
        assertThat(page.image())
                .extracting(RepoImageView::width, RepoImageView::height, RepoImageView::alt)
                .containsExactly(1280, 640, "acme/lint 저장소 이미지");
        assertThat(page.summary()).as("현재 설명 summary").isEqualTo("acme/lint 설명 " + day(3));
        assertThat(page.language()).isEqualTo("TypeScript");
        assertThat(page.languageTone()).isEqualTo("ts");
        assertThat(page.categoryLabel()).isEqualTo("개발 도구");
        assertThat(page.topics()).containsExactly("lint", "js");
        assertThat(page.info().starsLabel()).isEqualTo("213,894");
        assertThat(page.info().starsAsOfLabel()).as("info_date").isEqualTo("2026년 12월 9일 기준");
        assertThat(page.info().language()).isEqualTo("TypeScript");
        assertThat(page.info().licenseLabel()).isEqualTo("MIT");
        assertThat(page.info().firstIntroLabel()).isEqualTo("2026년 12월 4일");
    }

    /** FE-054 (F-013, DEC-52): 설명 덩어리는 소개 글만 보고, 레포 설명은 제목·분류에만 쓴다. */
    @Test
    void 레포_설명만_있으면_설명_덩어리가_없고_제목과_분류는_있다() {
        intro("acme/lint", day(1), 2, IntroVolume.SHORT);
        describe("acme/lint", DescriptionKind.NEW, day(1), DescriptionCategory.DEV_TOOLS, null);
        flush();

        RepoPageView page = page("acme/lint");

        assertThat(page.hasAbout()).isFalse();
        assertThat(page.headline()).isEqualTo("acme/lint 설명 " + day(1));
        assertThat(page.categoryLabel()).isEqualTo("개발 도구");
    }

    @Test
    void 숨긴_이미지는_null이다() {
        intro("acme/lint", day(1), 2, IntroVolume.FULL);
        RepoImage image = new RepoImage(id("acme/lint"), new byte[] {1}, RepoImage.PNG, 1280, 640, "https://img", NOW);
        image.setHidden(true);
        em.persist(image);
        flush();

        assertThat(page("acme/lint").image()).isNull();
    }

    @Test
    void 라이선스는_spdx_NOASSERTION은_기타_없으면_null() {
        intro("o/mit", day(1), 1, IntroVolume.SHORT);
        intro("o/other", day(1), 2, IntroVolume.SHORT);
        intro("o/none", day(1), 3, IntroVolume.SHORT);
        info("o/mit", 1, "Apache-2.0", List.of(), "Go");
        info("o/other", 1, "NOASSERTION", List.of(), "Go");
        info("o/none", 1, null, List.of(), "Go");
        flush();

        assertThat(page("o/mit").info().licenseLabel()).isEqualTo("Apache-2.0");
        assertThat(page("o/other").info().licenseLabel()).isEqualTo("기타 라이선스");
        assertThat(page("o/none").info().licenseLabel()).isNull();
    }

    @Test
    void 레포_정보를_받기_전이면_별과_언어는_마지막_공개_수집_값이고_기준일은_그날이다() {
        intro("o/new", day(4), 3, IntroVolume.SHORT, DailyRunStatus.SENT, 900, "Rust");
        intro("o/new", day(2), 2, IntroVolume.SHORT, DailyRunStatus.SENT, 1_234, "Rust");
        intro("o/new", day(0), 1, IntroVolume.FULL, DailyRunStatus.ANALYZING, 9_999, "Go");
        flush();

        RepoPageView page = page("o/new");

        assertThat(page.info().starsLabel()).isEqualTo("1,234");
        assertThat(page.info().starsAsOfLabel()).isEqualTo("2026년 12월 7일 기준");
        assertThat(page.language()).isEqualTo("Rust");
        assertThat(page.languageTone()).isEqualTo("rust");
        assertThat(page.info().language()).isEqualTo("Rust");
        assertThat(page.info().licenseLabel()).isNull();
    }

    @Test
    void 언어를_모르면_머리도_정보도_null() {
        intro("o/plain", day(1), 1, IntroVolume.SHORT, DailyRunStatus.SENT, 5, null);
        flush();

        RepoPageView page = page("o/plain");

        assertThat(page.language()).isNull();
        assertThat(page.languageTone()).isNull();
        assertThat(page.info().language()).isNull();
        assertThat(page.topics()).isEmpty();
    }

    // ── 레포 설명 없음 ────────────────────────────────────────

    @Test
    void 레포_설명이_없으면_분류가_없고_한_문장은_최근_전체_소개_oneLiner다() {
        intro("o/plain", day(3), 1, IntroVolume.FULL);
        intro("o/plain", day(1), 2, IntroVolume.SHORT);
        flush();

        RepoPageView page = page("o/plain");

        assertThat(page.categoryLabel()).isNull();
        assertThat(page.summary()).isEqualTo("o/plain 한 줄 " + day(3));
    }

    @Test
    void 레포_설명도_전체_소개도_없으면_한_문장과_자세한_분석이_null이다() {
        intro("o/short", day(1), 2, IntroVolume.SHORT);
        flush();

        RepoPageView page = page("o/short");

        assertThat(page.summary()).isNull();
        assertThat(page.intro()).isNull();
    }

    // ── 현재 판 ───────────────────────────────────────────────

    /** FE-055 (DEC-52, 02 §6.7): 판이 여러 개여도 현재 판 하나만 읽는다. */
    @Test
    void 판이_여러_개면_현재_판만_읽어_한_문장과_분류를_쓴다() {
        intro("acme/lint", day(1), 2, IntroVolume.FULL);
        describe("acme/lint", DescriptionKind.NEW, day(8), DescriptionCategory.OTHER, null);
        describe("acme/lint", DescriptionKind.ADMIN, day(5), DescriptionCategory.DOCS, " ");
        describe("acme/lint", DescriptionKind.REWRITE, day(2), DescriptionCategory.DEV_TOOLS, "v2 내용을 더했어요");
        flush();
        Statistics stats =
                em.getEntityManagerFactory().unwrap(SessionFactory.class).getStatistics();
        stats.clear();

        RepoPageView page = page("acme/lint");

        assertThat(page.summary()).as("현재 판").isEqualTo("acme/lint 설명 " + day(2));
        assertThat(page.categoryLabel()).isEqualTo("개발 도구");
        assertThat(stats.getEntityStatistics(RepoDescription.class.getName()).getLoadCount())
                .as("읽은 판 수")
                .isEqualTo(1);
    }

    // ── 가장 최근 자세한 분석·소개 기록 ─────────────────────────

    @Test
    void 가장_최근_자세한_분석은_마지막_공개_전체_소개다() {
        intro("acme/lint", day(6), 7, IntroVolume.FULL);
        intro("acme/lint", day(3), 2, IntroVolume.FULL);
        intro("acme/lint", day(1), 5, IntroVolume.SHORT);
        intro("acme/lint", day(0), 1, IntroVolume.FULL, DailyRunStatus.ANALYZING, 1, "Java");
        flush();

        var latest = page("acme/lint").intro();

        assertThat(latest).isNotNull();
        assertThat(latest.dayNote()).isEqualTo("12월 6일에 쓴 글이에요.");
        assertThat(latest.dayUrl()).isEqualTo("/archive/2026-12-06#acme--lint");
        assertThat(latest.card().hook()).isEqualTo("acme/lint hook " + day(3));
        assertThat(latest.card().face()).as("2위 카드는 표정 없음").isNull();
    }

    @Test
    void 가장_최근_전체_소개에_자세한_분석이_없으면_이전_전체_소개로_거슬러_가지_않고_자세한_분석이_없다() {
        intro("acme/lint", day(6), 7, IntroVolume.FULL);
        IntroductionBuilder.saved(intro("acme/lint", day(3), 2, IntroVolume.FULL))
                .detailDoc(null)
                .save(em);
        flush();

        assertThat(page("acme/lint").intro()).isNotNull();
        assertThat(page("acme/lint").intro().card().hook()).isEqualTo("acme/lint hook " + day(3));
        assertThat(page("acme/lint").intro().card().hasDetail()).isFalse();
    }

    /** BE-103 (02 §6.7): 큰 제목과 가장 최근 소개는 같은 전체 소개 행에서 온다. 그 뒤의 짧은·다시 돌아온 소개는 보지 않는다. */
    @Test
    void 큰_제목과_가장_최근_소개는_마지막_공개_전체_소개다() {
        intro("acme/lint", day(6), 7, IntroVolume.FULL);
        Introduction latestFull = intro("acme/lint", day(3), 2, IntroVolume.FULL);
        intro("acme/lint", day(2), 3, IntroVolume.RETURN)
                .recordEntry(EntryKind.RETURNED, day(2), 2, LocalDate.of(2026, 12, 1));
        intro("acme/lint", day(1), 5, IntroVolume.SHORT);
        intro("acme/lint", day(0), 1, IntroVolume.FULL, DailyRunStatus.ANALYZING, 1, "Java");
        describe("acme/lint", DescriptionKind.NEW, day(1), DescriptionCategory.DEV_TOOLS, null);
        em.flush();
        jdbc.update(
                "update introduction set hook = ?, label = ?, easy_explanation = ? where id = ?",
                "**린트** `hook`",
                "**린트** `도구`",
                "가\n\n나",
                latestFull.getId());
        em.clear();

        RepoPageView page = page("acme/lint");

        assertThat(page.headline()).isEqualTo("린트 hook");
        assertThat(page.intro()).isNotNull();
        assertThat(page.intro().dayNote()).isEqualTo("12월 6일에 쓴 글이에요.");
        assertThat(page.intro().dayUrl()).isEqualTo("/archive/2026-12-06#acme--lint");
        assertThat(page.intro().card().label()).isEqualTo("린트 도구");
        assertThat(page.intro().card().easyParagraphs()).containsExactly("가", "나");
    }

    @Test
    void 큰_제목은_전체_소개가_없으면_레포_설명_한_문장이고_그것도_없으면_null이다() {
        intro("acme/lint", day(1), 2, IntroVolume.SHORT);
        describe("acme/lint", DescriptionKind.NEW, day(1), DescriptionCategory.DEV_TOOLS, null);
        intro("o/short", day(1), 3, IntroVolume.SHORT);
        flush();

        assertThat(page("acme/lint").headline()).isEqualTo("acme/lint 설명 " + day(1));
        assertThat(page("acme/lint").intro()).isNull();
        assertThat(page("o/short").headline()).isNull();
        assertThat(page("o/short").intro()).isNull();
    }

    @Test
    void 가장_최근_전체_소개에_이유도_자세한_분석도_없으면_쓴_날_안내와_링크만_있다() {
        IntroductionBuilder.saved(intro("acme/lint", day(3), 2, IntroVolume.FULL))
                .detailDoc(null)
                .save(em);
        flush();

        RepoPageView page = page("acme/lint");

        assertThat(page.intro()).isNotNull();
        assertThat(page.intro().dayNote()).isEqualTo("12월 6일에 쓴 글이에요.");
        assertThat(page.intro().dayUrl()).isEqualTo("/archive/2026-12-06#acme--lint");
        assertThat(page.hasAbout()).isTrue();
    }

    @Test
    void 소개_기록은_최신순이고_짧은_소개_날은_shortOnly이며_한_줄이_없다() {
        Introduction first = intro("acme/lint", day(6), 7, IntroVolume.FULL);
        IntroductionBuilder.saved(first).reason("v1이 나왔어요").save(em);
        intro("acme/lint", day(3), 2, IntroVolume.FULL);
        intro("acme/lint", day(1), 5, IntroVolume.SHORT);
        intro("acme/lint", day(0), 1, IntroVolume.FULL, DailyRunStatus.ANALYZING, 1, "Java");
        flush();

        List<IntroLogView> log = page("acme/lint").log();

        assertThat(log)
                .containsExactly(
                        new IntroLogView(
                                "2026년 12월 8일",
                                "5위",
                                MoleFace.SURPRISED,
                                null,
                                true,
                                "/archive/2026-12-08#acme--lint",
                                null),
                        new IntroLogView(
                                "2026년 12월 6일",
                                "2위",
                                MoleFace.SURPRISED,
                                "acme/lint hook " + day(3),
                                false,
                                "/archive/2026-12-06#acme--lint",
                                "/repos/acme/lint?date=2026-12-06"),
                        new IntroLogView(
                                "2026년 12월 3일",
                                "7위",
                                MoleFace.SURPRISED,
                                "v1이 나왔어요",
                                false,
                                "/archive/2026-12-03#acme--lint",
                                "/repos/acme/lint?date=2026-12-03"));
    }

    /** 06 §6-2(BE-081): 소개 기록의 표정은 카드(1위만, BE-103)와 달리 1위 CHEERING, FIRST SURPRISED, RETURNED RELIEVED(짧은 소개도 같음). 첫날 예외 없음. */
    @Test
    void 소개_기록의_표정은_1위_응원_처음_놀람_다시_안도다() {
        intro("acme/lint", day(3), 1, IntroVolume.FULL);
        Introduction fresh = intro("acme/lint", day(2), 4, IntroVolume.FULL);
        fresh.setPreviousRank(null);
        intro("o/other", day(2), 2, IntroVolume.SHORT);
        Introduction back = intro("acme/lint", day(1), 3, IntroVolume.SHORT);
        back.recordEntry(EntryKind.RETURNED, day(1), 2, day(3));
        flush();

        assertThat(page("acme/lint").log())
                .extracting(IntroLogView::face)
                .as("RETURNED 짧은 소개 RELIEVED, FIRST SURPRISED, 1위 CHEERING")
                .containsExactly(MoleFace.RELIEVED, MoleFace.SURPRISED, MoleFace.CHEERING);
    }

    @Test
    void 계속_있는_레포_한_줄로_실린_날은_소개_기록_처음_소개_가장_최근_자세한_분석에_쓰지_않는다() {
        Introduction first = intro("acme/lint", day(6), 7, IntroVolume.FULL);
        IntroductionBuilder.saved(first).reason("처음 들어왔어요").save(em);
        Introduction staying = intro("acme/lint", day(5), 2, IntroVolume.LINE);
        staying.recordEntry(EntryKind.STAYING, day(6), null, null);
        flush();

        RepoPageView page = page("acme/lint");

        assertThat(page.log()).extracting(IntroLogView::dateLabel).containsExactly("2026년 12월 3일");
        assertThat(page.info().firstIntroLabel()).isEqualTo("2026년 12월 3일");
        assertThat(page.intro()).isNotNull();
        assertThat(page.intro().dayNote()).isEqualTo("12월 3일에 쓴 글이에요.");
    }

    @Test
    void 계속_있는_레포_한_줄로만_공개된_레포는_W10이_없다() {
        Introduction staying = intro("o/staying", day(2), 3, IntroVolume.LINE);
        staying.recordEntry(EntryKind.STAYING, day(9), null, null);
        Introduction pending = intro("o/staying", day(0), 1, IntroVolume.FULL, DailyRunStatus.ANALYZING, 1, "Java");
        pending.recordEntry(EntryKind.FIRST, day(0), null, null);
        flush();

        assertThat(query.repoPage("o", "staying", null)).isEmpty();
    }

    @Test
    void 다시_돌아온_소개_날의_한_줄은_그날_카드의_돌아온_안내다() {
        Introduction back = intro("acme/lint", day(1), 3, IntroVolume.RETURN);
        back.recordEntry(EntryKind.RETURNED, day(1), 2, LocalDate.of(2026, 12, 1));
        Introduction noReason = intro("acme/lint", day(10), 4, IntroVolume.RETURN);
        noReason.recordEntry(EntryKind.RETURNED, day(10), 1, LocalDate.of(2026, 11, 20));
        IntroductionBuilder.saved(back).reason("v2가 나왔어요").save(em);
        intro("acme/lint", day(20), 5, IntroVolume.FULL);
        flush();

        assertThat(page("acme/lint").log())
                .extracting(IntroLogView::line)
                .containsExactly(
                        "12/1 이후 2번째로 탑10에 돌아왔어요.",
                        "11/20 이후 처음으로 탑10에 돌아왔어요. 이번에 돌아온 이유는 확인하지 못했어요.",
                        "acme/lint hook " + day(20));
    }

    // ── 보고 있는 날 (BE-119, 02-architecture.md §6.7) ───────────

    private static final LocalDate NOV_20 = LocalDate.of(2026, 11, 20);
    private static final LocalDate DEC_18 = LocalDate.of(2026, 12, 18);
    private static final LocalDate DEC_25 = LocalDate.of(2026, 12, 25);

    private static final IntroDayView DEC_18_DAY =
            new IntroDayView("2026년 12월 18일", "/repos/acme/lint?date=2026-12-18", false);
    private static final IntroDayView NOV_20_DAY =
            new IntroDayView("2026년 11월 20일", "/repos/acme/lint?date=2026-11-20", false);

    /** 11/20·12/18 전체 소개, 12/25 다시 돌아온 소개로 공개된 acme/lint. */
    private void introducedTwiceThenReturned() {
        intro("acme/lint", NOV_20, 7, IntroVolume.FULL);
        intro("acme/lint", DEC_18, 2, IntroVolume.FULL);
        intro("acme/lint", DEC_25, 3, IntroVolume.RETURN).recordEntry(EntryKind.RETURNED, DEC_25, 1, DEC_18);
    }

    private static IntroDayView current(IntroDayView day) {
        return new IntroDayView(day.label(), day.url(), true);
    }

    @ParameterizedTest(name = "date={0} → {1}")
    @CsvSource({
        ", 2026-12-18",
        "2026-11-20, 2026-11-20",
        "2026-12-18, 2026-12-18",
        "2026-12-25, 2026-12-18",
        "2026-12-01, 2026-12-18"
    })
    void 소개_글은_date의_전체_소개이고_그날_전체_소개가_없으면_가장_최근_것이다(@Nullable LocalDate date, LocalDate shown) {
        introducedTwiceThenReturned();
        flush();

        RepoPageView page = page("acme/lint", date);

        assertThat(page.headline()).isEqualTo("acme/lint hook " + shown);
        assertThat(page.intro()).isNotNull();
        assertThat(page.intro().card().hook()).isEqualTo("acme/lint hook " + shown);
        assertThat(page.intro().card().detailView().sections().getFirst().blocks())
                .extracting(b -> b.text().spans().getFirst().text())
                .containsExactly("acme/lint 자세한 분석 " + shown);
        String day = shown.equals(NOV_20) ? "11월 20일" : "12월 18일";
        assertThat(page.intro().dayNote()).isEqualTo(day + "에 쓴 글이에요.");
        assertThat(page.intro().dayUrl()).isEqualTo("/archive/" + shown + "#acme--lint");
        assertThat(page.hasIntroDays()).isTrue();
        assertThat(page.introDays())
                .as("전체 소개한 날만 최신순, 보고 있는 날에 표시")
                .containsExactlyElementsOf(
                        shown.equals(NOV_20)
                                ? List.of(DEC_18_DAY, current(NOV_20_DAY))
                                : List.of(current(DEC_18_DAY), NOV_20_DAY));
    }

    /** BE-122: 쉬운 설명은 자세한 분석이 version 2인 글만 첫 문단이고, 읽을 수 없는 값은 없는 것으로 본다. */
    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '\'', textBlock = """
            '{"version":2,"sections":[{"title":"t","blocks":[{"type":"paragraph","text":"a"}]}]}' | 2 | 1
            '{"version":1,"sections":[{"title":"t","paragraphs":["a"],"flow":null}]}'             | 1 | 2
            '{"version":3,"sections":[]}'                                                         |   | 2
            '{깨짐'                                                                               |   | 2
                                                                                                  |   | 2
            """)
    void 쉬운_설명은_version_2면_첫_문단만이고_카드에는_전부_있다(@Nullable String detailDoc, @Nullable Integer version, int easyCount) {
        IntroductionBuilder.saved(intro("acme/lint", DEC_18, 2, IntroVolume.FULL))
                .easyExplanation("첫 문단\n\n둘째 문단")
                .detailDoc(null)
                .save(em);
        flush();
        jdbc.update("update introduction set detail_doc = ?", detailDoc);

        IntroArticleView intro = page("acme/lint").intro();

        assertThat(intro).isNotNull();
        assertThat(intro.easyParagraphs()).isEqualTo(List.of("첫 문단", "둘째 문단").subList(0, easyCount));
        assertThat(intro.card().easyParagraphs()).as("W9·W1이 쓰는 값").containsExactly("첫 문단", "둘째 문단");
        assertThat(intro.card().hasDetail()).isEqualTo(version != null);
        if (version != null) {
            assertThat(intro.card().detailView().version()).isEqualTo(version);
        }
    }

    @Test
    void 큰_제목은_보고_있는_날의_hook이_없으면_다른_날_hook이_아니라_한_문장_설명이다() {
        IntroductionBuilder.saved(intro("acme/lint", NOV_20, 7, IntroVolume.FULL))
                .hook(null)
                .save(em);
        intro("acme/lint", DEC_18, 2, IntroVolume.FULL);
        flush();

        assertThat(page("acme/lint", NOV_20).headline()).isEqualTo("acme/lint 한 줄 " + DEC_18);
    }

    @ParameterizedTest
    @EnumSource(value = DailyRunStatus.class, mode = EnumSource.Mode.EXCLUDE, names = "SENT")
    void 공개되지_않은_날의_전체_소개는_그_날짜로_열어도_나오지_않고_날짜_선택과_기록에도_없다(DailyRunStatus status) {
        introducedTwiceThenReturned();
        LocalDate hidden = LocalDate.of(2026, 12, 26);
        intro("acme/lint", hidden, 1, IntroVolume.FULL, status, 1, "Java");
        flush();

        RepoPageView page = page("acme/lint", hidden);

        assertThat(page).as("date가 없는 것과 같다").isEqualTo(page("acme/lint"));
        assertThat(page.intro()).isNotNull();
        assertThat(page.intro().card().hook()).isEqualTo("acme/lint hook " + DEC_18);
        assertThat(page.introDays()).containsExactly(current(DEC_18_DAY), NOV_20_DAY);
        assertThat(page.toString()).doesNotContain(hidden.toString(), "12월 26일");
    }

    @Test
    void 공개되지_않은_날에만_소개된_레포는_그_날짜로_열어도_없다() {
        intro("o/hidden", DEC_18, 1, IntroVolume.FULL, DailyRunStatus.ANALYZING, 1, "Java");
        flush();

        assertThat(query.repoPage("o", "hidden", DEC_18)).isEmpty();
        assertThat(query.repoPage("o", "missing", DEC_18)).as("없는 레포").isEmpty();
    }

    @Test
    void 전체_소개가_1번이거나_0번이면_날짜_선택이_비고_0번이면_date가_있어도_소개_글이_없다() {
        intro("o/once", NOV_20, 1, IntroVolume.FULL);
        intro("o/once", DEC_18, 1, IntroVolume.SHORT);
        intro("o/never", NOV_20, 2, IntroVolume.SHORT);
        flush();

        RepoPageView once = page("o/once", NOV_20);
        assertThat(once.introDays()).isEmpty();
        assertThat(once.hasIntroDays()).isFalse();
        assertThat(once.intro()).isNotNull();
        assertThat(once.intro().dayNote()).isEqualTo("11월 20일에 쓴 글이에요.");
        assertThat(page("o/once", DEC_18).intro())
                .as("짧은 소개였던 날")
                .isEqualTo(page("o/once").intro());

        RepoPageView never = page("o/never", NOV_20);
        assertThat(never.intro()).isNull();
        assertThat(never.introDays()).isEmpty();
    }

    @Test
    void 소개_기록은_전체_소개한_날만_introUrl이_있다() {
        introducedTwiceThenReturned();
        intro("acme/lint", LocalDate.of(2026, 12, 1), 5, IntroVolume.SHORT);
        flush();

        assertThat(page("acme/lint").log())
                .extracting(IntroLogView::dateLabel, IntroLogView::introUrl)
                .containsExactly(
                        tuple("2026년 12월 25일", null),
                        tuple("2026년 12월 18일", DEC_18_DAY.url()),
                        tuple("2026년 12월 1일", null),
                        tuple("2026년 11월 20일", NOV_20_DAY.url()));
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void 소개_글과_큰_제목과_날짜_선택_말고는_date가_무엇이든_같다(boolean described) {
        introducedTwiceThenReturned();
        intro("o/peer", DEC_18, 4, IntroVolume.FULL);
        info("acme/lint", 100, "MIT", List.of("lint"), "Java");
        info("o/peer", 100, "MIT", List.of("lint"), "Java");
        if (described) {
            describe("acme/lint", DescriptionKind.NEW, NOV_20, DescriptionCategory.DEV_TOOLS, null);
            describe("acme/lint", DescriptionKind.REWRITE, DEC_18, DescriptionCategory.DEV_TOOLS, "고침");
        }
        flush();

        RepoPageView latest = page("acme/lint");

        assertThat(latest.summary()).isEqualTo("acme/lint " + (described ? "설명 " : "한 줄 ") + DEC_18);
        assertThat(latest.similar()).isNotEmpty();
        for (LocalDate date : List.of(NOV_20, DEC_18, DEC_25, LocalDate.of(2026, 12, 1))) {
            assertThat(page("acme/lint", date))
                    .as("date=%s", date)
                    .usingRecursiveComparison()
                    .ignoringFields("headline", "intro", "introDays")
                    .isEqualTo(latest);
        }
    }

    @Test
    void 조회_수가_전체_소개_횟수와_date와_상관없이_일정하다() {
        for (int n = 0; n < 2; n++) {
            intro("o/few", day(n), 1, IntroVolume.FULL);
        }
        for (int n = 0; n < 30; n++) {
            intro("o/many", day(n), 2, IntroVolume.FULL);
        }
        flush();

        long few = statements("o/few", null);

        assertThat(page("o/many").introDays()).hasSize(30);
        assertThat(statements("o/many", null)).as("전체 소개 30번").isEqualTo(few);
        assertThat(statements("o/many", day(29))).as("가장 오래된 날").isEqualTo(few);
        assertThat(statements("o/many", day(40))).as("소개 없는 날").isEqualTo(few);
    }

    // ── 비슷한 레포 ───────────────────────────────────────────

    @Test
    void 비슷한_레포는_같은_분류와_겹치는_토픽_다음_토픽_다음_언어_순으로_3개까지_자기_자신_없이() {
        intro("me/self", day(1), 1, IntroVolume.FULL);
        describe("me/self", DescriptionKind.NEW, day(1), DescriptionCategory.DEV_TOOLS, null);
        info("me/self", 1, null, List.of("lint", "js", "ts"), "TypeScript");

        intro("cat/one-topic", day(3), 2, IntroVolume.FULL);
        describe("cat/one-topic", DescriptionKind.NEW, day(1), DescriptionCategory.DEV_TOOLS, null);
        info("cat/one-topic", 1, null, List.of("lint"), "Go");

        intro("cat/no-topic", day(1), 3, IntroVolume.FULL);
        describe("cat/no-topic", DescriptionKind.NEW, day(1), DescriptionCategory.DEV_TOOLS, null);
        info("cat/no-topic", 1, null, List.of(), "Go");

        intro("cat/two-topics", day(5), 4, IntroVolume.FULL);
        describe("cat/two-topics", DescriptionKind.NEW, day(1), DescriptionCategory.DEV_TOOLS, null);
        info("cat/two-topics", 1, null, List.of("js", "ts"), "Go");

        intro("other/three-topics", day(1), 5, IntroVolume.FULL);
        describe("other/three-topics", DescriptionKind.NEW, day(1), DescriptionCategory.DOCS, null);
        info("other/three-topics", 1, null, List.of("lint", "js", "ts"), "Go");

        intro("lang/same", day(1), 6, IntroVolume.FULL);
        info("lang/same", 1, null, List.of(), "TypeScript");
        flush();

        assertThat(page("me/self").similar())
                .containsExactly(
                        new SimilarRepoView(
                                "cat/two-topics",
                                "/repos/cat/two-topics",
                                DisplayText.tile(DescriptionCategory.DEV_TOOLS)),
                        new SimilarRepoView(
                                "cat/one-topic",
                                "/repos/cat/one-topic",
                                DisplayText.tile(DescriptionCategory.DEV_TOOLS)),
                        new SimilarRepoView(
                                "cat/no-topic",
                                "/repos/cat/no-topic",
                                DisplayText.tile(DescriptionCategory.DEV_TOOLS)));
    }

    @Test
    void 분류가_모자라면_토픽_그래도_모자라면_언어_최근_소개순() {
        intro("me/self", day(1), 1, IntroVolume.FULL);
        describe("me/self", DescriptionKind.NEW, day(1), DescriptionCategory.DEV_TOOLS, null);
        info("me/self", 1, null, List.of("lint", "js"), "TypeScript");

        intro("cat/same", day(4), 2, IntroVolume.FULL);
        describe("cat/same", DescriptionKind.NEW, day(1), DescriptionCategory.DEV_TOOLS, null);
        info("cat/same", 1, null, List.of(), "Go");

        intro("topic/one", day(1), 3, IntroVolume.FULL);
        info("topic/one", 1, null, List.of("js"), "Go");

        intro("lang/old", day(6), 4, IntroVolume.FULL);
        info("lang/old", 1, null, List.of(), "typescript");

        intro("lang/new", day(2), 5, IntroVolume.FULL);
        info("lang/new", 1, null, List.of(), "TypeScript");

        intro("none/match", day(0), 6, IntroVolume.FULL);
        info("none/match", 1, null, List.of("rust"), "Rust");
        flush();

        assertThat(page("me/self").similar())
                .extracting(SimilarRepoView::fullName)
                .containsExactly("cat/same", "topic/one", "lang/new");
    }

    @Test
    void 비슷한_레포는_계속_있는_레포_한_줄로_실린_날을_마지막_소개일로_보지_않고_그것만_있는_레포는_뺀다() {
        intro("me/self", day(1), 1, IntroVolume.FULL);
        info("me/self", 1, null, List.of(), "TypeScript");

        intro("lang/old", day(6), 2, IntroVolume.FULL);
        intro("lang/old", day(1), 3, IntroVolume.LINE).recordEntry(EntryKind.STAYING, day(6), null, null);
        info("lang/old", 1, null, List.of(), "TypeScript");

        intro("lang/new", day(3), 4, IntroVolume.FULL);
        info("lang/new", 1, null, List.of(), "TypeScript");

        intro("lang/staying", day(0), 5, IntroVolume.LINE).recordEntry(EntryKind.STAYING, day(9), null, null);
        info("lang/staying", 1, null, List.of(), "TypeScript");
        flush();

        assertThat(page("me/self").similar())
                .extracting(SimilarRepoView::fullName)
                .containsExactly("lang/new", "lang/old");
    }

    @Test
    void 레포_설명이_없는_레포는_토픽과_언어만_본다() {
        intro("me/self", day(1), 1, IntroVolume.FULL);
        info("me/self", 1, null, List.of("lint"), "Go");

        intro("cat/none", day(1), 2, IntroVolume.FULL);
        describe("cat/none", DescriptionKind.NEW, day(1), DescriptionCategory.OTHER, null);
        info("cat/none", 1, null, List.of(), "Rust");

        intro("topic/one", day(2), 3, IntroVolume.FULL);
        info("topic/one", 1, null, List.of("lint"), "Rust");
        intro("o/unpublished", day(0), 4, IntroVolume.FULL, DailyRunStatus.ANALYZING, 1, "Go");
        flush();

        assertThat(page("me/self").similar())
                .extracting(SimilarRepoView::fullName)
                .as("공개된 소개가 없는 레포는 후보가 아니다")
                .containsExactly("topic/one");
    }

    @Test
    void 비슷한_레포_타일의_분류는_보고_있는_레포가_아니라_그_레포의_현재_분류이고_설명이_없으면_other다() {
        intro("me/self", day(1), 1, IntroVolume.FULL);
        describe("me/self", DescriptionKind.NEW, day(1), DescriptionCategory.DEV_TOOLS, null);
        info("me/self", 1, null, List.of("lint", "js"), "TypeScript");

        intro("topic/docs", day(1), 2, IntroVolume.FULL);
        describe("topic/docs", DescriptionKind.NEW, day(3), DescriptionCategory.MEDIA, null);
        describe("topic/docs", DescriptionKind.REWRITE, day(1), DescriptionCategory.DOCS, "고침");
        info("topic/docs", 1, null, List.of("lint", "js"), "Go");

        intro("topic/none", day(1), 3, IntroVolume.FULL);
        info("topic/none", 1, null, List.of("lint"), "Go");

        intro("lang/security", day(1), 4, IntroVolume.FULL);
        describe("lang/security", DescriptionKind.NEW, day(1), DescriptionCategory.SECURITY, null);
        info("lang/security", 1, null, List.of(), "TypeScript");
        flush();

        assertThat(page("me/self").similar())
                .extracting(SimilarRepoView::fullName, s -> s.tile().category())
                .containsExactly(
                        tuple("topic/docs", "docs"), tuple("topic/none", "other"), tuple("lang/security", "security"));
    }

    // ── 조회 수 ─────────────────────────────────────────────

    private long statements(String fullName) {
        return statements(fullName, null);
    }

    private long statements(String fullName, @Nullable LocalDate date) {
        em.clear();
        Statistics stats =
                em.getEntityManagerFactory().unwrap(SessionFactory.class).getStatistics();
        stats.clear();
        RepoPageView page = page(fullName, date);
        assertThat(page.log()).isNotEmpty();
        return stats.getPrepareStatementCount();
    }

    @Test
    void 조회_수가_소개_기록_수와_상관없이_일정하다() {
        for (int n = 0; n < 3; n++) {
            intro("o/few", day(n), 1 + n, n == 0 ? IntroVolume.FULL : IntroVolume.SHORT);
        }
        describe("o/few", DescriptionKind.NEW, day(2), DescriptionCategory.DEV_TOOLS, null);
        describe("o/few", DescriptionKind.REWRITE, day(1), DescriptionCategory.DEV_TOOLS, "고침");
        for (int n = 0; n < 30; n++) {
            intro("o/many", day(n), 11 + n % 10, n % 3 == 0 ? IntroVolume.FULL : IntroVolume.SHORT);
        }
        describe("o/many", DescriptionKind.NEW, day(9), DescriptionCategory.DEV_TOOLS, null);
        for (int n = 0; n < 8; n++) {
            describe("o/many", DescriptionKind.REWRITE, day(8 - n), DescriptionCategory.DEV_TOOLS, "고침 " + n);
        }
        flush();

        long few = statements("o/few");
        long many = statements("o/many");

        assertThat(page("o/many").log()).hasSize(30);
        assertThat(jdbc.queryForObject(
                        "select count(*) from repo_description where repo_id = ?", Integer.class, id("o/many")))
                .isEqualTo(9);
        assertThat(many).as("소개 30번·판 9개(%d) = 소개 3번·판 2개(%d)", many, few).isEqualTo(few);
    }

    @Test
    void 조회_수가_비슷한_레포_수와_분류와_상관없이_일정하다() {
        intro("alone/repo", day(1), 1, IntroVolume.FULL);
        describe("alone/repo", DescriptionKind.NEW, day(1), DescriptionCategory.SECURITY, null);
        info("alone/repo", 1, null, List.of("alone"), "Zig");

        intro("me/self", day(1), 2, IntroVolume.FULL);
        describe("me/self", DescriptionKind.NEW, day(1), DescriptionCategory.DEV_TOOLS, null);
        info("me/self", 1, null, List.of("lint"), "TypeScript");
        intro("cat/same", day(1), 3, IntroVolume.FULL);
        describe("cat/same", DescriptionKind.NEW, day(1), DescriptionCategory.DEV_TOOLS, null);
        info("cat/same", 1, null, List.of(), "Go");
        intro("topic/docs", day(1), 4, IntroVolume.FULL);
        describe("topic/docs", DescriptionKind.NEW, day(1), DescriptionCategory.DOCS, null);
        info("topic/docs", 1, null, List.of("lint"), "Go");
        intro("lang/none", day(1), 5, IntroVolume.FULL);
        info("lang/none", 1, null, List.of(), "TypeScript");
        flush();

        assertThat(page("alone/repo").similar()).isEmpty();
        assertThat(page("me/self").similar()).hasSize(3);
        long none = statements("alone/repo");
        long three = statements("me/self");

        assertThat(three).as("비슷한 레포 3개 = 0개").isEqualTo(none).isLessThanOrEqualTo(8);
    }

    // ── 레포 교정 (BE-153, 02-architecture.md §4.9) ──────────────────

    @Test
    void 고친_분류와_한_문장_설명이_쓰이고_새_판이_생겨도_그대로다() {
        intro("acme/lint", day(1), 2, IntroVolume.SHORT);
        describe("acme/lint", DescriptionKind.NEW, day(3), DescriptionCategory.DEV_TOOLS, null);
        correct("acme/lint", DescriptionCategory.SECURITY, "운영자가 쓴 `한` 문장");
        flush();

        RepoPageView page = page("acme/lint");
        assertThat(page.summary()).isEqualTo("운영자가 쓴 한 문장");
        assertThat(page.headline()).as("전체 소개가 없으면 큰 제목도 한 문장 설명").isEqualTo("운영자가 쓴 한 문장");
        assertThat(page.categoryLabel()).isEqualTo("보안·암호");

        describe("acme/lint", DescriptionKind.REWRITE, day(1), DescriptionCategory.DOCS, "고침");
        flush();
        assertThat(page("acme/lint")).isEqualTo(page);
    }

    @Test
    void 한_칸만_고치면_다른_칸은_새_판의_AI_값이다() {
        intro("fix/category", day(1), 2, IntroVolume.SHORT);
        intro("fix/summary", day(1), 3, IntroVolume.SHORT);
        for (String name : List.of("fix/category", "fix/summary")) {
            describe(name, DescriptionKind.NEW, day(3), DescriptionCategory.DEV_TOOLS, null);
        }
        correct("fix/category", DescriptionCategory.SECURITY, null);
        correct("fix/summary", null, "고친 문장");
        for (String name : List.of("fix/category", "fix/summary")) {
            describe(name, DescriptionKind.REWRITE, day(1), DescriptionCategory.DOCS, "고침");
        }
        flush();

        assertThat(page("fix/category").categoryLabel()).isEqualTo("보안·암호");
        assertThat(page("fix/category").summary()).isEqualTo("fix/category 설명 " + day(1));
        assertThat(page("fix/summary").categoryLabel()).isEqualTo("문서·글");
        assertThat(page("fix/summary").summary()).isEqualTo("고친 문장");
    }

    @Test
    void 비슷한_레포는_보고_있는_레포와_후보_모두_고친_분류로_고르고_조회_수는_그대로다() {
        intro("me/self", day(1), 1, IntroVolume.FULL);
        describe("me/self", DescriptionKind.NEW, day(1), DescriptionCategory.DEV_TOOLS, null);
        intro("was/same", day(1), 2, IntroVolume.FULL, DailyRunStatus.SENT, 1, "Go");
        describe("was/same", DescriptionKind.NEW, day(1), DescriptionCategory.DEV_TOOLS, null);
        intro("now/same", day(1), 3, IntroVolume.FULL, DailyRunStatus.SENT, 1, "Go");
        describe("now/same", DescriptionKind.NEW, day(1), DescriptionCategory.DOCS, null);
        flush();
        assertThat(page("me/self").similar())
                .extracting(SimilarRepoView::fullName)
                .containsExactly("was/same");
        long before = statements("me/self");

        correct("me/self", DescriptionCategory.MEDIA, null);
        correct("now/same", DescriptionCategory.MEDIA, null);
        flush();

        assertThat(page("me/self").similar())
                .extracting(SimilarRepoView::fullName, s -> s.tile().category())
                .containsExactly(tuple("now/same", "media"));
        assertThat(statements("me/self")).isEqualTo(before);
    }

    // ── 꾸밈 기호 지우기 (BE-101, 02-architecture.md §6.3) ───────

    private void describeMarked(DescriptionKind kind, LocalDate date, String summary, @Nullable String changeNote) {
        RepoDescription base = describe("acme/lint", kind, date, DescriptionCategory.DEV_TOOLS, changeNote);
        jdbc.update("update repo_description set summary = ? where id = ?", summary, base.getId());
        em.clear();
    }

    @Test
    void 한_문장_설명에는_꾸밈_기호가_없다() {
        intro("acme/lint", day(5), 2, IntroVolume.FULL);
        describeMarked(DescriptionKind.NEW, day(5), "**옛** 설명", null);
        describeMarked(DescriptionKind.REWRITE, day(3), "**옛** 설명", "`--fix`가 **추가**됐어요");
        describeMarked(DescriptionKind.REWRITE, day(1), "**린트** 도구 `lint`예요", "****");

        RepoPageView page = page("acme/lint");

        assertThat(page.summary()).isEqualTo("린트 도구 lint예요");
    }

    @Test
    void 레포_설명이_없으면_쓰는_한_줄_소개에도_꾸밈_기호가_없다() {
        Introduction intro = intro("acme/lint", day(1), 2, IntroVolume.FULL);
        em.flush();
        jdbc.update("update introduction set one_liner = ? where id = ?", "**린트** `도구`", intro.getId());
        em.clear();

        assertThat(page("acme/lint").summary()).isEqualTo("린트 도구");
    }

    @Test
    void 소개_기록_한_줄에는_꾸밈_기호가_없고_이유가_기호뿐이면_hook을_쓴다() {
        Introduction withReason = intro("acme/lint", day(1), 2, IntroVolume.FULL);
        Introduction onlyMarks = intro("acme/lint", day(5), 3, IntroVolume.FULL);
        em.flush();
        String sql = "update introduction set reason = ?, hook = ? where id = ?";
        jdbc.update(sql, "**v2.0** `릴리스`", "hook", withReason.getId());
        jdbc.update(sql, "****", "**신인** `lint`", onlyMarks.getId());
        em.clear();

        assertThat(page("acme/lint").log()).extracting(IntroLogView::line).containsExactly("v2.0 릴리스", "신인 lint");
    }
}
