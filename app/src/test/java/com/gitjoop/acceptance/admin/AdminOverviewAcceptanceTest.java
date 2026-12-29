package com.gitjoop.acceptance.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import com.gitjoop.core.view.admin.AdminOverviewView;
import com.gitjoop.core.view.admin.AdminRunDetailView;
import com.gitjoop.core.view.admin.AdminRunListView;
import com.gitjoop.core.view.admin.AdminTileView;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Function;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** BE-152, TE-045: 앱 전체와 실제 DB로 본 운영 현황과 하루 AI 비용 (F-060, F-035). */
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

    @Test
    @DisplayName("F-060: /admin은 운영 현황, /admin/runs는 날짜별 상태이고, 메뉴 5개가 어느 화면에서나 같은 순서로 있다")
    void menuLeadsToFiveScreens() throws Exception {
        List<String> urls = List.of("/admin", "/admin/runs", "/admin/repos", "/admin/inquiries", "/admin/settings");
        List<String> names = List.of("운영 현황", "날짜별 상태", "저장소", "문의", "설정 확인");
        for (int i = 0; i < urls.size(); i++) {
            Page page = adminGet(urls.get(i));
            assertThat(page.status()).as(urls.get(i)).isEqualTo(200);
            Document screen = page.document();
            assertThat(screen.select("h1").eachText()).as(urls.get(i)).containsExactly(names.get(i));
            assertThat(screen.select("nav.menu a").eachText()).as(urls.get(i)).isEqualTo(names);
            assertThat(screen.select("nav.menu a").eachAttr("href"))
                    .as(urls.get(i))
                    .isEqualTo(urls);
        }
    }

    @Test
    @DisplayName("F-033: 새 경로 /admin/runs와 /admin/inquiries는 일반 포트에서 404다")
    void newPathsAreClosedOnTheNormalPort() throws Exception {
        for (String path : List.of("/admin/runs", "/admin/inquiries", "/admin/inquiries?filter=unchecked&page=1")) {
            assertThat(adminGet(path).status()).as("관리 포트 %s", path).isEqualTo(200);
            assertThat(mvc.perform(get(path)).andReturn().getResponse().getStatus())
                    .as("일반 포트 %s", path)
                    .isEqualTo(404);
        }
    }

    @Test
    @DisplayName("F-060·F-035: 날마다 날짜별 상태의 AI 비용 칸이 운영 현황의 그날 합계 칸과 같고 레포 설명 비용이 들어 있다")
    void costCellsMatchDayByDay() throws Exception {
        givenNormalDay();
        runBatch(DAY.minusDays(1));
        runBatch(DAY);
        jdbc.update("update introduction set cost_usd = null");
        givenCosts(DAY.minusDays(1), "0.300", "1.100");
        givenCosts(DAY, "0.664", "2.224");

        Document runs = adminGet("/admin/runs").document();
        Document overview = adminGet("/admin").document();

        assertThat(cells(overview, "table.day-numbers", "11월 23일 (월)", "소개 글 비용", "저장소 설명 비용", "합계"))
                .containsExactly("$0.30", "$1.10", "$1.40");
        assertThat(cells(runs, "table.runs", "11월 23일 (월)", "AI 비용")).containsExactly("$1.40");
        assertThat(cells(overview, "table.day-numbers", "11월 24일 (화)", "소개 글 비용", "저장소 설명 비용", "합계"))
                .containsExactly("$0.66", "$2.22", "$2.89");
        assertThat(cells(runs, "table.runs", "11월 24일 (화)", "AI 비용")).containsExactly("$2.89");
    }

    @Test
    @DisplayName("F-060: 기록을 시작하기 전 날짜는 기록 없음이고, 최근 7일 표가 7줄, 그래프마다 날짜가 30개다")
    void daysBeforeTheFirstRecordSayNoRecord() throws Exception {
        LocalDate firstRun = LocalDate.of(2026, 11, 22);
        LocalDate firstStat = LocalDate.of(2026, 11, 24);
        LocalDate today = LocalDate.of(2026, 11, 25);
        givenNormalDay();
        runBatch(firstRun);
        jdbc.update("update introduction set cost_usd = null");
        givenCosts(firstRun, "0.500", "0.250");
        givenStat(firstStat, 6, 1, 0, 2, 4);
        givenStat(today, 7, 2, 1, 0, 3);

        Document overview = adminGet("/admin").document();

        String none = "기록 없음";
        assertThat(overview.select("table.day-numbers tbody tr").stream()
                        .map(row -> row.select("td").eachText())
                        .toList())
                .containsExactly(
                        List.of("11월 25일 (수)", "7", "2", "1", "0", "3", "$0.00", "$0.00", "$0.00"),
                        List.of("11월 24일 (화)", "6", "1", "0", "2", "4", "$0.00", "$0.00", "$0.00"),
                        List.of("11월 23일 (월)", none, none, none, none, none, "$0.00", "$0.00", "$0.00"),
                        List.of("11월 22일 (일)", none, none, none, none, none, "$0.50", "$0.25", "$0.75"),
                        List.of("11월 21일 (토)", none, none, none, none, none, none, none, none),
                        List.of("11월 20일 (금)", none, none, none, none, none, none, none, none),
                        List.of("11월 19일 (목)", none, none, none, none, none, none, none, none));
        assertThat(overview.select("svg.chart")).hasSize(2);
        assertThat(chartDays(overview, "최근 30일 날짜별 AI 비용")).hasSize(30).isEqualTo(tips(today, date -> {
            if (date.isBefore(firstRun)) {
                return none;
            }
            return date.equals(firstRun)
                    ? "소개 글 $0.50 · 저장소 설명 $0.25 · 합계 $0.75"
                    : "소개 글 $0.00 · 저장소 설명 $0.00 · 합계 $0.00";
        }));
        assertThat(chartDays(overview, "최근 30일 날짜별 활성 구독자 수")).hasSize(30).isEqualTo(tips(today, date -> {
            if (date.isBefore(firstStat)) {
                return none;
            }
            return date.equals(firstStat) ? "활성 6명" : "활성 7명";
        }));
    }

    /** 그날 1위 소개의 비용과 그날 레포 설명 호출 하나의 비용. */
    private void givenCosts(LocalDate date, String intro, String describe) {
        assertThat(jdbc.update(
                        "update introduction set cost_usd = ? where rank = 1"
                                + " and run_id = (select id from daily_run where run_date = ?)",
                        new BigDecimal(intro),
                        date))
                .as("%s 1위 소개", date)
                .isEqualTo(1);
        jdbc.update(
                "insert into repo_description_call (repo_id, kind, call_date, status, cost_usd, created_at)"
                        + " select min(repo_id), 'NEW', ?, 'OK', ?, ? from introduction",
                date,
                new BigDecimal(describe),
                Timestamp.from(clock.instant()));
    }

    private void givenStat(LocalDate date, int active, int joined, int left, int failures, int searches) {
        jdbc.update(
                "insert into daily_ops_stat (stat_date, active_subscribers, new_subscribers, left_subscribers,"
                        + " send_failures, empty_searches) values (?, ?, ?, ?, ?, ?)",
                date,
                active,
                joined,
                left,
                failures,
                searches);
    }

    /** 표에서 그 날짜 줄의 칸을 표 머리 이름으로 찾는다. */
    private static List<String> cells(Document screen, String table, String dateLabel, String... heads) {
        List<String> names = screen.select(table + " thead th").eachText();
        List<Element> rows = screen.select(table + " tbody tr").stream()
                .filter(row -> row.child(0).text().equals(dateLabel))
                .toList();
        assertThat(rows).as("%s의 %s 줄", table, dateLabel).hasSize(1);
        List<String> found = new ArrayList<>();
        for (String head : heads) {
            assertThat(Collections.frequency(names, head))
                    .as("%s의 %s 칸", table, head)
                    .isEqualTo(1);
            found.add(rows.getFirst().child(names.indexOf(head)).text());
        }
        return found;
    }

    private static List<String> chartDays(Document overview, String chartName) {
        return overview.select("svg.chart[aria-label=" + chartName + "] g.chart__day")
                .eachAttr("aria-label");
    }

    /** 오늘까지 30일의 {@code {M/D} · 값}. */
    private static List<String> tips(LocalDate today, Function<LocalDate, String> value) {
        DateTimeFormatter date = DateTimeFormatter.ofPattern("M/d");
        return today.minusDays(29)
                .datesUntil(today.plusDays(1))
                .map(day -> date.format(day) + " · " + value.apply(day))
                .toList();
    }
}
