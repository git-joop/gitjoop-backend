package com.gitjoop.acceptance.admin;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.core.view.admin.AdminOverviewView;
import com.gitjoop.core.view.admin.AdminRunDetailView;
import com.gitjoop.core.view.admin.AdminRunListView;
import com.gitjoop.core.view.admin.AdminTileView;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.LocalDate;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** BE-152: 앱 전체와 실제 DB로 본 운영 현황과 하루 AI 비용 (F-060, F-035). */
class AdminOverviewAcceptanceTest extends AdminAcceptanceSupport {

    static final LocalDate DAY = LocalDate.of(2026, 11, 24);

    @Test
    @DisplayName("F-060·F-035: 소개 비용과 레포 설명 비용의 합이 A1, A2 요약, 운영 현황에서 모두 $2.89다")
    void dayCostIsTheSameEverywhere() throws Exception {
        givenNormalDay();
        runBatch(DAY);
        jdbc.update("update introduction set cost_usd = null");
        jdbc.update("update introduction set cost_usd = ? where rank = 1", new BigDecimal("0.668"));
        jdbc.update(
                "insert into repo_description_call (repo_id, kind, call_date, status, cost_usd, created_at)"
                        + " select min(repo_id), 'NEW', ?, 'OK', ?, ? from introduction",
                DAY,
                new BigDecimal("2.221"),
                Timestamp.from(clock.instant()));

        Page runs = adminGet("/admin/runs");
        assertThat(runs.view()).isEqualTo("admin/runs");
        assertThat(runs.model("runs", AdminRunListView.class).rows().getFirst().aiCost())
                .isEqualTo("$2.89");
        Page run = adminGet("/admin/runs/" + DAY);
        assertThat(run.model("run", AdminRunDetailView.class).summary().aiCost())
                .isEqualTo("$2.89");

        Page overview = adminGet("/admin");
        assertThat(overview.status()).isEqualTo(200);
        assertThat(overview.view()).isEqualTo("admin/overview");
        AdminOverviewView view = overview.model("overview", AdminOverviewView.class);
        assertThat(view.days().get(1).dateLabel()).isEqualTo("11월 24일 (화)");
        assertThat(view.days().get(1).totalCost()).isEqualTo("$2.89");
        assertThat(view.tiles())
                .extracting(AdminTileView::label)
                .containsExactly("오늘 메일", "활성 구독자", "AI 비용 (30일)", "발송 실패 (30일)", "결과 없는 검색 (7일)");
        assertThat(view.tiles().get(2).value()).isEqualTo("$2.89");
        assertThat(overview.html()).contains("<h1>운영 현황</h1>", "$2.89");
    }
}
