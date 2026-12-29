package com.gitjoop.core.admin;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.core.config.CoreConfiguration;
import com.gitjoop.core.describe.DescriptionCategory;
import com.gitjoop.core.describe.DescriptionHow;
import com.gitjoop.core.describe.DescriptionKind;
import com.gitjoop.core.describe.RepoDescription;
import com.gitjoop.core.describe.RepoDescriptionContent;
import com.gitjoop.core.describe.RepoDescriptionRepository;
import com.gitjoop.core.describe.ShownDescription;
import com.gitjoop.core.intro.IntroVolume;
import com.gitjoop.core.intro.Introduction;
import com.gitjoop.core.repo.Repo;
import com.gitjoop.core.repo.RepoDetailSnapshot;
import com.gitjoop.core.run.DailyRun;
import com.gitjoop.core.run.DailyRunStatus;
import com.gitjoop.core.testsupport.DatabaseCleaner;
import com.gitjoop.core.testsupport.MutableClock;
import com.gitjoop.core.testsupport.PostgresContainerConfiguration;
import com.gitjoop.core.testsupport.TestGitjoopProperties;
import com.gitjoop.core.view.OptionView;
import com.gitjoop.core.view.admin.AdminCorrectionView;
import com.gitjoop.core.view.admin.AdminRepoPageView;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;

/** BE-153 수용 기준: 레포 교정의 저장·되돌리기 규칙과 A7의 교정 폼 값 (02-architecture.md §4.9, §6.5, 04-ui-design.md §10.3). */
@DataJpaTest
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
    AdminRepoCorrectionServiceTest.Beans.class,
    AdminRepoQuery.class,
    AdminRepoCorrectionService.class
})
class AdminRepoCorrectionServiceTest {

    static final Instant NOW = Instant.parse("2026-12-01T00:00:00Z");
    static final LocalDate DAY = LocalDate.of(2026, 12, 3);
    static final String REPO = "acme/lint";
    static final String AI = "AI가 쓴 문장";

    @TestConfiguration(proxyBeanMethods = false)
    static class Beans {
        @Bean
        @Primary
        MutableClock testClock() {
            return new MutableClock(NOW);
        }
    }

    @Autowired
    EntityManager em;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    MutableClock clock;

    @Autowired
    AdminRepoCorrectionService corrections;

    @Autowired
    AdminRepoQuery query;

    @Autowired
    RepoDescriptionRepository descriptions;

    Repo repo;
    DailyRun run;

    @BeforeEach
    void setUp() {
        new DatabaseCleaner(jdbc).clean();
        clock.set(DAY, LocalTime.of(0, 0));
        repo = new Repo("acme", "lint", DAY, NOW);
        em.persist(repo);
        run = new DailyRun(DAY, DailyRunStatus.SENT, NOW);
        em.persist(run);
        em.persist(new Introduction(run, repo, 1, IntroVolume.FULL, NOW));
        em.flush();
    }

    void describe(DescriptionCategory category, String summary) {
        em.flush();
        em.clear();
        jdbc.update("update repo_description set is_current = false");
        Long snapshotId = jdbc.query("select id from repo_detail_snapshot", rs -> rs.next() ? rs.getLong(1) : null);
        if (snapshotId == null) {
            RepoDetailSnapshot snapshot = new RepoDetailSnapshot(
                    em.getReference(Repo.class, repoId()), em.getReference(DailyRun.class, run.getId()), true, NOW);
            em.persist(snapshot);
            snapshotId = snapshot.getId();
        }
        em.persist(new RepoDescription(
                repoId(),
                DescriptionKind.NEW,
                DAY,
                new RepoDescriptionContent(
                        summary,
                        List.of("기능"),
                        category,
                        List.of("무엇"),
                        new DescriptionHow(List.of("어떻게"), null),
                        List.of("누구"),
                        null),
                Objects.requireNonNull(snapshotId),
                NOW));
        em.flush();
    }

    long repoId() {
        return Objects.requireNonNull(repo.getId());
    }

