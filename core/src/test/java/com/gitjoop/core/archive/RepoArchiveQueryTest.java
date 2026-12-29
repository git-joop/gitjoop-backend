package com.gitjoop.core.archive;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.core.describe.DescriptionCategory;
import com.gitjoop.core.describe.DescriptionHow;
import com.gitjoop.core.describe.DescriptionKind;
import com.gitjoop.core.describe.RepoDescription;
import com.gitjoop.core.describe.RepoDescriptionContent;
import com.gitjoop.core.intro.DetailDoc;
import com.gitjoop.core.intro.EntryKind;
import com.gitjoop.core.intro.IntroVolume;
import com.gitjoop.core.intro.Introduction;
import com.gitjoop.core.repo.Repo;
import com.gitjoop.core.repo.RepoDetailSnapshot;
import com.gitjoop.core.repo.RepoInfo;
import com.gitjoop.core.run.DailyRun;
import com.gitjoop.core.run.DailyRunStatus;
import com.gitjoop.core.testsupport.DatabaseCleaner;
import com.gitjoop.core.testsupport.IntroductionBuilder;
import com.gitjoop.core.testsupport.PostgresContainerConfiguration;
import com.gitjoop.core.trending.TrendingEntry;
import com.gitjoop.core.trending.TrendingPeriod;
import com.gitjoop.core.trending.TrendingSnapshot;
import com.gitjoop.core.view.ChipView;
import com.gitjoop.core.view.HighlightSpan;
import com.gitjoop.core.view.HitView;
import com.gitjoop.core.view.OptionView;
import com.gitjoop.core.view.PageLinkView;
import com.gitjoop.core.view.RepoArchiveView;
import com.gitjoop.core.view.RepoRowView;
import com.gitjoop.core.view.TileView;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;
import org.assertj.core.groups.Tuple;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * BE-071 수용 기준 (02-architecture.md §6.7 W13 매개변수·목록·검색·걸린 곳·강조).
 * <ul>
 *   <li>{@code q}·{@code cat}·{@code lang}·{@code sort}·{@code page}: 틀린 값은 무시·기본값, 페이지는 끝으로 맞춤, 15개씩.</li>
 *   <li>검색은 모든 단어 AND, 대소문자 무시, {@code %}·{@code _}·{@code \}가 글자 그대로 찾아진다.</li>
 *   <li>이름·한 문장에 없는 단어로 걸리면 {@code hit}가 칸 순서의 첫 칸·앞 20자·뒤 70자이고 단어 부분이 {@code mark} 조각이다.</li>
 *   <li>레포 설명이 없는 레포는 분류로 거를 때 나오지 않고 "전체"에만 나온다. 분류 칩은 레포가 있는 분류만, 개수는 전체 기준이다.</li>
 *   <li>정렬 세 가지가 §6.7 순서이고, 별 수 없는 레포는 별 많은 순에서 맨 뒤다.</li>
 *   <li>레포 200개에서 W13 한 번에 도는 SQL 수가 레포 20개일 때와 같다(Hibernate 통계).</li>
 *   <li>BE-081: 계속 있는 레포({@code STAYING}) 한 줄로만 공개된 레포는 목록·검색에 없고, 마지막 소개일·소개 기록은
 *       새로 들어온 날({@code FIRST}·{@code RETURNED})만 센다.</li>
 * </ul>
 */
@DataJpaTest(properties = "spring.jpa.properties.hibernate.generate_statistics=true")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({PostgresContainerConfiguration.class, RepoArchiveQuery.class})
class RepoArchiveQueryTest {

    private static final Instant NOW = Instant.parse("2026-12-12T00:00:00Z");
    private static final LocalDate DAY = LocalDate.of(2026, 12, 9);

    @Autowired
    EntityManager em;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    RepoArchiveQuery query;

    private final Map<LocalDate, DailyRun> runs = new HashMap<>();
    private final Map<String, Repo> repos = new HashMap<>();

    @BeforeEach
    void setUp() {
        new DatabaseCleaner(jdbc).clean();
        runs.clear();
        repos.clear();
    }

    // ── 준비 도우미 ───────────────────────────────────────────

    private DailyRun run(LocalDate date, DailyRunStatus status) {
        return runs.computeIfAbsent(date, d -> {
            DailyRun run = new DailyRun(d, status, NOW);
            em.persist(run);
            em.persist(new TrendingSnapshot(run, TrendingPeriod.DAILY, true, 25, NOW));
            return run;
        });
    }

    private TrendingSnapshot snapshot(DailyRun run) {
        return em.createQuery("select s from TrendingSnapshot s where s.run = :run", TrendingSnapshot.class)
                .setParameter("run", run)
                .getSingleResult();
    }

    private Repo repo(String fullName) {
        return repos.computeIfAbsent(fullName, n -> {
            int slash = n.indexOf('/');
            Repo repo = new Repo(n.substring(0, slash), n.substring(slash + 1), DAY, NOW);
            em.persist(repo);
            return repo;
        });
    }

    /** 공개된 날({@code SENT}) 소개 1개와 그날 Trending 행. */
    private Introduction intro(String fullName, LocalDate date, int rank) {
        return intro(fullName, date, rank, DailyRunStatus.SENT, 1000, "Java", "trending desc");
    }

    private Introduction intro(
            String fullName,
            LocalDate date,
            int rank,
            DailyRunStatus status,
            int totalStars,
            @Nullable String language,
            @Nullable String trendingDescription) {
        DailyRun run = run(date, status);
        Repo repo = repo(fullName);
        em.persist(new TrendingEntry(snapshot(run), repo, rank, trendingDescription, language, totalStars, 10));
        return IntroductionBuilder.introduction(run, repo, rank, IntroVolume.FULL, NOW)
                .with(i -> i.fixFinalVolume(NOW))
                .save(em);
    }

