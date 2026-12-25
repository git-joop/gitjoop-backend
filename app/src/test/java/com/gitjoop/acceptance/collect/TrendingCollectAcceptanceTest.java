package com.gitjoop.acceptance.collect;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.acceptance.support.TrendingFixtures;
import com.gitjoop.batch.collect.CollectStep;
import com.gitjoop.batch.collect.TrendingItem;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;
import org.junit.jupiter.api.Test;

/**
 * TE-004: Trending 수집(F-014)과 수집 성공 판단(F-015).
 *
 * <ul>
 *   <li>F-014 수용 기준 "Trending daily 전체 목록을 수집해 §4.1의 값을 저장한다" — 05:00 시각 규칙은 스케줄러라 TE-006이 확인한다.</li>
 *   <li>F-015 수용 기준 "§4.1의 실패 조건에 해당하면 실패로 기록하고 그 목록을 비교 기준으로 쓰지 않는다"</li>
 * </ul>
 */
class TrendingCollectAcceptanceTest extends CollectSelectAcceptanceTest {

    private static final LocalDate D1 = LocalDate.of(2026, 11, 23);
    private static final LocalDate D2 = LocalDate.of(2026, 11, 24);
    private static final LocalDate D3 = LocalDate.of(2026, 11, 25);

    // ── F-014 ───────────────────────────────────────────────

    @Test
    void F014_목록_전체를_순위_이름_설명_언어_총스타_오늘스타로_저장한다() {
        List<TrendingItem> items = TrendingFixtures.normal();

        Day day = runDay(D3, items);

        assertThat(day.collect()).isEqualTo(CollectStep.Result.SUCCESS);
        assertThat(trending.calls()).isEqualTo(1);
        Map<String, Object> snapshot = jdbc.queryForMap(
                "select success, entry_count, failure_reason from trending_snapshot where run_id = ? and period = 'DAILY'",
                day.runId());
        assertThat(snapshot).containsEntry("success", true).containsEntry("entry_count", items.size());
        assertThat(snapshot.get("failure_reason")).isNull();

        List<Map<String, Object>> saved = jdbc.queryForList("""
                select r.owner, r.name, r.full_name, e.rank, e.description, e.language, e.total_stars, e.today_stars
                from trending_entry e
                join trending_snapshot s on s.id = e.snapshot_id
                join repository r on r.id = e.repo_id
                where s.run_id = ? and s.period = 'DAILY'
                order by e.rank
                """, day.runId());
        assertThat(saved).hasSize(TrendingFixtures.NORMAL_SIZE); // 11위 아래도 모두 저장 (전체 목록)
        for (int i = 0; i < items.size(); i++) {
            TrendingItem expected = items.get(i);
            assertThat(saved.get(i))
                    .containsEntry("rank", expected.rank())
                    .containsEntry("full_name", expected.fullName())
                    .containsEntry("owner", expected.fullName().split("/", -1)[0])
                    .containsEntry("name", expected.fullName().split("/", -1)[1])
                    .containsEntry("description", expected.description())
                    .containsEntry("language", expected.language())
                    .containsEntry("total_stars", expected.totalStars())
                    .containsEntry("today_stars", expected.todayStars());
        }
    }

    @Test
    void F014_다음_날_다시_나온_레포는_레포_행을_새로_만들지_않고_그날_값으로_항목을_저장한다() {
        runDay(D2, TrendingFixtures.items(12));
        List<TrendingItem> today = new ArrayList<>(TrendingFixtures.items(12));
        today.set(0, new TrendingItem(1, "owner1/repo1", "바뀐 설명", null, 20_000, 3_000)); // 설명·언어 비어도 됨
        today.add(TrendingFixtures.item(13));

        Day day = runDay(D3, today);

        assertThat(day.collect()).isEqualTo(CollectStep.Result.SUCCESS);
        assertThat(count("repository")).isEqualTo(13);
        assertThat(jdbc.queryForObject(
                        "select first_seen_date from repository where full_name = 'owner1/repo1'", LocalDate.class))
                .isEqualTo(D2);
        assertThat(jdbc.queryForObject(
                        "select first_seen_date from repository where full_name = 'owner13/repo13'", LocalDate.class))
                .isEqualTo(D3);
        assertThat(jdbc.queryForMap("""
                select e.description, e.language, e.total_stars, e.today_stars from trending_entry e
                join trending_snapshot s on s.id = e.snapshot_id join repository r on r.id = e.repo_id
                where s.run_id = ? and s.period = 'DAILY' and r.full_name = 'owner1/repo1'
                """, day.runId()))
                .containsEntry("description", "바뀐 설명")
                .containsEntry("language", null)
                .containsEntry("total_stars", 20_000)
                .containsEntry("today_stars", 3_000);
    }

    @Test
    void F014_정확히_10개면_성공이다() {
        assertThat(runDay(D3, TrendingFixtures.items(10)).collect()).isEqualTo(CollectStep.Result.SUCCESS);
    }

    // ── F-015: 실패 조건 ──────────────────────────────────────

    @Test
    void F015_레포가_10개_미만이면_실패로_기록하고_항목을_저장하지_않는다() {
        assertFailed(runDay(D3, TrendingFixtures.nineItems()));
    }

    @Test
    void F015_총_스타_수가_빈_항목이_있으면_실패다() {
        assertFailed(runDay(D3, TrendingFixtures.blankStars()));
    }

