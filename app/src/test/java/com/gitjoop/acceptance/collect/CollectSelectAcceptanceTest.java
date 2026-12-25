package com.gitjoop.acceptance.collect;

import com.gitjoop.acceptance.support.AcceptanceTest;
import com.gitjoop.acceptance.support.TestData;
import com.gitjoop.batch.collect.CollectStep;
import com.gitjoop.batch.collect.TrendingItem;
import com.gitjoop.batch.select.SelectStep;
import com.gitjoop.core.run.DailyRunStatus;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * TE-004 수집·선별 인수 테스트의 공용 도우미. 하루를 "그날 05:00으로 시계 맞춤 → {@code daily_run} 생성 →
 * {@link CollectStep#run} → 성공이면 {@link SelectStep#run}" 순서로 돌린다.
 *
 * <p>상태 전이는 스케줄러(BE-012) 몫이라 여기서는 단계만 직접 부른다(02-architecture.md §2.3). 하루 실행 행은
 * {@code COLLECTING}으로 만들고 바꾸지 않는다. 수집·선별 단계는 상태를 보지 않는다.
 */
abstract class CollectSelectAcceptanceTest extends AcceptanceTest {

    @Autowired
    protected CollectStep collectStep;

    @Autowired
    protected SelectStep selectStep;

    /** 하루 실행 결과. */
    protected record Day(long runId, LocalDate date, CollectStep.Result collect) {}

    /** 그날 가짜 Trending이 {@code items}를 돌려주게 하고 수집 → (성공이면) 선별을 돌린다. */
    protected Day runDay(LocalDate date, List<TrendingItem> items) {
        trending.respondWith(items);
        return runDay(date);
    }

    /** 그날 수집이 네트워크 오류로 실패하게 하고 수집을 돌린다. 선별은 부르지 않는다. */
    protected Day runDayWithNetworkError(LocalDate date) {
        trending.failWithNetworkError();
        return runDay(date);
    }

    private Day runDay(LocalDate date) {
        clock.set(date, TestData.COLLECT_TIME);
        long runId = data.run(date, DailyRunStatus.COLLECTING).getId();
        CollectStep.Result result = collectStep.run(runId);
        if (result == CollectStep.Result.SUCCESS) {
            selectStep.run(runId);
        }
        return new Day(runId, date, result);
    }

    /** 그날 소개 행: {@code owner/name} → 행 값(rank, previous_rank, is_top10, planned_volume, volume, run_date). 순위순. */
    protected Map<String, Map<String, Object>> introductions(long runId) {
        Map<String, Map<String, Object>> byName = new LinkedHashMap<>();
        for (Map<String, Object> row : jdbc.queryForList("""
                select r.full_name, i.rank, i.previous_rank, i.is_top10, i.planned_volume, i.volume,
                       i.analysis_status, d.run_date
                from introduction i
                join repository r on r.id = i.repo_id
                join daily_run d on d.id = i.run_id
                where i.run_id = ?
                order by i.rank
                """, runId)) {
            byName.put((String) row.get("full_name"), new HashMap<>(row));
        }
        return byName;
    }

    /** 그날 성공 스냅샷의 항목 수. 스냅샷이 없거나 실패면 0. */
    protected int entryCount(long runId) {
        return jdbc.queryForObject("""
                select count(*) from trending_entry e join trending_snapshot s on s.id = e.snapshot_id
                where s.run_id = ? and s.period = 'DAILY' and s.success
                """, Integer.class, runId);
    }

    protected int count(String table) {
        return jdbc.queryForObject("select count(*) from " + table, Integer.class);
    }
}
