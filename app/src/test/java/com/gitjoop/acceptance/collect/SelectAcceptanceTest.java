package com.gitjoop.acceptance.collect;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.acceptance.support.TrendingFixtures;
import com.gitjoop.batch.collect.CollectStep;
import com.gitjoop.batch.collect.TrendingItem;
import java.sql.Date;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/**
 * TE-004: 소개 대상 선별(F-018), 소개 분량 판정 중 선별 단계의 계획 분량(F-019), 소개 이력 저장(F-026),
 * 첫 성공 수집한 날부터 소개(F-017 폐기, gitjoop-docs#41), 직전 순위 계산(F-015, 02-architecture.md §4.2).
 *
 * <p>F-019의 "짧은 소개는 F-024·F-025·F-032로 대체될 때만"은 TE-005가 확인한다. F-026의 "웹 레포 상세에서 조회"는
 * TE-007이 확인한다.
 */
class SelectAcceptanceTest extends CollectSelectAcceptanceTest {

    private static final LocalDate D1 = LocalDate.of(2026, 11, 23);
    private static final LocalDate D2 = LocalDate.of(2026, 11, 24);
    private static final LocalDate D3 = LocalDate.of(2026, 11, 25);

    // ── F-018, F-019 ─────────────────────────────────────────

    @Test
    void F018_F019_1위부터_10위까지_10개만_소개_행이_생기고_모두_계획_분량_전체_소개다() {
        Day day = runDay(D3, TrendingFixtures.normal()); // 25개

        Map<String, Map<String, Object>> intros = introductions(day.runId());
        assertThat(intros).hasSize(10);
        assertThat(intros.values()).extracting(r -> r.get("rank")).containsExactly(1, 2, 3, 4, 5, 6, 7, 8, 9, 10);
        assertThat(intros.keySet())
                .containsExactlyElementsOf(IntStream.rangeClosed(1, 10)
                        .mapToObj(n -> "owner" + n + "/repo" + n)
                        .toList());
        assertThat(intros.values()).allSatisfy(r -> {
            assertThat(r.get("planned_volume")).isEqualTo("FULL");
            assertThat(r.get("volume")).isEqualTo("FULL");
            assertThat(r.get("is_top10")).isEqualTo(true);
            assertThat(r.get("analysis_status")).as("상세 수집·AI 분석 대기").isEqualTo("PENDING");
        });
    }

    @Test
    void F018_11위_아래_레포는_소개_행_없이_목록에만_저장된다() {
        Day day = runDay(D3, TrendingFixtures.normal());

        assertThat(entryCount(day.runId())).isEqualTo(TrendingFixtures.NORMAL_SIZE);
        List<String> belowTop10 = jdbc.queryForList("""
                select r.full_name from trending_entry e
                join trending_snapshot s on s.id = e.snapshot_id join repository r on r.id = e.repo_id
                where s.run_id = ? and s.period = 'DAILY' and e.rank > 10 order by e.rank
                """, String.class, day.runId());
        assertThat(belowTop10)
                .hasSize(TrendingFixtures.NORMAL_SIZE - 10)
                .first()
                .isEqualTo("owner11/repo11");
        assertThat(jdbc.queryForObject("""
                select count(*) from introduction i join trending_entry e on e.repo_id = i.repo_id
                join trending_snapshot s on s.id = e.snapshot_id
                where i.run_id = ? and s.run_id = ? and s.period = 'DAILY' and e.rank > 10
                """, Integer.class, day.runId(), day.runId()))
                .isZero();
    }

    @Test
    void F018_F019_전날_전체_소개한_레포가_오늘도_탑10이면_계속_있는_레포_한_줄이다() {
        Day yesterday = runDay(D2, TrendingFixtures.normal());
        // 전날 소개가 끝까지 전체 소개로 확정된 것으로 둔다 (5단계 결과)
        jdbc.update(
                "update introduction set final_volume = 'FULL', analysis_status = 'DONE' where run_id = ?",
                yesterday.runId());
        List<TrendingItem> today = new ArrayList<>(TrendingFixtures.items(10));
        Collections.reverse(today); // 같은 10개, 순위만 뒤집음
        List<TrendingItem> reranked = IntStream.range(0, 10)
                .mapToObj(i -> TrendingFixtures.item(i + 1, today.get(i).fullName()))
                .toList();

        Day day = runDay(D3, reranked);

        Map<String, Map<String, Object>> intros = introductions(day.runId());
        assertThat(intros).hasSize(10);
        assertThat(intros.keySet()).isEqualTo(introductions(yesterday.runId()).keySet());
        assertThat(intros.values()).allSatisfy(r -> {
            assertThat(r.get("planned_volume")).isEqualTo("LINE");
            assertThat(r.get("volume")).isEqualTo("LINE");
        });
        assertThat(intros.get("owner10/repo10")).containsEntry("rank", 1).containsEntry("previous_rank", 10);
    }

