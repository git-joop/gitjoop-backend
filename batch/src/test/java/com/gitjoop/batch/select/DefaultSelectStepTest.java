package com.gitjoop.batch.select;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.gitjoop.core.intro.AnalysisStatus;
import com.gitjoop.core.intro.Introduction;
import com.gitjoop.core.intro.IntroductionRepository;
import com.gitjoop.core.intro.IntroVolume;
import com.gitjoop.core.intro.ShortReason;
import com.gitjoop.core.repo.Repo;
import com.gitjoop.core.repo.RepoRepository;
import com.gitjoop.core.run.DailyRun;
import com.gitjoop.core.run.DailyRunRepository;
import com.gitjoop.core.run.DailyRunStatus;
import com.gitjoop.core.testsupport.PostgresContainerConfiguration;
import com.gitjoop.core.trending.TrendingEntry;
import com.gitjoop.core.trending.TrendingEntryRepository;
import com.gitjoop.core.trending.TrendingSnapshot;
import com.gitjoop.core.trending.TrendingSnapshotRepository;
import jakarta.persistence.EntityManager;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;

/** BE-003 수용 기준을 실제 DB(postgres:18, Flyway V1)로 확인한다. */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({PostgresContainerConfiguration.class, DefaultSelectStep.class})
@TestPropertySource(properties = "spring.jpa.hibernate.ddl-auto=validate")
class DefaultSelectStepTest {

    static final Instant NOW = SelectTestApplication.NOW;
    static final LocalDate D1 = LocalDate.of(2026, 11, 26);
    static final LocalDate D2 = D1.plusDays(1);
    static final LocalDate D3 = D1.plusDays(2);
    static final LocalDate TODAY = D1.plusDays(3);

    @Autowired SelectStep step;
    @Autowired DailyRunRepository runs;
    @Autowired RepoRepository repos;
    @Autowired TrendingSnapshotRepository snapshots;
    @Autowired TrendingEntryRepository entries;
    @Autowired IntroductionRepository introductions;
    @Autowired EntityManager em;
    @Autowired Clock clock;

    final Map<String, Repo> repoByName = new LinkedHashMap<>();

    @Test
    void 서비스의_첫_성공_수집이면_기준선이고_소개_행이_0개다() {
        DailyRun today = collect(TODAY, true, "a", "b", "c", "d", "e", "f", "g", "h", "i", "j", "k");

        assertThat(step.run(today.getId())).isEqualTo(SelectStep.Result.BASELINE);
        assertThat(introductionsOf(today)).isEmpty();
    }

    @Test
    void 이전에_실패한_수집만_있으면_여전히_첫_성공_수집이다() {
        collect(D3, false, "a", "b");
        DailyRun today = collect(TODAY, true, "a", "b", "c", "d", "e", "f", "g", "h", "i", "j", "k");

        assertThat(step.run(today.getId())).isEqualTo(SelectStep.Result.BASELINE);
        assertThat(introductionsOf(today)).isEmpty();
    }

    @Test
    void 탑10_신규_진입_재등장을_표시하고_소개_행을_만든다() {
        // D1: old, reentry 등장 / D2: old만 / 오늘: 1~10위(old 1위, fresh 3위, reentry 5위 …) + 탑10 밖 신규(late) + 탑10 밖 기존(stay)
        collect(D1, true, "old", "reentry", "stay");
        collect(D2, true, "old", "stay", "x2", "x4", "x6", "x7", "x8", "x9", "x10", "x11");
        DailyRun today = collect(TODAY, true,
                "old", "x2", "fresh", "x4", "reentry", "x6", "x7", "x8", "x9", "x10", "late", "stay");

        assertThat(step.run(today.getId())).isEqualTo(SelectStep.Result.SELECTED);

        Map<String, Introduction> intros = introductionsOf(today);
        assertThat(intros).containsOnlyKeys("old", "x2", "fresh", "x4", "reentry", "x6", "x7", "x8", "x9", "x10",
                "late");
        assertThat(intros.get("fresh")).satisfies(i -> {
            assertThat(i.getRank()).isEqualTo(3);
            assertThat(i.isTop10()).isTrue();
            assertThat(i.isNewEntry()).isTrue();
            assertThat(i.isReentry()).isFalse();
            assertThat(i.getPreviousRank()).isNull();
            assertThat(i.getPlannedVolume()).isEqualTo(IntroVolume.FULL);
            assertThat(i.getAnalysisStatus()).isEqualTo(AnalysisStatus.PENDING);
        });
        assertThat(intros.get("reentry")).satisfies(i -> {
            assertThat(i.isTop10()).isTrue();
            assertThat(i.isReentry()).isTrue();
            assertThat(i.isNewEntry()).isFalse();
            assertThat(i.getPrevAppearanceStart()).isEqualTo(D1);
            assertThat(i.getPrevAppearanceEnd()).isEqualTo(D1);
            assertThat(i.getPrevBestRank()).isEqualTo(2);
        });
        assertThat(intros.get("late")).satisfies(i -> {
            assertThat(i.isTop10()).isFalse();
            assertThat(i.isNewEntry()).isTrue();
            assertThat(i.getPlannedVolume()).isEqualTo(IntroVolume.FULL);
        });
        assertThat(intros.get("old")).satisfies(i -> {
            assertThat(i.isTop10()).isTrue();
            assertThat(i.isNewEntry()).isFalse();
            assertThat(i.isReentry()).isFalse();
            assertThat(i.getPreviousRank()).isEqualTo(1);
            assertThat(i.getTop10StreakDays()).isEqualTo(3);
            assertThat(i.getPlannedVolume()).isEqualTo(IntroVolume.FULL);
        });
    }