    private RepoDescription describe(
            String fullName,
            DescriptionCategory category,
            String summary,
            List<String> features,
            List<String> what,
            DescriptionHow how,
            List<String> who) {
        Repo repo = repo(fullName);
        DailyRun run = runs.values().iterator().next();
        RepoDetailSnapshot snapshot = new RepoDetailSnapshot(repo, run, true, NOW);
        em.persist(snapshot);
        RepoDescription d = new RepoDescription(
                Objects.requireNonNull(repo.getId()),
                DescriptionKind.NEW,
                DAY,
                new RepoDescriptionContent(summary, features, category, what, how, who, null),
                Objects.requireNonNull(snapshot.getId()),
                NOW);
        em.persist(d);
        return d;
    }

    private RepoDescription describe(String fullName, DescriptionCategory category, String summary) {
        return describe(fullName, category, summary, List.of("기능"), List.of("무엇"), how(), List.of("누구"));
    }

    private static DescriptionHow how() {
        return new DescriptionHow(List.of("어떻게"), null);
    }

    private void info(
            String fullName, int stars, List<String> topics, @Nullable String language, @Nullable String desc) {
        repo(fullName).updateInfo(new RepoInfo(stars, null, null, topics, language, desc), DAY);
    }

    private void flush() {
        em.flush();
        em.clear();
    }

    private RepoArchiveView view(
            @Nullable String q,
            @Nullable String cat,
            @Nullable String lang,
            @Nullable String sort,
            @Nullable String page) {
        return query.archive(q, cat, lang, sort, page);
    }

    private RepoArchiveView search(String q) {
        return view(q, null, null, null, null);
    }

    private static List<String> names(RepoArchiveView view) {
        return view.rows().stream().map(RepoArchiveQueryTest::fullName).toList();
    }

    private static String fullName(RepoRowView row) {
        return text(row.owner()) + "/" + text(row.name());
    }

    private static String text(List<HighlightSpan> spans) {
        return spans.stream().map(HighlightSpan::text).collect(Collectors.joining());
    }

    private static List<String> marks(List<HighlightSpan> spans) {
        return spans.stream()
                .filter(HighlightSpan::mark)
                .map(HighlightSpan::text)
                .toList();
    }

    private static LocalDate day(int n) {
        return DAY.minusDays(n);
    }

    // ── 목록 ────────────────────────────────────────────────

    @Test
    void 아카이브_레포는_공개된_날_소개가_있는_레포만이고_한_레포_한_줄이다() {
        intro("o/sent", day(1), 1);
        intro("o/sent", day(2), 2);
        intro("o/running", day(0), 1, DailyRunStatus.ANALYZING, 1, "Java", null);
        DailyRun sent = run(day(1), DailyRunStatus.SENT);
        em.persist(new TrendingEntry(snapshot(sent), repo("o/trending-only"), 30, null, null, 5, 1));
        flush();

        RepoArchiveView view = view(null, null, null, null, null);

        assertThat(names(view)).containsExactly("o/sent");
        assertThat(view.countLabel()).isEqualTo("저장소 1개");
        assertThat(view.empty()).isFalse();
        assertThat(view.archiveEmpty()).isFalse();
        assertThat(view.datesUrl()).isEqualTo("/archive/dates");
        assertThat(view.pager()).isNull();
    }

    /** 공개된 날 계속 있는 레포 한 줄({@code STAYING}). */
    private Introduction staying(String fullName, LocalDate date, int rank) {
        return IntroductionBuilder.saved(intro(fullName, date, rank))
                .finalVolume(IntroVolume.LINE)
                .with(i -> i.recordEntry(EntryKind.STAYING, date.minusDays(1), null, null))
                .save(em);
    }

    @Test
    void 계속_있는_레포_한_줄로만_공개된_레포는_목록과_검색에_없다() {
        intro("o/new", day(1), 1);
        staying("o/stay-only", day(1), 2);
        staying("o/stay-only", day(0), 3);
        flush();

        assertThat(names(view(null, null, null, null, null))).containsExactly("o/new");
        assertThat(view(null, null, null, null, null).countLabel()).isEqualTo("저장소 1개");
        assertThat(names(search("stay-only"))).isEmpty();
        assertThat(names(search("o/"))).containsExactly("o/new");
    }

    @Test
    void 마지막_소개일과_정렬은_새로_들어온_날만_센다() {
        intro("o/early", day(5), 1);
        staying("o/early", day(0), 1);
        intro("o/middle", day(2), 2);
        flush();

        Map<String, RepoRowView> rows = view(null, null, null, null, null).rows().stream()
                .collect(Collectors.toMap(RepoArchiveQueryTest::fullName, r -> r));

        assertThat(rows.get("o/early").lastIntroLabel())
                .as("STAYING 날(12월 9일)이 아니라 FIRST 날")
                .isEqualTo("마지막 소개 2026년 12월 4일");
        assertThat(names(view(null, null, null, null, null)))
                .as("recent: 마지막 소개일 최신순")
                .containsExactly("o/middle", "o/early");
    }

