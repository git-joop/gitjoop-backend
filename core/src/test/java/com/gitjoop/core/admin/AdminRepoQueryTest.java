package com.gitjoop.core.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import com.gitjoop.core.config.CoreConfiguration;
import com.gitjoop.core.describe.DescriptionCallKind;
import com.gitjoop.core.describe.DescriptionCallStatus;
import com.gitjoop.core.describe.DescriptionCategory;
import com.gitjoop.core.describe.DescriptionHow;
import com.gitjoop.core.describe.DescriptionKind;
import com.gitjoop.core.describe.RepoDescription;
import com.gitjoop.core.describe.RepoDescriptionCall;
import com.gitjoop.core.describe.RepoDescriptionContent;
import com.gitjoop.core.intro.DetailDoc;
import com.gitjoop.core.intro.EntryKind;
import com.gitjoop.core.intro.IntroVolume;
import com.gitjoop.core.intro.Introduction;
import com.gitjoop.core.repo.DetailScope;
import com.gitjoop.core.repo.Repo;
import com.gitjoop.core.repo.RepoDetailSnapshot;
import com.gitjoop.core.repo.RepoInfo;
import com.gitjoop.core.repoimage.RepoImage;
import com.gitjoop.core.repoimage.RepoImageQuery;
import com.gitjoop.core.repoimage.ServedRepoImage;
import com.gitjoop.core.run.DailyRun;
import com.gitjoop.core.run.DailyRunStatus;
import com.gitjoop.core.testsupport.PostgresContainerConfiguration;
import com.gitjoop.core.testsupport.TestGitjoopProperties;
import com.gitjoop.core.view.admin.AdminNotice;
import com.gitjoop.core.view.admin.AdminRepoCallView;
import com.gitjoop.core.view.admin.AdminRepoDescriptionView;
import com.gitjoop.core.view.admin.AdminRepoListRowView;
import com.gitjoop.core.view.admin.AdminRepoListView;
import com.gitjoop.core.view.admin.AdminRepoPageView;
import com.gitjoop.core.view.admin.AdminRepoVersionView;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.test.context.TestPropertySource;

/**
 * BE-070 수용 기준: 관리 페이지 A6·A7 조회 값(02-architecture.md §6.5 "A6·A7", 04-ui-design.md §10.2·§10.3)과 레포 이미지 숨기기·관리용
 * 이미지(숨김이어도 내줌, 공개 경로는 숨김이면 없음).
 */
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
    AdminRepoQueryTest.Beans.class,
    AdminRepoQuery.class,
    AdminRepoImageService.class,
    RepoImageQuery.class
})
class AdminRepoQueryTest {