    CorrectionResult save(DescriptionCategory category, String summary) {
        return corrections.save(REPO, category, summary);
    }

    /** 저장된 행: {@code 분류|고친 날|한 문장|고친 날}. 행이 없으면 빈 목록. */
    List<String> stored() {
        return jdbc.query(
                "select * from repo_correction",
                (rs, n) -> rs.getString("category") + "|" + rs.getString("category_date") + "|"
                        + rs.getString("summary") + "|" + rs.getString("summary_date"));
    }

    ShownDescription shown() {
        return descriptions.findShown(repoId()).orElseThrow();
    }

    AdminCorrectionView view() {
        return Objects.requireNonNull(
                query.repoPage("acme", "lint").orElseThrow().correction());
    }

    // ── 저장 ────────────────────────────────────────────────

    @Test
    void 두_칸을_고치면_오늘_KST_날짜와_함께_저장되고_쓰이는_값이_된다() {
        describe(DescriptionCategory.DOCS, AI);

        assertThat(save(DescriptionCategory.MEDIA, "고친 문장")).isEqualTo(CorrectionResult.SAVED);

        assertThat(stored()).containsExactly("MEDIA|2026-12-03|고친 문장|2026-12-03");
        assertThat(shown()).isEqualTo(new ShownDescription(repoId(), DescriptionCategory.MEDIA, "고친 문장"));
    }

    @Test
    void 한_칸만_고치면_다른_칸은_비어_있고_AI의_새_값을_따른다() {
        describe(DescriptionCategory.DOCS, AI);

        save(DescriptionCategory.MEDIA, AI);
        assertThat(stored()).containsExactly("MEDIA|2026-12-03|null|null");
        describe(DescriptionCategory.SECURITY, "AI의 새 문장");
        assertThat(shown()).isEqualTo(new ShownDescription(repoId(), DescriptionCategory.MEDIA, "AI의 새 문장"));

        save(DescriptionCategory.SECURITY, "고친 문장");
        assertThat(stored()).containsExactly("null|null|고친 문장|2026-12-03");
        describe(DescriptionCategory.COLLAB, "더 새로운 문장");
        assertThat(shown()).isEqualTo(new ShownDescription(repoId(), DescriptionCategory.COLLAB, "고친 문장"));
    }

    @Test
    void AI_값과_같게_저장한_칸은_고치지_않은_것이_되고_두_칸_모두_그러면_행이_없다() {
        describe(DescriptionCategory.DOCS, AI);
        save(DescriptionCategory.MEDIA, "고친 문장");

        save(DescriptionCategory.MEDIA, AI);
        assertThat(stored()).containsExactly("MEDIA|2026-12-03|null|null");

        save(DescriptionCategory.DOCS, AI);
        assertThat(stored()).isEmpty();
        assertThat(save(DescriptionCategory.DOCS, AI)).as("고친 값이 없을 때도").isEqualTo(CorrectionResult.SAVED);
        assertThat(stored()).isEmpty();
    }

    @Test
    void 같은_값을_다른_날_다시_저장하면_고친_날이_그대로이고_바꾼_칸만_새_날짜다() {
        describe(DescriptionCategory.DOCS, AI);
        save(DescriptionCategory.MEDIA, "고친 문장");
        clock.set(DAY.plusDays(2), LocalTime.of(9, 0));

        save(DescriptionCategory.MEDIA, " 고친\r\n문장 ");
        assertThat(stored()).containsExactly("MEDIA|2026-12-03|고친 문장|2026-12-03");

        save(DescriptionCategory.MEDIA, "또 고친 문장");
        assertThat(stored()).containsExactly("MEDIA|2026-12-03|또 고친 문장|2026-12-05");
    }

    @Test
    void 한_문장_설명은_NUL을_지우고_줄바꿈을_공백_하나로_바꾸고_앞뒤_공백을_지워_저장한다() {
        describe(DescriptionCategory.DOCS, AI);

        save(DescriptionCategory.DOCS, "\n  가\0나\r\n다\r라\n마 \0 ");

        assertThat(stored()).containsExactly("null|null|가나 다 라 마|2026-12-03");
    }