    @Test
    void 계속_있는_레포_한_줄의_글은_소개_기록으로_찾지_않는다() {
        IntroductionBuilder.saved(intro("o/kept", day(3), 1)).reason("처음이유").save(em);
        Introduction line = staying("o/kept", day(1), 1);
        IntroductionBuilder.saved(line).reason("계속이유").save(em);
        IntroductionBuilder.saved(line).hook("계속훅").save(em);
        flush();

        assertThat(names(search("처음이유"))).containsExactly("o/kept");
        assertThat(names(search("계속이유"))).isEmpty();
        assertThat(names(search("계속훅"))).isEmpty();
    }

    @Test
    void 검색어의_NUL은_지우고_찾는다() {
        for (int i = 0; i < 16; i++) {
            intro("photo/p" + i, day(1), i + 1);
            describe("photo/p" + i, DescriptionCategory.MEDIA, "사진 도구");
        }
        intro("text/ninja", day(2), 1);
        flush();

        assertThat(search("\0")).isEqualTo(view(null, null, null, null, null));
        assertThat(search(" \0 ")).isEqualTo(view(null, null, null, null, null));

        RepoArchiveView withNul = search("사\0진");
        assertThat(withNul).isEqualTo(search("사진"));
        assertThat(withNul.countLabel()).isEqualTo("저장소 16개");
        assertThat(withNul.query()).isEqualTo("사진");
        assertThat(withNul.pager()).isNotNull();
        assertThat(withNul.toString()).doesNotContain("\0", "%00");
    }

    @Test
    void 검색어의_NUL은_공백_지우기와_50자_자르기보다_먼저_지운다() {
        assertThat(search("\0 사진 \0").query()).isEqualTo("사진");
        assertThat(search("\0".repeat(50) + "가".repeat(51)).query()).isEqualTo("가".repeat(50));
    }

    @Test
    void 아카이브가_비면_빈_모델이다() {
        RepoArchiveView view = view(null, null, null, null, null);

        assertThat(view.rows()).isEmpty();
        assertThat(view.empty()).isTrue();
        assertThat(view.archiveEmpty()).isTrue();
        assertThat(view.countLabel()).isEqualTo("저장소 0개");
        assertThat(view.categories()).containsExactly(new ChipView("전체", "0", "/archive", true));
        assertThat(view.languages()).containsExactly(new OptionView("", "모든 언어", true));
        assertThat(view.pager()).isNull();
        assertThat(view.query()).isEmpty();
        assertThat(view.language()).isEmpty();
        assertThat(view.sort()).isEqualTo("recent");
    }

    @Test
    void 목록_한_줄의_칸() {
        Introduction old = intro("Octo/described", day(5), 3);
        IntroductionBuilder.saved(old).oneLiner("예전 한 줄").save(em);
        intro("Octo/described", DAY, 2);
        describe("Octo/described", DescriptionCategory.DOCS, "레포 설명 한 문장");
        info("Octo/described", 213_894, List.of(), "Rust", null);

        Introduction full = intro("x/plain", day(3), 4, DailyRunStatus.SENT, 45_299, "Go", null);
        IntroductionBuilder.saved(full).oneLiner("오래된 전체 소개").save(em);
        Introduction newer = intro("x/plain", day(2), 5, DailyRunStatus.SENT, 45_299, "Go", null);
        IntroductionBuilder.saved(newer).oneLiner("최근 전체 소개").save(em);
        Introduction shortOne = intro("x/plain", day(1), 6, DailyRunStatus.SENT, 46_000, null, null);
        IntroductionBuilder.saved(shortOne).finalVolume(IntroVolume.SHORT).save(em);
        IntroductionBuilder.saved(shortOne).oneLiner("짧은 소개는 쓰지 않음").save(em);
        intro("x/plain", DAY.plusDays(1), 7, DailyRunStatus.ANALYZING, 99_999, "C", null);

        IntroductionBuilder.saved(intro("y/bare", day(4), 9, DailyRunStatus.SENT, 5678, null, null))
                .finalVolume(IntroVolume.SHORT)
                .save(em);
        flush();

        Map<String, RepoRowView> rows = view(null, null, null, null, null).rows().stream()
                .collect(Collectors.toMap(RepoArchiveQueryTest::fullName, r -> r));

        RepoRowView described = rows.get("Octo/described");
        assertThat(described.pageUrl()).isEqualTo("/repos/Octo/described");
        assertThat(described.tile()).isEqualTo(new TileView("O", "docs"));
        assertThat(text(described.summary())).isEqualTo("레포 설명 한 문장");
        assertThat(described.categoryLabel()).isEqualTo("문서·글");
        assertThat(described.language()).as("레포 정보 칸").isEqualTo("Rust");
        assertThat(described.languageTone()).isEqualTo("rust");
        assertThat(described.starsLabel()).as("레포 정보 칸").isEqualTo("213.8k");
        assertThat(described.lastIntroLabel()).isEqualTo("마지막 소개 2026년 12월 9일");
        assertThat(described.hit()).isNull();

        RepoRowView plain = rows.get("x/plain");
        assertThat(text(plain.summary())).as("가장 최근 공개 전체 소개의 oneLiner").isEqualTo("최근 전체 소개");
        assertThat(plain.categoryLabel()).isNull();
        assertThat(plain.tile()).as("레포 설명이 없는 레포").isEqualTo(new TileView("X", "other"));
        assertThat(plain.language()).as("마지막 공개된 날의 Trending 언어(없음)").isNull();
        assertThat(plain.languageTone()).isNull();
        assertThat(plain.starsLabel()).as("가장 최근 공개된 날의 총 스타").isEqualTo("46.0k");
        assertThat(plain.lastIntroLabel()).isEqualTo("마지막 소개 2026년 12월 8일");

        RepoRowView bare = rows.get("y/bare");
        assertThat(bare.summary()).isEmpty();
        assertThat(bare.starsLabel()).isEqualTo("5,678");
        assertThat(bare.language()).isNull();
        assertThat(bare.languageTone()).isNull();
    }

