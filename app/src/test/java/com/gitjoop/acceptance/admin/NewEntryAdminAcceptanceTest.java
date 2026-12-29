package com.gitjoop.acceptance.admin;

import static com.gitjoop.acceptance.support.MultiDayRunner.concat;
import static com.gitjoop.acceptance.support.MultiDayRunner.list;
import static com.gitjoop.acceptance.support.MultiDayRunner.names;
import static com.gitjoop.acceptance.support.MultiDayRunner.returnAnalysis;
import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.acceptance.support.FakeGitHubClient.RepoResponse;
import com.gitjoop.acceptance.support.FakeLlmClient.Behavior;
import com.gitjoop.acceptance.support.MultiDayRunner;
import com.gitjoop.batch.schedule.DailyBatchRunner;
import com.gitjoop.core.view.admin.AdminRepoView;
import com.gitjoop.core.view.admin.AdminRunDetailView;
import com.gitjoop.core.view.admin.AdminRunListView;
import com.gitjoop.core.view.admin.AdminRunRowView;
import java.time.LocalDate;
import java.util.List;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * TE-023: 관리 화면의 새로 들어온 레포·계속 있는 레포(F-035, F-036, F-038, gitjoop-docs#263). 하루는 {@link MultiDayRunner}가 실제 하루
 * 배치로 돌리고(정기 배치 tick), 관리 화면은 관리 포트 요청으로 본다.
 *
 * <p>12/10 탑10: 1~5위 계속 있는 레포(12/9부터), 6위 다시 돌아온 레포(변화 있음, AI 성공), 7위 다시 돌아온 레포(변화 있음, AI 실패 → 짧은 소개),
 * 8위 다시 돌아온 레포(변화 없음), 9·10위 처음 들어온 레포.
 */
class NewEntryAdminAcceptanceTest extends AdminAcceptanceSupport {

    private static final LocalDate DEC_1 = LocalDate.of(2026, 12, 1);
    private static final LocalDate DEC_2 = LocalDate.of(2026, 12, 2);
    private static final LocalDate DEC_9 = LocalDate.of(2026, 12, 9);
    private static final LocalDate DEC_10 = LocalDate.of(2026, 12, 10);

    private static final List<String> STAY = names("stay", "s", 5);
    private static final List<String> BACK = names("back", "r", 3);
    private static final List<String> FRESH = names("fresh", "f", 2);

    private static final String STAY_SKIP = "계속 있는 저장소라 AI를 부르지 않아요";
    private static final String NO_CHANGE_SKIP = "마지막 소개일 이후 변화가 없어 AI를 부르지 않았어요";

    @Autowired
    private DailyBatchRunner runner;

    private MultiDayRunner days;

    @BeforeEach
    void multiDayRunner() {
        days = new MultiDayRunner(clock, trending, github, llm, mailSender, runner, jdbc);
    }

    private void fourDays() {
        List<String> early = concat(BACK, names("early", "e", 7));
        days.runDay(DEC_1, list(early));
        days.runDay(DEC_2, list(early));
        days.runDay(DEC_9, list(concat(STAY, names("ninth", "x", 5))));
        days.prepare(list(concat(STAY, BACK, FRESH)));
        for (String changed : BACK.subList(0, 2)) {
            github.givenRepo(changed, RepoResponse.of(changed).withReadme("# " + changed + "\n\n새 기능\n"));
        }
        llm.forPrompt(
                MultiDayRunner.promptKey(BACK.get(0)),
                Behavior.success(returnAnalysis("새 기능을 들고 돌아왔어요", "README에 새 기능이 생겼어요.", "readme")));
        llm.forPrompt(MultiDayRunner.promptKey(BACK.get(1)), Behavior.failure());
        days.run(DEC_10);
    }

    @Test
    @DisplayName("F-035: A1 행에 새로 들어온 레포 수(전체·다시 돌아온·짧은)와 계속 있는 레포 수가 나온다")
    void runListCountsNewAndStaying() throws Exception {
        fourDays();

        Page page = adminGet("/admin/runs");

        assertThat(page.status()).isEqualTo(200);
        AdminRunRowView row = page.model("runs", AdminRunListView.class).rows().stream()
                .filter(r -> r.date().equals(DEC_10))
                .findFirst()
                .orElseThrow();
        assertThat(row.newCount()).as("12/10 새로 들어온 레포 수").isEqualTo(5);
        assertThat(row.fullCount()).as("12/10 전체 소개 수").isEqualTo(2);
        assertThat(row.returnCount()).as("12/10 다시 돌아온 소개 수").isEqualTo(2);
        assertThat(row.shortCount()).as("12/10 짧은 소개 수").isEqualTo(1);
        assertThat(row.stayCount()).as("12/10 계속 있는 레포 수").isEqualTo(5);
        Element tr = Jsoup.parse(page.html())
                .selectFirst("a[href=/admin/runs/" + DEC_10 + "]")
                .closest("tr");
        assertThat(tr.text()).as("A1 12/10 행").contains("새 5 (전체 2 · 다시 돌아온 2 · 짧은 1)", "계속 5");
    }

    @Test
    @DisplayName("F-036·F-038: A2에 구분·AI를 부르지 않은 이유가 보이고, 계속 있는 레포 행에는 다시 분석 버튼이 없으며 POST하면 대상이 아니라는 안내다")
    void runDetailShowsKindsAndRejectsReanalyzeOfStayingRepo() throws Exception {
        fourDays();

        Page page = adminGet("/admin/runs/" + DEC_10);

        assertThat(page.status()).isEqualTo(200);
        List<AdminRepoView> repos = page.model("run", AdminRunDetailView.class).repos();
        assertThat(repos).extracting(AdminRepoView::fullName).containsExactlyElementsOf(concat(STAY, BACK, FRESH));
        Document doc = Jsoup.parse(page.html());
        for (String name : STAY) {
            assertRow(doc, name, "계속 있는 저장소", STAY_SKIP, false);
        }
        assertRow(doc, BACK.get(0), "다시 돌아온 저장소", null, true);
        assertRow(doc, BACK.get(1), "다시 돌아온 저장소", null, true);
        assertRow(doc, BACK.get(2), "다시 돌아온 저장소", NO_CHANGE_SKIP, false);
        for (String name : FRESH) {
            assertRow(doc, name, "처음 들어온 저장소", null, true);
        }

        llm.reset();
        String staying = STAY.getFirst();
        Page redirect = adminPost("/admin/runs/" + DEC_10 + "/repos/" + staying + "/reanalyze");

        assertThat(redirect.status()).isEqualTo(303);
        assertThat(redirect.location())
                .as("계속 있는 레포 다시 분석 POST")
                .isEqualTo("/admin/runs/" + DEC_10 + "?notice=REANALYZE_NOT_ANALYZABLE#" + staying.replace("/", "--"));
        assertThat(follow(redirect).html()).contains("AI 분석 대상이 아니에요(계속 있거나, 변화 없이 다시 돌아온 저장소).");
        assertThat(llm.requests()).as("AI 호출 0번").isEmpty();
    }

    /** A2 레포 표에서 그 레포 행의 구분·AI를 부르지 않은 이유·다시 분석 버튼. */
    private static void assertRow(Document doc, String fullName, String kind, String skip, boolean reanalyzeButton) {
        Element row = doc.getElementById(fullName.replace("/", "--"));
        assertThat(row).as("A2 %s 행", fullName).isNotNull();
        List<String> cells = row.select("> td").stream().map(Element::text).toList();
        assertThat(cells.get(2)).as("A2 %s 구분", fullName).isEqualTo(kind);
        assertThat(cells.get(4)).as("A2 %s AI를 부르지 않은 이유", fullName).isEqualTo(skip == null ? "" : skip);
        assertThat(row.select("form button").eachText())
                .as("A2 %s 다시 분석 버튼", fullName)
                .isEqualTo(reanalyzeButton ? List.of("다시 분석") : List.of());
    }
}