    @Test
    void F015_오늘_스타_수가_빈_항목이_있으면_실패다() {
        assertFailed(runDay(
                D3,
                replaceAt(
                        6,
                        i -> new TrendingItem(
                                i.rank(), i.fullName(), i.description(), i.language(), i.totalStars(), null))));
    }

    @Test
    void F015_이름이_빈_항목이_있으면_실패다() {
        assertFailed(runDay(
                D3,
                replaceAt(
                        2,
                        i -> new TrendingItem(
                                i.rank(), " ", i.description(), i.language(), i.totalStars(), i.todayStars()))));
    }

    @Test
    void F015_순위가_빈_항목이_있으면_실패다() {
        assertFailed(runDay(
                D3,
                replaceAt(
                        3,
                        i -> new TrendingItem(
                                null, i.fullName(), i.description(), i.language(), i.totalStars(), i.todayStars()))));
    }

    @Test
    void F015_같은_레포가_두_번_나오면_실패다() {
        // 02-architecture.md §2.5: 순위 숫자가 없는 페이지에서 구조 변경을 알아채는 조건
        assertFailed(runDay(D3, replaceAt(11, i -> TrendingFixtures.item(i.rank(), "owner1/repo1"))));
    }

    @Test
    void F015_네트워크_오류면_실패이고_다시_요청하지_않는다() {
        assertFailed(runDayWithNetworkError(D3));
    }

    @Test
    void F015_같은_날_다시_실행해도_다시_요청하지_않고_저장된_결과를_돌려준다() {
        Day failed = runDayWithNetworkError(D3);
        trending.respondWith(TrendingFixtures.normal());

        assertThat(collectStep.run(failed.runId())).isEqualTo(CollectStep.Result.FAILED);
        assertThat(trending.calls()).isEqualTo(1);
        assertThat(count("trending_snapshot where period = 'DAILY'")).isEqualTo(1);
    }

    // ── F-015: 실패한 목록은 비교 기준이 아님 ──────────────────────

    @Test
    void F015_실패한_날의_목록은_직전_수집으로_쓰지_않는다() {
        // 11/23 성공(10개), 11/24 실패(9개 — 이름만 보면 11/25와 같은 레포), 11/25 성공
        List<TrendingItem> d1 = TrendingFixtures.items(10);
        List<TrendingItem> d2 = List.of(
                TrendingFixtures.item(1, "fresh1/a"),
                TrendingFixtures.item(2, "fresh2/b"),
                TrendingFixtures.item(3, "fresh3/c"),
                TrendingFixtures.item(4, "fresh4/d"),
                TrendingFixtures.item(5, "fresh5/e"),
                TrendingFixtures.item(6, "fresh6/f"),
                TrendingFixtures.item(7, "fresh7/g"),
                TrendingFixtures.item(8, "fresh8/h"),
                TrendingFixtures.item(9, "fresh9/i"));
        List<TrendingItem> d3 = new ArrayList<>(TrendingFixtures.items(10));
        d3.set(9, TrendingFixtures.item(10, "fresh1/a")); // 실패한 날 1위로 '보였던' 레포

        runDay(D1, d1);
        trending.reset();
        assertFailed(runDay(D2, d2));
        Day day3 = runDay(D3, d3);

        assertThat(day3.collect()).isEqualTo(CollectStep.Result.SUCCESS);
        assertThat(jdbc.queryForObject(
                        "select previous_success_run_date from daily_run where id = ?", LocalDate.class, day3.runId()))
                .isEqualTo(D1);
        Map<String, Map<String, Object>> intros = introductions(day3.runId());
        assertThat(intros.get("fresh1/a").get("previous_rank"))
                .as("실패한 날의 순위는 직전 순위가 아니다")
                .isNull();
        assertThat(intros.get("owner1/repo1").get("previous_rank")).isEqualTo(1);
        // 실패한 날의 레포는 repository 행도 만들지 않았다가 11/25에 처음 생긴다
        assertThat(jdbc.queryForObject(
                        "select first_seen_date from repository where full_name = 'fresh1/a'", LocalDate.class))
                .isEqualTo(D3);
    }

    // ──────────────────────────────────────────────────────

    private void assertFailed(Day day) {
        assertThat(day.collect()).isEqualTo(CollectStep.Result.FAILED);
        assertThat(trending.calls()).as("재시도 없음 (F-016)").isEqualTo(1);
        Map<String, Object> snapshot = jdbc.queryForMap(
                "select success, failure_reason from trending_snapshot where run_id = ? and period = 'DAILY'",
                day.runId());
        assertThat(snapshot.get("success")).isEqualTo(false);
        assertThat((String) snapshot.get("failure_reason")).isNotBlank();
        assertThat(entryCount(day.runId())).isZero();
        assertThat(jdbc.queryForObject("""
                select count(*) from trending_entry e join trending_snapshot s on s.id = e.snapshot_id
                where s.run_id = ? and s.period = 'DAILY'""", Integer.class, day.runId())).isZero();
        assertThat(jdbc.queryForObject(
                        "select count(*) from introduction where run_id = ?", Integer.class, day.runId()))
                .isZero();
        trending.reset(); // 다음 날 호출 수를 다시 센다
    }

    private static List<TrendingItem> replaceAt(int index, UnaryOperator<TrendingItem> change) {
        List<TrendingItem> list = new ArrayList<>(TrendingFixtures.normal());
        list.set(index, change.apply(list.get(index)));
        return List.copyOf(list);
    }
}