    @Test
    void 언어_점은_표의_값이고_표에_없는_언어는_other_언어가_없거나_비면_null이다() {
        intro("o/csharp", day(1), 1, DailyRunStatus.SENT, 10, "C#", null);
        intro("o/elixir", day(1), 2, DailyRunStatus.SENT, 10, "Elixir", null);
        intro("o/none", day(1), 3, DailyRunStatus.SENT, 10, null, null);
        intro("o/blank", day(1), 4, DailyRunStatus.SENT, 10, " ", null);
        flush();

        Map<String, Optional<String>> tones = view(null, null, null, null, null).rows().stream()
                .collect(Collectors.toMap(RepoArchiveQueryTest::fullName, r -> Optional.ofNullable(r.languageTone())));

        assertThat(tones)
                .containsOnly(
                        Map.entry("o/csharp", Optional.of("csharp")),
                        Map.entry("o/elixir", Optional.of("other")),
                        Map.entry("o/none", Optional.empty()),
                        Map.entry("o/blank", Optional.empty()));
    }

    @Test
    void 언어는_레포_정보_칸이_없으면_마지막_공개된_날_Trending_언어이고_선택지는_이름순이다() {
        intro("o/a", day(2), 1, DailyRunStatus.SENT, 10, "Python", null);
        intro("o/a", day(1), 1, DailyRunStatus.SENT, 10, "Go", null);
        intro("o/b", day(1), 2, DailyRunStatus.SENT, 10, "python", null);
        intro("o/c", day(1), 3, DailyRunStatus.SENT, 10, "C", null);
        info("o/c", 5, List.of(), "TypeScript", null);
        intro("o/d", day(1), 4, DailyRunStatus.SENT, 10, null, null);
        flush();

        RepoArchiveView view = view(null, null, null, null, null);

        assertThat(view.languages()).extracting(OptionView::value).containsExactly("", "Go", "python", "TypeScript");
        assertThat(view.languages().getFirst()).isEqualTo(new OptionView("", "모든 언어", true));
    }

    // ── 매개변수 ────────────────────────────────────────────

    private void manyRepos(int count) {
        for (int n = 0; n < count; n++) {
            intro(String.format("o/r%02d", n), day(n % 40), 1 + n % 25);
        }
        flush();
    }

    @Test
    void 한_페이지는_15개이고_페이지_번호는_틀리면_1_끝보다_크면_마지막() {
        manyRepos(32);

        RepoArchiveView first = view(null, null, null, null, null);
        assertThat(first.countLabel()).isEqualTo("저장소 32개");
        assertThat(first.rows()).hasSize(15);
        assertThat(first.pager().prevUrl()).isNull();
        assertThat(first.pager().nextUrl()).isEqualTo("/archive?page=2");
        assertThat(first.pager().pages())
                .containsExactly(
                        new PageLinkView("1", "/archive", true),
                        new PageLinkView("2", "/archive?page=2", false),
                        new PageLinkView("3", "/archive?page=3", false));

        assertThat(view(null, null, null, null, "2").rows()).hasSize(15);
        RepoArchiveView last = view(null, null, null, null, "99");
        assertThat(last.rows()).hasSize(2);
        for (String huge : new String[] {"2147483648", "99999999999999999999", " 4 "}) {
            assertThat(view(null, null, null, null, huge).rows()).as(huge).isEqualTo(last.rows());
        }
        assertThat(last.pager().nextUrl()).isNull();
        assertThat(last.pager().prevUrl()).isEqualTo("/archive?page=2");
        assertThat(last.pager().pages())
                .filteredOn(PageLinkView::current)
                .extracting(PageLinkView::label)
                .containsExactly("3");

        for (String wrong : new String[] {"abc", "0", "-3", "", "1.5"}) {
            RepoArchiveView v = view(null, null, null, null, wrong);
            assertThat(v.rows()).as(wrong).isEqualTo(first.rows());
            assertThat(v.pager().pages().getFirst().current()).as(wrong).isTrue();
        }
    }

    @Test
    void 모르는_분류_언어_정렬은_없는_것으로_본다() {
        intro("o/a", day(1), 1, DailyRunStatus.SENT, 10, "Java", null);
        intro("o/b", day(2), 2, DailyRunStatus.SENT, 99, "Go", null);
        describe("o/a", DescriptionCategory.DOCS, "a");
        flush();
        RepoArchiveView base = view(null, null, null, null, null);

        RepoArchiveView wrong = view(null, "Docs", "Cobol", "popular", null);

        assertThat(wrong).isEqualTo(base);
        assertThat(wrong.sort()).isEqualTo("recent");
        assertThat(wrong.language()).isEmpty();
        assertThat(wrong.categories().getFirst().current()).isTrue();
        assertThat(wrong.sorts())
                .containsExactly(
                        new OptionView("recent", "최근 소개순", true),
                        new OptionView("stars", "별 많은 순", false),
                        new OptionView("name", "이름순", false));
    }

    @Test
    void 고른_분류_코드는_category이고_없거나_모르는_코드면_빈_글자다() {
        intro("o/a", day(1), 1);
        describe("o/a", DescriptionCategory.AI_LLM, "에이아이");
        flush();

        assertThat(view(null, "ai-llm", null, null, null).category()).isEqualTo("ai-llm");
        assertThat(view(null, null, null, null, null).category()).isEmpty();
        assertThat(view(null, "Docs", null, null, null).category()).isEmpty();
        assertThat(view(null, "nope", null, null, null).category()).isEmpty();
    }