    /** 오늘(KST) 2026-12-03 09:00. */
    private static final Instant NOW =
            LocalDateTime.of(2026, 12, 3, 9, 0).atZone(CoreConfiguration.ZONE).toInstant();

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 3);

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
    AdminRepoQuery query;

    @Autowired
    AdminRepoImageService images;

    @Autowired
    RepoImageQuery publicImages;

    private final Map<LocalDate, DailyRun> runs = new HashMap<>();

    // ── 데이터 만들기 ─────────────────────────────────────────

    private DailyRun run(LocalDate date, DailyRunStatus status) {
        return runs.computeIfAbsent(date, d -> {
            DailyRun run = new DailyRun(d, status, NOW);
            em.persist(run);
            return run;
        });
    }

    private Repo repo(String fullName) {
        int slash = fullName.indexOf('/');
        Repo repo = new Repo(fullName.substring(0, slash), fullName.substring(slash + 1), TODAY, NOW);
        em.persist(repo);
        return repo;
    }

    private void intro(Repo repo, LocalDate date, DailyRunStatus status, int rank) {
        em.persist(new Introduction(run(date, status), repo, rank, IntroVolume.FULL, NOW));
    }

    private Repo archived(String fullName, LocalDate lastIntro) {
        Repo repo = repo(fullName);
        intro(repo, lastIntro, DailyRunStatus.SENT, 1);
        return repo;
    }

    private long snapshot(Repo repo, LocalDate date) {
        RepoDetailSnapshot s =
                new RepoDetailSnapshot(repo, run(date, DailyRunStatus.SENT), DetailScope.FULL, true, NOW);
        em.persist(s);
        return s.getId();
    }

    private static RepoDescriptionContent content(String summary, String changeNote) {
        return new RepoDescriptionContent(
                summary,
                List.of("기능 하나", "기능 둘", "기능 셋"),
                DescriptionCategory.DEV_TOOLS,
                List.of("무엇 문단"),
                new DescriptionHow(
                        List.of("어떻게 문단"),
                        List.of(new DetailDoc.FlowStep("읽기", "파일을 읽어요"), new DetailDoc.FlowStep("검사", "규칙을 봐요"))),
                List.of("누구 문단"),
                changeNote);
    }

    private RepoDescription description(Repo repo, DescriptionKind kind, LocalDate date, boolean current) {
        RepoDescription d = new RepoDescription(
                repo.getId(), kind, date, content("한 문장 " + date, "변경 " + date), snapshot(repo, date), NOW);
        if (!current) {
            d.retire();
        }
        em.persist(d);
        em.flush();
        return d;
    }

    private RepoDescriptionCall call(
            Repo repo, DescriptionCallKind kind, LocalDate date, DescriptionCallStatus status, String cost) {
        RepoDescriptionCall c = new RepoDescriptionCall(repo.getId(), kind, date, status, null, NOW);
        if (cost != null) {
            c.recordResponse("claude-test", 10, 20, new BigDecimal(cost), "{\"raw\": true}");
        }
        em.persist(c);
        return c;
    }

    private void image(Repo repo, boolean hidden) {
        RepoImage image =
                new RepoImage(repo.getId(), new byte[] {1, 2, 3}, RepoImage.PNG, 4, 2, "https://x/y.png", NOW);
        image.setHidden(hidden);
        em.persist(image);
    }

    private AdminRepoListRowView row(AdminRepoListView list, String fullName) {
        return list.rows().stream()
                .filter(r -> r.fullName().equals(fullName))
                .findFirst()
                .orElseThrow();
    }

    // ── A6 ───────────────────────────────────────────────────

    @Test
    void A6은_아카이브_레포만_마지막_소개일_최신순이다() {
        Repo old = archived("acme/old", TODAY.minusDays(5));
        intro(old, TODAY.minusDays(1), DailyRunStatus.SENT, 2);
        archived("acme/mid", TODAY.minusDays(3));
        Repo notPublic = repo("acme/not-public");
        intro(notPublic, TODAY, DailyRunStatus.ANALYZING, 1);
        repo("acme/never");
        em.flush();

        AdminRepoListView list = query.repoList(null);

        assertThat(list.rows()).extracting(AdminRepoListRowView::fullName).containsExactly("acme/old", "acme/mid");
        AdminRepoListRowView first = list.rows().getFirst();
        assertThat(first.lastIntroDate()).isEqualTo(TODAY.minusDays(1));
        assertThat(first.lastIntroDateLabel()).isEqualTo("12/2");
        assertThat(first.url()).isEqualTo("/admin/repos/acme/old");
        assertThat(list.query()).isNull();
    }

    /** BE-082: A6의 아카이브 레포·마지막 소개일은 공개된 새로 들어온 레포 행(FIRST·RETURNED)만 본다(02 §2.7). */
    @Test
    void A6의_마지막_소개일은_계속_있는_레포로_실린_날을_세지_않는다() {
        Repo returned = archived("acme/returned", TODAY.minusDays(10));
        Introduction back =
                new Introduction(run(TODAY.minusDays(4), DailyRunStatus.SENT), returned, 3, IntroVolume.RETURN, NOW);
        back.recordEntry(EntryKind.RETURNED, TODAY.minusDays(4), 1, TODAY.minusDays(10));
        em.persist(back);
        staying(returned, TODAY.minusDays(3));
        staying(returned, TODAY.minusDays(1));
        Repo onlyStaying = repo("acme/only-staying");
        staying(onlyStaying, TODAY.minusDays(1));
        em.flush();

        AdminRepoListView list = query.repoList(null);

        assertThat(list.rows()).extracting(AdminRepoListRowView::fullName).containsExactly("acme/returned");
        assertThat(list.rows().getFirst().lastIntroDate()).isEqualTo(TODAY.minusDays(4));
    }

    private void staying(Repo repo, LocalDate date) {
        Introduction i = new Introduction(run(date, DailyRunStatus.SENT), repo, 5, IntroVolume.LINE, NOW);
        i.recordEntry(EntryKind.STAYING, TODAY.minusDays(10), null, null);
        em.persist(i);
    }

    @Test
    void A6은_100개까지다() {
        for (int n = 0; n < AdminRepoQuery.REPO_LIST_LIMIT + 3; n++) {
            archived("acme/r" + n, TODAY.minusDays(1));
        }
        em.flush();

        assertThat(query.repoList(null).rows()).hasSize(100);
    }

    @Test
    void q는_전체_이름_부분_일치이고_대소문자를_가리지_않는다() {
        archived("Acme/Turbo-Lint", TODAY);
        archived("byte/dance", TODAY);
        archived("100%/a_b", TODAY);
        em.flush();

        assertThat(query.repoList("turbo").rows())
                .extracting(AdminRepoListRowView::fullName)
                .containsExactly("Acme/Turbo-Lint");
        assertThat(query.repoList("ACME/").rows())
                .extracting(AdminRepoListRowView::fullName)
                .containsExactly("Acme/Turbo-Lint");
        assertThat(query.repoList("%").rows())
                .extracting(AdminRepoListRowView::fullName)
                .containsExactly("100%/a_b");
        assertThat(query.repoList("  dance ").query()).isEqualTo("dance");
        assertThat(query.repoList("   ").query()).isNull();
        assertThat(query.repoList("   ").rows()).hasSize(3);
    }

    @Test
    void q의_NUL은_지우고_찾는다() {
        archived("Acme/Turbo-Lint", TODAY);
        archived("byte/dance", TODAY);
        em.flush();

        assertThat(query.repoList("\0")).isEqualTo(query.repoList(null));
        assertThat(query.repoList("\0 tur\0bo \0")).isEqualTo(query.repoList("turbo"));
        assertThat(query.repoList("tur\0bo").query()).isEqualTo("turbo");
        assertThat(query.repoList("tur\0bo").rows())
                .extracting(AdminRepoListRowView::fullName)
                .containsExactly("Acme/Turbo-Lint");
    }

    @Test
    void 레포_설명_상태_라벨은_가장_최근_호출_기준_4가지다() {
        Repo has = archived("a/has", TODAY);
        description(has, DescriptionKind.NEW, LocalDate.of(2026, 11, 28), true);
        call(has, DescriptionCallKind.NEW, LocalDate.of(2026, 11, 28), DescriptionCallStatus.OK, "0.05");
        Repo hasFailed = archived("a/has-failed", TODAY);
        description(hasFailed, DescriptionKind.NEW, LocalDate.of(2026, 11, 28), true);
        call(hasFailed, DescriptionCallKind.NEW, LocalDate.of(2026, 11, 28), DescriptionCallStatus.OK, "0.05");
        call(hasFailed, DescriptionCallKind.REWRITE, LocalDate.of(2026, 12, 2), DescriptionCallStatus.FAILED, null);
        Repo hasSkipped = archived("a/has-skipped", TODAY);
        description(hasSkipped, DescriptionKind.NEW, LocalDate.of(2026, 11, 28), true);
        call(
                hasSkipped,
                DescriptionCallKind.JUDGE,
                LocalDate.of(2026, 12, 2),
                DescriptionCallStatus.SKIPPED_COST,
                null);
        archived("a/none", TODAY);
        Repo failed = archived("a/failed", TODAY);
        call(failed, DescriptionCallKind.NEW, LocalDate.of(2026, 12, 1), DescriptionCallStatus.SKIPPED_COST, null);
        call(failed, DescriptionCallKind.NEW, LocalDate.of(2026, 12, 2), DescriptionCallStatus.FAILED, "0.01");
        Repo skipped = archived("a/skipped", TODAY);
        call(skipped, DescriptionCallKind.NEW, LocalDate.of(2026, 12, 1), DescriptionCallStatus.FAILED, null);
        call(skipped, DescriptionCallKind.NEW, LocalDate.of(2026, 12, 2), DescriptionCallStatus.SKIPPED_COST, null);
        em.flush();

        AdminRepoListView list = query.repoList(null);

        assertThat(row(list, "a/has").descriptionLabel()).isEqualTo("있음 11/28");
        assertThat(row(list, "a/has-failed").descriptionLabel()).isEqualTo("있음 11/28 · 마지막 시도 실패");
        assertThat(row(list, "a/has-skipped").descriptionLabel()).isEqualTo("있음 11/28 · 한도로 미룸");
        assertThat(row(list, "a/none").descriptionLabel()).isEqualTo("없음");
        assertThat(row(list, "a/failed").descriptionLabel()).isEqualTo("실패 12/2");
        assertThat(row(list, "a/skipped").descriptionLabel()).isEqualTo("한도로 미룸 12/2");
    }

    @Test
    void 이미지는_있음_숨김_없음이고_정보_기준일과_못_받은_날_수를_보인다() {
        Repo shown = archived("a/shown", TODAY);
        image(shown, false);
        shown.updateInfo(new RepoInfo(10, null, null, List.of(), null, null), LocalDate.of(2026, 11, 30));
        shown.markInfoMissing();
        shown.markInfoMissing();
        shown.markInfoMissing();
        Repo hidden = archived("a/hidden", TODAY);
        image(hidden, true);
        hidden.updateInfo(new RepoInfo(10, null, null, List.of(), null, null), TODAY);
        archived("a/none", TODAY);
        em.flush();

        AdminRepoListView list = query.repoList(null);

        assertThat(row(list, "a/shown").imageLabel()).isEqualTo("있음");
        assertThat(row(list, "a/hidden").imageLabel()).isEqualTo("숨김");
        assertThat(row(list, "a/none").imageLabel()).isEqualTo("없음");
        assertThat(row(list, "a/shown").infoDateLabel()).isEqualTo("11/30");
        assertThat(row(list, "a/shown").infoFailLabel()).isEqualTo("3일째 못 받음");
        assertThat(row(list, "a/hidden").infoDateLabel()).isEqualTo("12/3");
        assertThat(row(list, "a/hidden").infoFailLabel()).isNull();
        assertThat(row(list, "a/none").infoDateLabel()).isNull();
        assertThat(row(list, "a/none").infoFailLabel()).isNull();
    }

    @Test
    void 오늘_레포_설명_비용_합() {
        Repo repo = archived("a/cost", TODAY);
        call(repo, DescriptionCallKind.NEW, TODAY, DescriptionCallStatus.FAILED, "0.125");
        call(repo, DescriptionCallKind.ADMIN, TODAY, DescriptionCallStatus.OK, "0.2");
        call(repo, DescriptionCallKind.NEW, TODAY.minusDays(1), DescriptionCallStatus.OK, "9");
        em.flush();

        assertThat(query.repoList(null).todayDescriptionCost()).isEqualTo("$0.33");
        assertThat(query.repoList("없는").todayDescriptionCost()).isEqualTo("$0.33");
    }

    @Test
    void 비용이_없으면_0달러() {
        assertThat(query.repoList(null).todayDescriptionCost()).isEqualTo("$0.00");
        assertThat(query.repoList(null).rows()).isEmpty();
    }

    // ── A7 ───────────────────────────────────────────────────

    @Test
    void A7은_아카이브_레포가_아니면_없다() {
        Repo notPublic = repo("acme/not-public");
        intro(notPublic, TODAY, DailyRunStatus.READY, 1);
        em.flush();

        assertThat(query.repoPage("acme", "not-public")).isEmpty();
        assertThat(query.repoPage("acme", "missing")).isEmpty();
        assertThat(query.archivedFullName("acme", "not-public")).isEmpty();
    }

    /** BE-096: A7은 A6과 같은 아카이브 레포만 연다. 공개된 새로 들어온 레포 행(FIRST·RETURNED)이 있어야 한다(02 §2.7). */
    @Test
    void A7은_계속_있는_레포로만_실린_레포면_없고_새로_들어온_레포_행이_있으면_연다() {
        Repo onlyStaying = repo("acme/only-staying");
        staying(onlyStaying, TODAY.minusDays(1));
        Repo returned = repo("acme/returned");
        staying(returned, TODAY.minusDays(1));
        Introduction back =
                new Introduction(run(TODAY.minusDays(4), DailyRunStatus.SENT), returned, 3, IntroVolume.RETURN, NOW);
        back.recordEntry(EntryKind.RETURNED, TODAY.minusDays(4), 1, TODAY.minusDays(10));
        em.persist(back);
        Repo first = repo("acme/first");
        intro(first, TODAY.minusDays(2), DailyRunStatus.SENT, 1);
        em.flush();

        assertThat(query.repoPage("acme", "only-staying")).isEmpty();
        assertThat(query.archivedFullName("acme", "only-staying")).isEmpty();
        assertThat(query.repoPage("acme", "returned")).isPresent();
        assertThat(query.archivedFullName("acme", "returned")).contains("acme/returned");
        assertThat(query.repoPage("acme", "first")).isPresent();
        assertThat(query.archivedFullName("acme", "first")).contains("acme/first");
    }

    @Test
    void A7은_현재_설명_칸_전부와_판_목록과_호출_기록을_보인다() {
        Repo repo = archived("Acme/Turbo", TODAY);
        description(repo, DescriptionKind.NEW, LocalDate.of(2026, 11, 20), false);
        description(repo, DescriptionKind.ADMIN, LocalDate.of(2026, 12, 2), true);
        RepoDescriptionCall judge =
                call(repo, DescriptionCallKind.JUDGE, LocalDate.of(2026, 12, 1), DescriptionCallStatus.OK, "0.014");
        judge.recordJudgement(false, "배지만 바뀜");
        RepoDescriptionCall failed =
                call(repo, DescriptionCallKind.ADMIN, LocalDate.of(2026, 12, 2), DescriptionCallStatus.FAILED, null);
        failed.setFailureReason("호출 실패: Read timed out");
        image(repo, true);
        em.flush();

        AdminRepoPageView page = query.repoPage("acme", "turbo").orElseThrow();

        assertThat(page.fullName()).isEqualTo("Acme/Turbo");
        assertThat(page.githubUrl()).isEqualTo("https://github.com/Acme/Turbo");
        assertThat(page.publicUrl()).isEqualTo("/repos/Acme/Turbo");
        assertThat(page.remakeUrl()).isEqualTo("/admin/repos/Acme/Turbo/description");
        assertThat(page.imageLabel()).isEqualTo("숨김");
        assertThat(page.hasImage()).isTrue();
        assertThat(page.imageHidden()).isTrue();
        assertThat(page.imageUrl()).isEqualTo("/admin/repos/Acme/Turbo/image");
        assertThat(page.imageActionUrl()).isEqualTo("/admin/repos/Acme/Turbo/image");

        AdminRepoDescriptionView d = page.description();
        assertThat(d).isNotNull();
        assertThat(d.dateLabel()).isEqualTo("12/2");
        assertThat(d.kindLabel()).isEqualTo("관리자 다시 만들기");
        assertThat(d.categoryLabel()).isEqualTo("개발 도구");
        assertThat(d.summary()).isEqualTo("한 문장 2026-12-02");
        assertThat(d.features()).containsExactly("기능 하나", "기능 둘", "기능 셋");
        assertThat(d.what()).containsExactly("무엇 문단");
        assertThat(d.how()).containsExactly("어떻게 문단");
        assertThat(d.flow()).containsExactly("읽기 — 파일을 읽어요", "검사 — 규칙을 봐요");
        assertThat(d.who()).containsExactly("누구 문단");
        assertThat(d.changeNote()).isEqualTo("변경 2026-12-02");

        assertThat(page.versions())
                .containsExactly(
                        new AdminRepoVersionView("12/2", "관리자 다시 만들기", "변경 2026-12-02", true),
                        new AdminRepoVersionView("11/20", "새로 만들기", "변경 2026-11-20", false));
        assertThat(page.calls())
                .containsExactly(
                        new AdminRepoCallView(
                                "12/2", "관리자 다시 만들기", "실패", null, null, null, "호출 실패: Read timed out", null, null),
                        new AdminRepoCallView(
                                "12/1",
                                "고쳐 쓸지 판단",
                                "성공",
                                "claude-test",
                                "영향 없음: 배지만 바뀜",
                                "$0.01",
                                null,
                                null,
                                "{\"raw\": true}"));
        assertThat(query.archivedFullName("ACME", "turbo")).contains("Acme/Turbo");
    }

    @Test
    void A7_설명도_이미지도_없으면_null이고_호출_기록은_최신순_30개다() {
        Repo repo = archived("a/empty", TODAY);
        for (int n = 0; n < AdminRepoQuery.CALL_LIMIT + 5; n++) {
            call(repo, DescriptionCallKind.NEW, TODAY.minusDays(40 - n), DescriptionCallStatus.FAILED, null);
        }
        em.flush();

        AdminRepoPageView page = query.repoPage("a", "empty").orElseThrow();

        assertThat(page.description()).isNull();
        assertThat(page.versions()).isEmpty();
        assertThat(page.imageLabel()).isEqualTo("없음");
        assertThat(page.hasImage()).isFalse();
        assertThat(page.imageHidden()).isFalse();
        assertThat(page.imageUrl()).isNull();
        assertThat(page.calls()).hasSize(30);
        assertThat(page.calls().getFirst().dateLabel()).isEqualTo("11/27");
        assertThat(page.calls().getLast().dateLabel()).isEqualTo("10/29");
    }

    // ── 이미지 ────────────────────────────────────────────────

    @Test
    void 관리용_이미지는_숨겨도_내주고_공개_경로는_숨기면_없다() {
        Repo repo = archived("a/img", TODAY);
        image(repo, false);
        em.flush();
        RepoImage stored = em.find(RepoImage.class, repo.getId());
        String hash = stored.getContentHash().substring(0, RepoImageQuery.HASH_PREFIX_LENGTH);

        assertThat(images.setHidden("A/IMG", true)).contains(AdminNotice.IMAGE_HIDDEN);
        em.flush();
        em.clear();

        Optional<ServedRepoImage> admin = images.image("a/img");
        assertThat(admin).isPresent();
        assertThat(admin.get().contentType()).isEqualTo("image/png");
        assertThat(admin.get().bytes()).containsExactly(1, 2, 3);
        assertThat(publicImages.served(repo.getId(), hash, "png")).isEmpty();
        assertThat(query.repoList(null).rows().getFirst().imageLabel()).isEqualTo("숨김");

        assertThat(images.setHidden("a/img", false)).contains(AdminNotice.IMAGE_SHOWN);
        em.flush();
        em.clear();
        assertThat(publicImages.served(repo.getId(), hash, "png")).isPresent();
    }

    @Test
    void 이미지_행이_없으면_이미지_없음이고_레포가_없으면_빈값() {
        archived("a/noimg", TODAY);
        em.flush();

        assertThat(images.setHidden("a/noimg", true)).contains(AdminNotice.IMAGE_NONE);
        assertThat(images.image("a/noimg")).isEmpty();
        assertThat(images.setHidden("a/missing", true)).isEmpty();
        assertThat(images.image("a/missing")).isEmpty();
    }

    /** BE-107 수용 기준: A7 호출 기록의 다시 요청 행은 모델 뒤에 표시가 붙고, 거절된 행은 거절이 채워진다 (DEC-45). */
    @Test
    void A7_호출_기록은_모델과_거절과_다시_요청을_보인다() {
        Repo repo = archived("acme/refused", TODAY);
        RepoDescriptionCall refused =
                call(repo, DescriptionCallKind.REWRITE, LocalDate.of(2026, 12, 1), DescriptionCallStatus.FAILED, "0");
        refused.recordRefusal("cyber", "보안 공격 방법으로 읽힐 수 있어요");
        refused.setFailureReason("claude-test 거절(cyber)");
        RepoDescriptionCall retried =
                call(repo, DescriptionCallKind.REWRITE, LocalDate.of(2026, 12, 1), DescriptionCallStatus.OK, "0.05");
        retried.markFallback();
        RepoDescriptionCall bareRefusal =
                call(repo, DescriptionCallKind.JUDGE, LocalDate.of(2026, 12, 2), DescriptionCallStatus.FAILED, "0");
        bareRefusal.recordRefusal(null, " ");
        RepoDescriptionCall skipped = call(
                repo, DescriptionCallKind.JUDGE, LocalDate.of(2026, 12, 2), DescriptionCallStatus.SKIPPED_COST, null);
        skipped.markFallback();
        em.flush();

        List<AdminRepoCallView> calls =
                query.repoPage("acme", "refused").orElseThrow().calls();

        assertThat(calls)
                .extracting(AdminRepoCallView::model)
                .containsExactly(null, "claude-test", "claude-test (거절 뒤 다시 요청)", "claude-test");
        assertThat(calls)
                .extracting(AdminRepoCallView::refusal)
                .containsExactly(null, "claude-test 거절 · 분류 없음", null, "claude-test 거절 · cyber · 보안 공격 방법으로 읽힐 수 있어요");
    }

    /**
     * BE-109 수용 기준: 호출 행의 거절 여부는 refused로만 판단한다. 분류·설명이 없는 거절도 거절로 보이고, 한도로 미룬 다시 요청
     * 행은 부르려던 다시 요청 모델이 보인다 (02 §6.5, gitjoop-docs#327).
     */
    @Test
    void A7_거절은_refused로_판단하고_한도로_미룬_다시_요청_행은_다시_요청_모델을_보인다() {
        Repo repo = archived("acme/bare", TODAY);
        LocalDate day = LocalDate.of(2026, 12, 3);
        RepoDescriptionCall ok = modelCall(repo, day, DescriptionCallStatus.OK, "claude-opus-5-5", "0.05");
        RepoDescriptionCall jsonFailed = modelCall(repo, day, DescriptionCallStatus.FAILED, "claude-opus-5-5", "0.05");
        jsonFailed.setFailureReason("응답을 읽을 수 없음: JSON이 아님");
        RepoDescriptionCall skipped =
                call(repo, DescriptionCallKind.NEW, day, DescriptionCallStatus.SKIPPED_COST, null);
        RepoDescriptionCall mainRefused = modelCall(repo, day, DescriptionCallStatus.FAILED, "claude-opus-5-5", "0");
        mainRefused.recordRefusal(null, null);
        RepoDescriptionCall fallbackRefused =
                modelCall(repo, day, DescriptionCallStatus.FAILED, "claude-opus-4-8", "0");
        fallbackRefused.markFallback();
        fallbackRefused.recordRefusal(null, null);
        RepoDescriptionCall cyber = modelCall(repo, day, DescriptionCallStatus.FAILED, "claude-opus-5-5", "0");
        cyber.recordRefusal("cyber", "보안 공격 방법으로 읽힐 수 있어요");
        RepoDescriptionCall skippedFallback =
                call(repo, DescriptionCallKind.NEW, day, DescriptionCallStatus.SKIPPED_COST, null);
        skippedFallback.markFallbackSkipped("claude-opus-4-8");
        em.flush();

        List<AdminRepoCallView> calls =
                query.repoPage("acme", "bare").orElseThrow().calls();

        assertThat(List.of(ok, jsonFailed, skipped, skippedFallback))
                .extracting(RepoDescriptionCall::isRefused)
                .containsOnly(false);
        assertThat(List.of(mainRefused, fallbackRefused, cyber))
                .extracting(RepoDescriptionCall::isRefused)
                .containsOnly(true);
        assertThat(calls)
                .extracting(AdminRepoCallView::model, AdminRepoCallView::refusal, AdminRepoCallView::cost)
                .containsExactly(
                        tuple("claude-opus-4-8 (거절 뒤 다시 요청)", null, null),
                        tuple("claude-opus-5-5", "claude-opus-5-5 거절 · cyber · 보안 공격 방법으로 읽힐 수 있어요", "$0.00"),
                        tuple("claude-opus-4-8 (거절 뒤 다시 요청)", "claude-opus-4-8 거절 · 분류 없음", "$0.00"),
                        tuple("claude-opus-5-5", "claude-opus-5-5 거절 · 분류 없음", "$0.00"),
                        tuple(null, null, null),
                        tuple("claude-opus-5-5", null, "$0.05"),
                        tuple("claude-opus-5-5", null, "$0.05"));
    }

    private RepoDescriptionCall modelCall(
            Repo repo, LocalDate date, DescriptionCallStatus status, String model, String cost) {
        RepoDescriptionCall c = new RepoDescriptionCall(repo.getId(), DescriptionCallKind.NEW, date, status, null, NOW);
        c.recordResponse(model, 10, 20, new BigDecimal(cost), "");
        em.persist(c);
        return c;
    }
}