    @Test
    void 실패한_날의_스냅샷은_비교에_쓰지_않는다() {
        // D2 성공: a 1위. D3 실패: a 없이 b만(실패 스냅샷에 남은 항목). 오늘: a, b.
        // 직전 수집 = D2 → a는 재등장이 아니라 계속 있던 레포, b는 실패 스냅샷에만 있었으므로 신규 진입.
        // 실제 수집은 실패하면 trending_entry를 만들지 않는다(§2.5). 여기서는 실패 스냅샷에 항목이 남아 있어도
        // 비교에 쓰지 않는지 확인하려고 일부러 넣은 방어용 데이터다.
        collect(D2, true, "a", "y2", "y3", "y4", "y5", "y6", "y7", "y8", "y9", "y10");
        collect(D3, false, "b");
        DailyRun today = collect(TODAY, true, "a", "b", "y3", "y4", "y5", "y6", "y7", "y8", "y9", "y10");

        step.run(today.getId());

        Map<String, Introduction> intros = introductionsOf(today);
        assertThat(intros.get("a")).satisfies(i -> {
            assertThat(i.isReentry()).isFalse();
            assertThat(i.isNewEntry()).isFalse();
            assertThat(i.getPreviousRank()).isEqualTo(1);
            assertThat(i.getTop10StreakDays()).isEqualTo(2); // 실패한 D3는 건너뜀
        });
        assertThat(intros.get("b").isNewEntry()).isTrue();
    }

    @Test
    void 이미_소개한_탑10은_짧은_소개로_계획한다() {
        collect(D2, true, "a", "y2", "y3", "y4", "y5", "y6", "y7", "y8", "y9", "y10");
        collect(D3, true, "a", "y2", "y3", "y4", "y5", "y6", "y7", "y8", "y9", "y10");
        repoByName.get("a").setLastFullIntroDate(D2);
        DailyRun today = collect(TODAY, true, "a", "y2", "y3", "y4", "y5", "y6", "y7", "y8", "y9", "y10");

        step.run(today.getId());

        Introduction a = introductionsOf(today).get("a");
        assertThat(a.isAlreadyIntroduced()).isTrue();
        assertThat(a.getPlannedVolume()).isEqualTo(IntroVolume.SHORT);
        assertThat(a.getVolume()).isEqualTo(IntroVolume.SHORT);
        assertThat(a.getAnalysisStatus()).isEqualTo(AnalysisStatus.NOT_REQUIRED);
        assertThat(introductionsOf(today).get("y2").getPlannedVolume()).isEqualTo(IntroVolume.FULL);
    }

    @Test
    void 같은_날_다시_실행해도_소개_행이_늘지_않는다() {
        collect(D3, true, "a", "y2", "y3", "y4", "y5", "y6", "y7", "y8", "y9", "y10");
        DailyRun today = collect(TODAY, true, "a", "new1", "y3", "y4", "y5", "y6", "y7", "y8", "y9", "y10", "new2");

        step.run(today.getId());
        em.flush();
        int first = countIntroductions(today);

        assertThat(step.run(today.getId())).isEqualTo(SelectStep.Result.SELECTED);
        em.flush();

        assertThat(first).isEqualTo(11);
        assertThat(countIntroductions(today)).isEqualTo(first);
    }