    @Test
    void 언어는_대소문자_없이_목록의_값으로_고른다() {
        intro("o/a", day(1), 1, DailyRunStatus.SENT, 10, "Java", null);
        intro("o/b", day(2), 2, DailyRunStatus.SENT, 10, "Go", null);
        flush();

        RepoArchiveView view = view(null, null, "JAVA", null, null);

        assertThat(names(view)).containsExactly("o/a");
        assertThat(view.language()).isEqualTo("Java");
        assertThat(view.languages())
                .filteredOn(OptionView::selected)
                .extracting(OptionView::value)
                .containsExactly("Java");
    }

    @Test
    void 서버가_만드는_링크는_다른_매개변수를_유지하고_기본값은_뺀다() {
        manyRepos(40);
        for (int n = 0; n < 40; n++) {
            describe(String.format("o/r%02d", n), DescriptionCategory.DOCS, "pdf 도구 " + n);
        }
        flush();

        RepoArchiveView view = view("pdf 도구", "docs", "java", "stars", "2");

        assertThat(view.query()).isEqualTo("pdf 도구");
        assertThat(view.categories())
                .containsExactly(
                        new ChipView("전체", "40", "/archive?q=pdf%20%EB%8F%84%EA%B5%AC&lang=Java&sort=stars", false),
                        new ChipView(
                                "문서·글",
                                "40",
                                "/archive?q=pdf%20%EB%8F%84%EA%B5%AC&cat=docs&lang=Java&sort=stars",
                                true));
        assertThat(view.pager().prevUrl())
                .isEqualTo("/archive?q=pdf%20%EB%8F%84%EA%B5%AC&cat=docs&lang=Java&sort=stars");
        assertThat(view.pager().nextUrl())
                .isEqualTo("/archive?q=pdf%20%EB%8F%84%EA%B5%AC&cat=docs&lang=Java&sort=stars&page=3");

        RepoArchiveView plain = view(null, null, null, "recent", "1");
        assertThat(plain.categories().get(1).url()).isEqualTo("/archive?cat=docs");
        assertThat(plain.pager().nextUrl()).isEqualTo("/archive?page=2");
    }

    @Test
    void 검색어는_앞뒤_공백을_지우고_50자까지_단어_앞_5개만_쓴다() {
        intro("o/a", day(1), 1);
        describe("o/a", DescriptionCategory.DOCS, "one two three four five");
        flush();

        assertThat(search("  one   two\tthree four five 없는말  ").rows())
                .as("6번째 단어는 버림")
                .hasSize(1);
        assertThat(search("  one   two\tthree four five 없는말  ").query()).isEqualTo("one   two\tthree four five 없는말");
        assertThat(search("없는말 one two three four five").rows()).isEmpty();

        String longQuery = "one " + "x".repeat(60);
        RepoArchiveView cut = search(longQuery);
        assertThat(cut.query()).hasSize(50).isEqualTo(longQuery.substring(0, 50));
        assertThat(search("   ").query()).isEmpty();
        assertThat(search("   ").rows()).hasSize(1);
    }

    // ── 검색 ────────────────────────────────────────────────

    @Test
    void 검색은_모든_단어_AND이고_대소문자를_가리지_않는다() {
        intro("o/alpha", day(1), 1);
        describe("o/alpha", DescriptionCategory.DOCS, "PDF 변환 도구");
        intro("o/beta", day(2), 2);
        describe(
                "o/beta",
                DescriptionCategory.MEDIA,
                "사진 정리",
                List.of("PDF 내보내기", "사진 백업"),
                List.of("무엇"),
                how(),
                List.of("누구"));
        flush();

        assertThat(names(search("pdf"))).containsExactlyInAnyOrder("o/alpha", "o/beta");
        assertThat(names(search("Pdf 사진"))).containsExactly("o/beta");
        assertThat(names(search("pdf 사진 없는말"))).isEmpty();
        assertThat(names(search("ALPHA"))).containsExactly("o/alpha");
        assertThat(search("pdf 사진 없는말").empty()).isTrue();
        assertThat(search("pdf 사진 없는말").archiveEmpty()).isFalse();
        assertThat(search("pdf 사진 없는말").countLabel()).isEqualTo("저장소 0개");
    }

    @Test
    void 퍼센트_밑줄_역슬래시는_글자_그대로_찾는다() {
        intro("o/percent", day(1), 1);
        describe("o/percent", DescriptionCategory.DOCS, "100% 무료");
        intro("o/no-percent", day(1), 2);
        describe("o/no-percent", DescriptionCategory.DOCS, "1000 무료");
        intro("o/under", day(1), 3);
        describe("o/under", DescriptionCategory.DOCS, "snake_case 이름");
        intro("o/no-under", day(1), 4);
        describe("o/no-under", DescriptionCategory.DOCS, "snakeXcase 이름");
        intro("o/slash", day(1), 5);
        describe("o/slash", DescriptionCategory.DOCS, "C:\\dir 경로");
        intro("o/no-slash", day(1), 6);
        describe("o/no-slash", DescriptionCategory.DOCS, "C:dir 경로");
        flush();

        assertThat(names(search("100%"))).containsExactly("o/percent");
        assertThat(names(search("e_c"))).containsExactly("o/under");
        assertThat(names(search("C:\\dir"))).containsExactly("o/slash");
        assertThat(names(search("%"))).containsExactly("o/percent");
        assertThat(names(search("_"))).containsExactly("o/under");
        assertThat(names(search("\\"))).containsExactly("o/slash");
    }

