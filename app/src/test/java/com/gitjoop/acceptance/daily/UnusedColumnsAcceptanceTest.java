package com.gitjoop.acceptance.daily;

import static com.gitjoop.acceptance.support.MultiDayRunner.list;
import static com.gitjoop.acceptance.support.MultiDayRunner.names;
import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.acceptance.support.AcceptanceTest;
import com.gitjoop.acceptance.support.MultiDayRunner;
import com.gitjoop.batch.schedule.DailyBatchRunner;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** BE-136 (02-architecture.md §4.5): 코드가 쓰지 않는 다섯 칸에 하루 배치가 남기는 값. 칸을 지우는 BE-137이 이 파일을 지운다. */
class UnusedColumnsAcceptanceTest extends AcceptanceTest {

    private static final LocalDate DAY = LocalDate.of(2026, 12, 29);

    @Autowired
    private DailyBatchRunner runner;

    @Test
    @DisplayName("하루 배치가 저장한 행의 is_top10은 true, scope는 FULL이고 evidence_text·detail·latest_release_tag는 비어 있다")
    void dailyBatchLeavesDefaults() {
        MultiDayRunner days = new MultiDayRunner(clock, trending, github, llm, mailSender, runner, jdbc);

        days.runDay(DAY, list(names("unused", "u", 10)));

        assertThat(days.status(DAY)).isEqualTo("SENT");
        List<Map<String, Object>> intros =
                jdbc.queryForList("select is_top10, evidence_text, detail from introduction");
        assertThat(intros)
                .hasSize(10)
                .allSatisfy(row -> assertThat(row)
                        .containsEntry("is_top10", true)
                        .containsEntry("evidence_text", null)
                        .containsEntry("detail", null));
        List<Map<String, Object>> details =
                jdbc.queryForList("select scope, latest_release_tag from repo_detail_snapshot");
        assertThat(details)
                .hasSize(10)
                .allSatisfy(row ->
                        assertThat(row).containsEntry("scope", "FULL").containsEntry("latest_release_tag", null));
    }
}