    @Test
    void 직전_성공_수집_날짜_칸은_쓰지_않는다() {
        // previous_success_run_date는 CollectStep(BE-002)만 채운다(§2.3). 실제 직전 성공일(D3)과 다른 값을 넣어 두고
        // 선별 뒤에도 그대로인지 본다. 기준선일 때도 같다.
        collect(D3, true, "a", "y2", "y3", "y4", "y5", "y6", "y7", "y8", "y9", "y10");
        DailyRun today = collect(TODAY, true, "a", "y2", "y3", "y4", "y5", "y6", "y7", "y8", "y9", "y10");
        today.setPreviousSuccessRunDate(D1);
        em.flush();

        assertThat(step.run(today.getId())).isEqualTo(SelectStep.Result.SELECTED);
        em.flush();
        em.clear();

        assertThat(runs.findById(today.getId()).orElseThrow().getPreviousSuccessRunDate()).isEqualTo(D1);
    }

    @Test
    void 기준선이어도_직전_성공_수집_날짜_칸은_쓰지_않는다() {
        DailyRun today = collect(TODAY, true, "a", "b");

        assertThat(step.run(today.getId())).isEqualTo(SelectStep.Result.BASELINE);
        em.flush();
        em.clear();

        assertThat(runs.findById(today.getId()).orElseThrow().getPreviousSuccessRunDate()).isNull();
    }

    @Test
    void 상한을_넘은_탑10은_짧은_소개와_CAP_EXCEEDED로_저장한다() {
        // 실제 탑 범위(1~10위)로는 상한 15개를 넘길 수 없으므로 탑 범위를 20으로 넓힌 계산기로 저장 경로를 확인한다.
        DefaultSelectStep wide = new DefaultSelectStep(runs, snapshots, entries, introductions, em, clock,
                new SelectionCalculator(20, SelectionCalculator.FULL_INTRO_CAP));
        String[] old = new String[16];
        for (int i = 0; i < old.length; i++) {
            old[i] = "r" + (i + 1);
        }
        collect(D3, true, old);
        String[] todayNames = new String[18];
        System.arraycopy(old, 0, todayNames, 0, old.length);
        todayNames[16] = "n17";
        todayNames[17] = "n18";
        DailyRun today = collect(TODAY, true, todayNames);

        assertThat(wide.run(today.getId())).isEqualTo(SelectStep.Result.SELECTED);

        Map<String, Introduction> intros = introductionsOf(today);
        assertThat(intros).hasSize(18);
        for (int i = 1; i <= 15; i++) {
            Introduction intro = intros.get("r" + i);
            assertThat(intro.getPlannedVolume()).as("r" + i).isEqualTo(IntroVolume.FULL);
            assertThat(intro.getShortReason()).as("r" + i).isNull();
        }
        assertThat(intros.get("r16")).satisfies(i -> {
            assertThat(i.getPlannedVolume()).isEqualTo(IntroVolume.SHORT);
            assertThat(i.getVolume()).isEqualTo(IntroVolume.SHORT);
            assertThat(i.getShortReason()).isEqualTo(ShortReason.CAP_EXCEEDED);
            assertThat(i.getAnalysisStatus()).isEqualTo(AnalysisStatus.NOT_REQUIRED);
        });
        assertThat(intros.get("n17").getPlannedVolume()).isEqualTo(IntroVolume.FULL);
        assertThat(intros.get("n18").getPlannedVolume()).isEqualTo(IntroVolume.FULL);
        assertThat(intros.get("n18").getAnalysisStatus()).isEqualTo(AnalysisStatus.PENDING);
    }

    @Test
    void 오늘_수집이_실패했으면_선별하지_않는다() {
        collect(D3, true, "a");
        DailyRun today = collect(TODAY, false, "a");

        assertThatThrownBy(() -> step.run(today.getId())).isInstanceOf(IllegalStateException.class);
    }

    /** 그날 수집을 저장한다. 이름 순서가 순위다. */
    private DailyRun collect(LocalDate date, boolean success, String... names) {
        DailyRun run = runs.save(new DailyRun(date, success ? DailyRunStatus.SELECTING : DailyRunStatus.COLLECT_FAILED,
                NOW));
        TrendingSnapshot snapshot = snapshots.save(new TrendingSnapshot(run, success, names.length, NOW));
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