    @Test
    void 찾는_곳은_이름_한_문장_주요_기능_레포_설명_토픽_소개_기록_GitHub_설명이고_꾸밈은_지운다() {
        intro("o/name-hit", day(1), 1);
        IntroductionBuilder.saved(intro("o/one-liner", day(1), 2))
                .oneLiner("한줄에만")
                .save(em);
        intro("o/feature", day(1), 3);
        describe("o/feature", DescriptionCategory.DOCS, "s", List.of("기능에만"), List.of("w"), how(), List.of("w"));
        intro("o/what", day(1), 4);
        describe("o/what", DescriptionCategory.DOCS, "s", List.of("f"), List.of("`npm`으로 **설치**"), how(), List.of("w"));
        intro("o/how", day(1), 5);
        describe(
                "o/how",
                DescriptionCategory.DOCS,
                "s",
                List.of("f"),
                List.of("w"),
                new DescriptionHow(List.of("동작에만"), null),
                List.of("w"));
        intro("o/flow", day(1), 6);
        describe(
                "o/flow",
                DescriptionCategory.DOCS,
                "s",
                List.of("f"),
                List.of("w"),
                new DescriptionHow(List.of("p"), List.of(new DetailDoc.FlowStep("단계이름", "단계설명"))),
                List.of("w"));
        intro("o/who", day(1), 7);
        describe("o/who", DescriptionCategory.DOCS, "s", List.of("f"), List.of("w"), how(), List.of("누구에만"));
        intro("o/topic", day(1), 8);
        info("o/topic", 1, List.of("topic-only"), null, null);
        IntroductionBuilder.saved(intro("o/reason", day(1), 9)).reason("이유에만").save(em);
        IntroductionBuilder.saved(intro("o/hook", day(1), 10)).hook("훅에만").save(em);
        Introduction both = intro("o/reason-first", day(1), 11);
        IntroductionBuilder.saved(both).reason("이유").save(em);
        IntroductionBuilder.saved(both).hook("훅은무시").save(em);
        intro("o/gh", day(1), 12);
        info("o/gh", 1, List.of(), null, "Only in GitHub");
        intro("o/trending-desc", day(1), 13, DailyRunStatus.SENT, 1, null, "trending description only");
        flush();

        assertThat(names(search("name-hit"))).containsExactly("o/name-hit");
        assertThat(names(search("한줄에만"))).containsExactly("o/one-liner");
        assertThat(names(search("기능에만"))).containsExactly("o/feature");
        assertThat(names(search("npm으로 설치"))).containsExactly("o/what");
        assertThat(names(search("동작에만"))).containsExactly("o/how");
        assertThat(names(search("단계이름"))).containsExactly("o/flow");
        assertThat(names(search("단계설명"))).containsExactly("o/flow");
        assertThat(names(search("누구에만"))).containsExactly("o/who");
        assertThat(names(search("TOPIC-ONLY"))).containsExactly("o/topic");
        assertThat(names(search("이유에만"))).containsExactly("o/reason");
        assertThat(names(search("훅에만"))).containsExactly("o/hook");
        assertThat(names(search("훅은무시"))).as("reason이 있으면 hook은 찾지 않음").isEmpty();
        assertThat(names(search("only in github"))).containsExactly("o/gh");
        assertThat(names(search("trending description"))).containsExactly("o/trending-desc");
    }

    // ── 걸린 곳·강조 ─────────────────────────────────────────

    @Test
    void 이름과_한_문장에_모든_단어가_있으면_hit가_없고_단어가_mark_조각이다() {
        intro("Photo/Box", day(1), 1);
        describe(
                "Photo/Box",
                DescriptionCategory.MEDIA,
                "사진 보관함, 사진 백업",
                List.of("사진"),
                List.of("w"),
                how(),
                List.of("w"));
        flush();

        RepoRowView row = search("photo 사진").rows().getFirst();

        assertThat(row.hit()).isNull();
        assertThat(row.owner()).containsExactly(new HighlightSpan("Photo", true));
        assertThat(row.name()).containsExactly(new HighlightSpan("Box", false));
        assertThat(row.summary())
                .containsExactly(
                        new HighlightSpan("사진", true),
                        new HighlightSpan(" 보관함, ", false),
                        new HighlightSpan("사진", true),
                        new HighlightSpan(" 백업", false));
        assertThat(view(null, null, null, null, null).rows().getFirst().owner())
                .containsExactly(new HighlightSpan("Photo", false));
    }

    @Test
    void owner_name_꼴_검색어도_이름에서_mark하고_owner와_name_조각으로_나눈다() {
        intro("facebook/react", day(1), 1);
        flush();

        RepoRowView row = search("Facebook/Re").rows().getFirst();

        assertThat(row.hit()).isNull();
        assertThat(row.owner()).containsExactly(new HighlightSpan("facebook", true));
        assertThat(row.name()).containsExactly(new HighlightSpan("re", true), new HighlightSpan("act", false));
        assertThat(search("book/react").rows().getFirst().owner())
                .containsExactly(new HighlightSpan("face", false), new HighlightSpan("book", true));
    }