    @Test
    void F018_같은_날_다시_선별해도_소개_행이_늘지_않는다() {
        Day day = runDay(D3, TrendingFixtures.normal());

        selectStep.run(day.runId());

        assertThat(count("introduction")).isEqualTo(10);
    }

    // ── F-017 폐기: 첫 성공 수집한 날부터 소개 ─────────────────────

    @Test
    void 첫_성공_수집한_날에도_소개_행_10개가_생기고_직전_순위가_없다() {
        Day day = runDay(D3, TrendingFixtures.normal());

        assertThat(day.collect()).isEqualTo(CollectStep.Result.SUCCESS);
        Map<String, Map<String, Object>> intros = introductions(day.runId());
        assertThat(intros).hasSize(10);
        assertThat(intros.values()).allSatisfy(r -> {
            assertThat(r.get("previous_rank")).isNull();
            assertThat(r.get("planned_volume")).isEqualTo("FULL");
        });
        assertThat(jdbc.queryForObject(
                        "select previous_success_run_date from daily_run where id = ?", LocalDate.class, day.runId()))
                .isNull();
    }

    @Test
    void 그전에_실패한_수집만_있었어도_첫_성공_수집한_날은_소개_행_10개에_직전_순위가_없다() {
        assertThat(runDayWithNetworkError(D1).collect()).isEqualTo(CollectStep.Result.FAILED);
        assertThat(runDay(D2, TrendingFixtures.nineItems()).collect()).isEqualTo(CollectStep.Result.FAILED);

        Day day = runDay(D3, TrendingFixtures.normal());

        Map<String, Map<String, Object>> intros = introductions(day.runId());
        assertThat(intros).hasSize(10);
        assertThat(intros.values())
                .allSatisfy(r -> assertThat(r.get("previous_rank")).isNull());
        assertThat(jdbc.queryForObject(
                        "select previous_success_run_date from daily_run where id = ?", LocalDate.class, day.runId()))
                .isNull();
    }

    // ── F-015, 02-architecture.md §4.2: 직전 순위 ──────────────────

    @Test
    void 직전_순위는_직전_성공_수집의_순위다() {
        // §4.2 예: 11/24 3위, 11/25 성공 수집 → 11/25의 직전 순위 3
        runDay(D2, TrendingFixtures.items(12));
        List<TrendingItem> today = new ArrayList<>(TrendingFixtures.items(12));
        today.set(0, TrendingFixtures.item(1, "owner3/repo3"));
        today.set(2, TrendingFixtures.item(3, "owner1/repo1"));
        today.set(4, TrendingFixtures.item(5, "newcomer/x")); // 직전 목록에 없던 레포
        today.set(5, TrendingFixtures.item(6, "owner12/repo12")); // 직전 12위 (탑10 밖) → 오늘 6위
        today.set(11, TrendingFixtures.item(12, "owner6/repo6")); // 직전 6위 → 오늘 12위 (소개 행 없음)

        Day day = runDay(D3, today);

        Map<String, Map<String, Object>> intros = introductions(day.runId());
        assertThat(intros.get("owner3/repo3")).containsEntry("rank", 1).containsEntry("previous_rank", 3);
        assertThat(intros.get("owner1/repo1")).containsEntry("rank", 3).containsEntry("previous_rank", 1);
        assertThat(intros.get("owner2/repo2")).containsEntry("rank", 2).containsEntry("previous_rank", 2);
        assertThat(intros.get("newcomer/x").get("previous_rank")).isNull();
        assertThat(intros.get("owner12/repo12")).containsEntry("rank", 6).containsEntry("previous_rank", 12);
        assertThat(intros).hasSize(10).doesNotContainKey("owner6/repo6");
        assertThat(jdbc.queryForObject(
                        "select previous_success_run_date from daily_run where id = ?", LocalDate.class, day.runId()))
                .isEqualTo(D2);
    }