    @Test
    void AI_값도_같은_방법으로_다듬어_비교하고_이때는_길이를_보지_않는다() {
        String longAi = "가".repeat(150) + "\n" + "나".repeat(150) + " ";
        describe(DescriptionCategory.DOCS, longAi);

        assertThat(save(DescriptionCategory.MEDIA, longAi)).isEqualTo(CorrectionResult.SAVED);
        assertThat(save(DescriptionCategory.MEDIA, longAi.replace("\n", "\r\n")))
                .isEqualTo(CorrectionResult.SAVED);

        assertThat(stored()).containsExactly("MEDIA|2026-12-03|null|null");
    }

    @Test
    void 한_문장_설명은_1자와_200자까지_저장된다() {
        describe(DescriptionCategory.DOCS, AI);

        assertThat(save(DescriptionCategory.DOCS, "가")).isEqualTo(CorrectionResult.SAVED);
        assertThat(shown().summary()).isEqualTo("가");
        assertThat(save(DescriptionCategory.DOCS, " " + "나".repeat(200) + "\n")).isEqualTo(CorrectionResult.SAVED);
        assertThat(shown().summary()).isEqualTo("나".repeat(200));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   ", "\r\n\n", "\0", " \0\n"})
    void 비었거나_공백뿐이면_두_칸_모두_저장하지_않는다(String blank) {
        describe(DescriptionCategory.DOCS, AI);
        save(DescriptionCategory.MEDIA, "고친 문장");

        assertThat(save(DescriptionCategory.SECURITY, blank)).isEqualTo(CorrectionResult.SUMMARY_BLANK);

        assertThat(stored()).containsExactly("MEDIA|2026-12-03|고친 문장|2026-12-03");
    }

    @Test
    void 길이는_String_length로_세고_201이면_두_칸_모두_저장하지_않는다() {
        describe(DescriptionCategory.DOCS, AI);

        assertThat(save(DescriptionCategory.MEDIA, "가".repeat(201))).isEqualTo(CorrectionResult.SUMMARY_TOO_LONG);
        assertThat(save(DescriptionCategory.MEDIA, "가" + "😀".repeat(100)))
                .isEqualTo(CorrectionResult.SUMMARY_TOO_LONG);

        assertThat(stored()).isEmpty();
    }

    @Test
    void 레포_설명이_없으면_저장도_되돌리기도_하지_않는다() {
        assertThat(save(DescriptionCategory.MEDIA, "고친 문장")).isEqualTo(CorrectionResult.NO_DESCRIPTION);
        assertThat(save(DescriptionCategory.MEDIA, "")).isEqualTo(CorrectionResult.NO_DESCRIPTION);
        assertThat(corrections.reset(REPO)).isFalse();

        assertThat(stored()).isEmpty();
        assertThat(query.repoPage("acme", "lint").orElseThrow().correction()).isNull();
    }

    // ── 되돌리기 ──────────────────────────────────────────────

    @Test
    void AI가_다시_써도_고친_값이_남고_되돌리면_가장_최근_AI_값이_쓰인다() {
        describe(DescriptionCategory.DOCS, AI);
        save(DescriptionCategory.MEDIA, "고친 문장");
        describe(DescriptionCategory.SECURITY, "AI의 새 문장");

        assertThat(shown()).isEqualTo(new ShownDescription(repoId(), DescriptionCategory.MEDIA, "고친 문장"));
        assertThat(view().aiCategoryLabel()).isEqualTo("보안·암호");
        assertThat(view().aiSummary()).isEqualTo("AI의 새 문장");

        assertThat(corrections.reset("ACME/Lint")).isTrue();

        assertThat(stored()).isEmpty();
        assertThat(shown()).isEqualTo(new ShownDescription(repoId(), DescriptionCategory.SECURITY, "AI의 새 문장"));
        assertThat(corrections.reset(REPO)).as("고친 값이 없어도 같다").isTrue();
    }

    // ── A7 값 ────────────────────────────────────────────────

    @Test
    void 고치지_않았으면_AI_값이_골라져_있고_두_칸_모두_AI_값이라고_한다() {
        describe(DescriptionCategory.DOCS, AI);

        AdminCorrectionView view = view();

        assertThat(view.saveUrl()).isEqualTo("/admin/repos/acme/lint/correction");
        assertThat(view.resetUrl()).isEqualTo("/admin/repos/acme/lint/correction/reset");
        assertThat(view.categories())
                .containsExactly(
                        new OptionView("AI_LLM", "AI·LLM", false),
                        new OptionView("DOCS", "문서·글", true),
                        new OptionView("MEDIA", "사진·미디어", false),
                        new OptionView("DEV_TOOLS", "개발 도구", false),
                        new OptionView("AUTOMATION", "자동화", false),
                        new OptionView("SECURITY", "보안·암호", false),
                        new OptionView("COLLAB", "협업", false),
                        new OptionView("OTHER", "기타", false));
        assertThat(view.summary()).isEqualTo(AI);
        assertThat(view.aiCategoryLabel()).isEqualTo("문서·글");
        assertThat(view.aiSummary()).isEqualTo(AI);
        assertThat(view.statusLabel()).isEqualTo("지금은 두 칸 모두 AI 값이에요.");
        assertThat(view.corrected()).isFalse();
        assertThat(view.summaryError()).isNull();
    }

    @Test
    void 고친_칸과_고친_날이_보이고_저장소_설명_표는_AI_값_그대로다() {
        describe(DescriptionCategory.DOCS, AI);

        save(DescriptionCategory.MEDIA, AI);
        assertThat(view().statusLabel()).isEqualTo("운영자가 고친 값: 분류(12/3)");
        assertThat(view().corrected()).isTrue();

        clock.set(DAY.plusDays(1), LocalTime.of(9, 0));
        save(DescriptionCategory.MEDIA, "고친 문장");
        assertThat(view().statusLabel()).isEqualTo("운영자가 고친 값: 분류(12/3), 한 문장 설명(12/4)");
        assertThat(view().summary()).isEqualTo("고친 문장");
        assertThat(chosen(view())).containsExactly("MEDIA");

        save(DescriptionCategory.DOCS, "고친 문장");
        assertThat(view().statusLabel()).isEqualTo("운영자가 고친 값: 한 문장 설명(12/4)");

        AdminRepoPageView page = query.repoPage("acme", "lint").orElseThrow();
        assertThat(page.description().summary()).isEqualTo(AI);
        assertThat(page.description().categoryLabel()).isEqualTo("문서·글");
    }

    @Test
    void 거절된_저장의_화면은_보낸_값을_그대로_두고_상태는_저장된_것이다() {
        describe(DescriptionCategory.DOCS, AI);
        save(DescriptionCategory.MEDIA, AI);
        Map<CorrectionResult, String> errors = Map.of(
                CorrectionResult.SUMMARY_BLANK, "한 문장 설명을 적어 주세요.",
                CorrectionResult.SUMMARY_TOO_LONG, "한 문장 설명은 200자까지 적을 수 있어요.");

        errors.forEach((result, message) -> {
            AdminCorrectionView view = query.rejectedPage("acme", "lint", DescriptionCategory.COLLAB, " 보낸\n글 ", result)
                    .orElseThrow()
                    .correction();

            assertThat(view.summary()).isEqualTo(" 보낸\n글 ");
            assertThat(chosen(view)).containsExactly("COLLAB");
            assertThat(view.summaryError()).isEqualTo(message);
            assertThat(view.statusLabel()).isEqualTo("운영자가 고친 값: 분류(12/3)");
        });
    }

    static List<String> chosen(AdminCorrectionView view) {
        return view.categories().stream()
                .filter(OptionView::selected)
                .map(OptionView::value)
                .toList();
    }
}