    @Test
    void 걸린_곳은_칸_순서의_첫_칸이고_여러_글은_가운데점으로_잇는다() {
        IntroductionBuilder.saved(intro("o/gallery", day(1), 1))
                .reason("사진 이야기")
                .save(em);
        describe(
                "o/gallery",
                DescriptionCategory.MEDIA,
                "보관함",
                List.of("앨범 정리", "사진 백업"),
                List.of("사진 설명"),
                how(),
                List.of("w"));
        info("o/gallery", 1, List.of("사진"), null, "photo");
        flush();

        RepoRowView row = search("gallery 사진").rows().getFirst();

        assertThat(row.hit())
                .isEqualTo(new HitView(
                        "저장소 설명",
                        List.of(
                                new HighlightSpan("앨범 정리 · ", false),
                                new HighlightSpan("사진", true),
                                new HighlightSpan(" 백업 · ", false),
                                new HighlightSpan("사진", true),
                                new HighlightSpan(" 설명 · 어떻게 · w", false))));
        assertThat(marks(row.name())).containsExactly("gallery");
    }

    @Test
    void 걸린_곳의_다음_칸들() {
        intro("o/desc", day(1), 1);
        describe(
                "o/desc",
                DescriptionCategory.DOCS,
                "s",
                List.of("f"),
                List.of("첫 문단"),
                new DescriptionHow(List.of("**굵게** 동작"), List.of(new DetailDoc.FlowStep("받기", "`fetch`로 받음"))),
                List.of("누구"));
        intro("o/topic", day(1), 2);
        info("o/topic", 1, List.of("cli", "pdf-tools"), null, null);
        Introduction older = intro("o/log", day(3), 3);
        IntroductionBuilder.saved(older).reason("예전 pdf 이유").save(em);
        IntroductionBuilder.saved(intro("o/log", day(1), 4)).hook("최근 pdf 훅").save(em);
        intro("o/gh", day(1), 5, DailyRunStatus.SENT, 1, null, "A PDF tool");
        flush();

        Map<String, HitView> hits = search("pdf").rows().stream()
                .collect(Collectors.toMap(RepoArchiveQueryTest::fullName, RepoRowView::hit));
        assertThat(hits.get("o/topic"))
                .isEqualTo(new HitView(
                        "토픽",
                        List.of(
                                new HighlightSpan("cli · ", false),
                                new HighlightSpan("pdf", true),
                                new HighlightSpan("-tools", false))));
        assertThat(hits.get("o/log"))
                .isEqualTo(new HitView(
                        "소개 기록",
                        List.of(
                                new HighlightSpan("최근 ", false),
                                new HighlightSpan("pdf", true),
                                new HighlightSpan(" 훅 · 예전 ", false),
                                new HighlightSpan("pdf", true),
                                new HighlightSpan(" 이유", false))));
        assertThat(hits.get("o/gh"))
                .isEqualTo(new HitView(
                        "GitHub 설명",
                        List.of(
                                new HighlightSpan("A ", false),
                                new HighlightSpan("PDF", true),
                                new HighlightSpan(" tool", false))));

        HitView desc = search("fetch").rows().getFirst().hit();
        assertThat(desc)
                .isEqualTo(new HitView(
                        "저장소 설명",
                        List.of(
                                new HighlightSpan("…첫 문단 · 굵게 동작 · 받기 · ", false),
                                new HighlightSpan("fetch", true),
                                new HighlightSpan("로 받음 · 누구", false))));
    }

    @Test
    void 걸린_곳은_처음_걸린_자리의_앞_20자_뒤_70자이고_잘린_쪽에_말줄임표() {
        String before = "가".repeat(30);
        String after = "나".repeat(100);
        intro("o/long", day(1), 1);
        describe(
                "o/long",
                DescriptionCategory.DOCS,
                "s",
                List.of(before + "단어" + after + "단어"),
                List.of("w"),
                how(),
                List.of("w"));
        intro("o/short", day(1), 2);
        describe("o/short", DescriptionCategory.DOCS, "s", List.of("단어 앞"), List.of("w"), how(), List.of("w"));
        flush();

        Map<String, HitView> hits = search("단어").rows().stream()
                .collect(Collectors.toMap(RepoArchiveQueryTest::fullName, RepoRowView::hit));

        assertThat(hits.get("o/long").spans())
                .containsExactly(
                        new HighlightSpan("…" + "가".repeat(20), false),
                        new HighlightSpan("단어", true),
                        new HighlightSpan("나".repeat(68) + "…", false));
        assertThat(hits.get("o/short").spans())
                .containsExactly(new HighlightSpan("단어", true), new HighlightSpan(" 앞 · w · 어떻게 · w", false));
    }

    // ── 분류 ────────────────────────────────────────────────

    @Test
    void 레포_설명이_없는_레포는_분류로_거를_때_나오지_않고_칩은_레포가_있는_분류만_전체_기준_개수다() {
        intro("o/ai1", day(1), 1);
        describe("o/ai1", DescriptionCategory.AI_LLM, "에이아이 하나");
        intro("o/ai2", day(2), 2);
        describe("o/ai2", DescriptionCategory.AI_LLM, "에이아이 둘");
        intro("o/docs", day(3), 3);
        describe("o/docs", DescriptionCategory.DOCS, "문서");
        intro("o/none", day(4), 4);
        intro("o/other", day(5), 5);
        describe("o/other", DescriptionCategory.OTHER, "기타");
        flush();

        RepoArchiveView all = view(null, null, null, null, null);
        assertThat(names(all)).containsExactly("o/ai1", "o/ai2", "o/docs", "o/none", "o/other");
        assertThat(all.categories())
                .containsExactly(
                        new ChipView("전체", "5", "/archive", true),
                        new ChipView("AI·LLM", "2", "/archive?cat=ai-llm", false),
                        new ChipView("문서·글", "1", "/archive?cat=docs", false),
                        new ChipView("기타", "1", "/archive?cat=other", false));

        RepoArchiveView ai = view(null, "ai-llm", null, null, null);
        assertThat(names(ai)).containsExactly("o/ai1", "o/ai2");
        assertThat(ai.categories())
                .filteredOn(ChipView::current)
                .extracting(ChipView::label)
                .containsExactly("AI·LLM");

        RepoArchiveView searched = view("둘", "ai-llm", null, null, null);
        assertThat(names(searched)).containsExactly("o/ai2");
        assertThat(searched.categories())
                .extracting(ChipView::label, ChipView::countLabel)
                .as("개수는 거르기·검색과 상관없이 전체 기준")
                .containsExactly(
                        Tuple.tuple("전체", "5"),
                        Tuple.tuple("AI·LLM", "2"),
                        Tuple.tuple("문서·글", "1"),
                        Tuple.tuple("기타", "1"));

        for (DescriptionCategory c : DescriptionCategory.values()) {
            String code = c.name().toLowerCase(Locale.ROOT).replace('_', '-');
            assertThat(names(view(null, code, null, null, null))).as(code).doesNotContain("o/none");
        }
        assertThat(view(null, "media", null, null, null).empty()).isTrue();
    }