    @Test
    void 수집_실패한_날을_사이에_두면_직전_순위는_마지막_성공_수집_기준이다() {
        // §4.2 예: 11/23 성공 5위, 11/24 수집 실패, 11/25 성공 → 11/25의 직전 순위 5
        List<TrendingItem> d1 = new ArrayList<>(TrendingFixtures.items(10));
        d1.set(4, TrendingFixtures.item(5, "target/repo"));
        List<TrendingItem> d3 = new ArrayList<>(TrendingFixtures.items(10));
        d3.set(0, TrendingFixtures.item(1, "target/repo"));
        d3.set(4, TrendingFixtures.item(5, "owner1/repo1"));

        Day day1 = runDay(D1, d1);
        Day day2 = runDayWithNetworkError(D2);
        Day day3 = runDay(D3, d3);

        assertThat(day1.collect()).isEqualTo(CollectStep.Result.SUCCESS);
        assertThat(day2.collect()).isEqualTo(CollectStep.Result.FAILED);
        assertThat(introductions(day2.runId())).isEmpty();
        Map<String, Map<String, Object>> intros = introductions(day3.runId());
        assertThat(intros).hasSize(10);
        assertThat(intros.get("target/repo")).containsEntry("rank", 1).containsEntry("previous_rank", 5);
        assertThat(intros.get("owner1/repo1")).containsEntry("rank", 5).containsEntry("previous_rank", 1);
        assertThat(jdbc.queryForObject(
                        "select previous_success_run_date from daily_run where id = ?", LocalDate.class, day3.runId()))
                .isEqualTo(D1);
    }

    @Test
    void 실패한_날이_목록_실패여도_직전_순위는_마지막_성공_수집_기준이다() {
        // 실패 사유가 네트워크 오류가 아니라 F-015 목록 조건(스타 수 빈 항목)인 경우
        List<TrendingItem> d1 = new ArrayList<>(TrendingFixtures.items(10));
        d1.set(4, TrendingFixtures.item(5, "target/repo"));
        List<TrendingItem> d3 = new ArrayList<>(TrendingFixtures.items(10));
        d3.set(0, TrendingFixtures.item(1, "target/repo"));
        d3.set(4, TrendingFixtures.item(5, "owner1/repo1"));

        runDay(D1, d1);
        assertThat(runDay(D2, TrendingFixtures.blankStars()).collect()).isEqualTo(CollectStep.Result.FAILED);
        Day day3 = runDay(D3, d3);

        assertThat(introductions(day3.runId()).get("target/repo")).containsEntry("previous_rank", 5);
    }

    // ── F-026 ───────────────────────────────────────────────

    @Test
    void F026_소개_행에_날짜_순위_계획_분량이_남고_날마다_이력으로_쌓인다() {
        List<TrendingItem> d1 = TrendingFixtures.items(10);
        List<TrendingItem> d3 = new ArrayList<>(TrendingFixtures.items(10));
        d3.set(0, TrendingFixtures.item(1, "owner4/repo4"));
        d3.set(3, TrendingFixtures.item(4, "owner1/repo1"));

        runDay(D1, d1);
        runDayWithNetworkError(D2);
        runDay(D3, d3);

        List<Map<String, Object>> history = jdbc.queryForList("""
                select d.run_date, i.rank, i.planned_volume from introduction i
                join daily_run d on d.id = i.run_id join repository r on r.id = i.repo_id
                where r.full_name = 'owner4/repo4' order by d.run_date
                """);
        assertThat(history).hasSize(2);
        assertThat(history.get(0))
                .containsEntry("run_date", Date.valueOf(D1))
                .containsEntry("rank", 4)
                .containsEntry("planned_volume", "FULL");
        assertThat(history.get(1))
                .containsEntry("run_date", Date.valueOf(D3))
                .containsEntry("rank", 1)
                .containsEntry("planned_volume", "LINE");
        assertThat(jdbc.queryForObject(
                        "select count(*) from introduction where planned_volume is null or rank is null",
                        Integer.class))
                .isZero();
        assertThat(count("introduction")).isEqualTo(20); // 실패한 날은 소개 행 없음
    }
}