    @Test
    void 타일의_분류는_그_줄_레포의_분류_코드이고_레포_설명이_없으면_other다() {
        int rank = 1;
        for (DescriptionCategory c : DescriptionCategory.values()) {
            String name = "o/" + c.name().toLowerCase(Locale.ROOT);
            intro(name, day(1), rank++);
            describe(name, c, "설명");
        }
        intro("o/none", day(1), rank);
        flush();

        assertThat(view(null, null, null, "name", null).rows())
                .extracting(RepoArchiveQueryTest::fullName, r -> r.tile().category(), RepoRowView::categoryLabel)
                .containsExactlyInAnyOrder(
                        Tuple.tuple("o/ai_llm", "ai-llm", "AI·LLM"),
                        Tuple.tuple("o/docs", "docs", "문서·글"),
                        Tuple.tuple("o/media", "media", "사진·미디어"),
                        Tuple.tuple("o/dev_tools", "dev-tools", "개발 도구"),
                        Tuple.tuple("o/automation", "automation", "자동화"),
                        Tuple.tuple("o/security", "security", "보안·암호"),
                        Tuple.tuple("o/collab", "collab", "협업"),
                        Tuple.tuple("o/other", "other", "기타"),
                        Tuple.tuple("o/none", "other", null));
    }

    // ── 정렬 ────────────────────────────────────────────────

    @Test
    void 정렬_세_가지() {
        intro("o/bbb", day(1), 1, DailyRunStatus.SENT, 500, null, null);
        intro("o/Aaa", day(1), 2, DailyRunStatus.SENT, 100, null, null);
        intro("o/ccc", day(3), 3, DailyRunStatus.SENT, 900, null, null);
        intro("o/ddd", day(2), 4, DailyRunStatus.SENT, 500, null, null);
        intro("o/eee", day(0), 5, DailyRunStatus.SENT, 10, null, null);
        flush();
        jdbc.update("delete from trending_entry where repo_id = (select id from repository where full_name = 'o/eee')");

        assertThat(names(view(null, null, null, null, null)))
                .as("recent: 마지막 소개일 최신순 → 이름순")
                .containsExactly("o/eee", "o/Aaa", "o/bbb", "o/ddd", "o/ccc");
        assertThat(names(view(null, null, null, "stars", null)))
                .as("stars: 별 많은 순(없으면 맨 뒤) → 마지막 소개일 최신순")
                .containsExactly("o/ccc", "o/bbb", "o/ddd", "o/Aaa", "o/eee");
        assertThat(names(view(null, null, null, "name", null)))
                .as("name: 대소문자 무시 오름차순")
                .containsExactly("o/Aaa", "o/bbb", "o/ccc", "o/ddd", "o/eee");
        assertThat(view(null, null, null, "stars", null).rows().getLast().starsLabel())
                .isNull();
    }

    // ── 조회 수 ─────────────────────────────────────────────

    private long statements(String q) {
        em.clear();
        Statistics stats =
                em.getEntityManagerFactory().unwrap(SessionFactory.class).getStatistics();
        stats.clear();
        RepoArchiveView view = view(q, null, null, "stars", "2");
        assertThat(view.rows()).isNotEmpty();
        return stats.getPrepareStatementCount();
    }

    @Test
    void 레포_200개에서_SQL_수가_레포_20개일_때와_같다() {
        for (int n = 0; n < 20; n++) {
            seeded(n);
        }
        flush();
        long few = statements(null);
        long fewSearch = statements("tool");

        for (int n = 20; n < 200; n++) {
            seeded(n);
        }
        flush();
        long many = statements(null);
        long manySearch = statements("tool");

        assertThat(many).isEqualTo(few).isLessThanOrEqualTo(2);
        assertThat(manySearch).isEqualTo(fewSearch).isLessThanOrEqualTo(2);
    }

    private void seeded(int n) {
        String name = String.format("o%d/r%03d", n % 7, n);
        Introduction i = intro(name, day(n % 30), 1 + n / 30);
        IntroductionBuilder.saved(i).reason("reason " + n).save(em);
        if (n % 3 != 0) {
            describe(
                    name,
                    List.of(DescriptionCategory.values()).get(n % 8),
                    "summary " + n,
                    List.of("tool " + n),
                    List.of("w"),
                    new DescriptionHow(List.of("p"), List.of(new DetailDoc.FlowStep("a", "b"))),
                    List.of("w"));
        }
        if (n % 2 == 0) {
            info(name, n * 10, List.of("tool", "t" + n), "Lang" + n % 5, "desc " + n);
        }
    }
}
