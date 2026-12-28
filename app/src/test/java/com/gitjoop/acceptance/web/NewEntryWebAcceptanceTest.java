package com.gitjoop.acceptance.web;

import static com.gitjoop.acceptance.support.MultiDayRunner.concat;
import static com.gitjoop.acceptance.support.MultiDayRunner.hookOf;
import static com.gitjoop.acceptance.support.MultiDayRunner.list;
import static com.gitjoop.acceptance.support.MultiDayRunner.names;
import static com.gitjoop.acceptance.support.MultiDayRunner.orderOfAppearance;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import com.gitjoop.acceptance.support.AcceptanceTest;
import com.gitjoop.acceptance.support.MultiDayRunner;
import com.gitjoop.batch.schedule.DailyBatchRunner;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MvcResult;

/**
 * TE-023: 새로 들어온 레포·계속 있는 레포가 웹 화면에 메일과 같게 나오는지(F-012, F-013, F-029). 하루는 {@link MultiDayRunner}가
 * 실제 하루 배치로 돌리고, 화면은 {@code MockMvc}로 앱 전체에 요청해 렌더링된 HTML을 jsoup으로 본다.
 */
class NewEntryWebAcceptanceTest extends AcceptanceTest {

    private static final LocalDate DEC_1 = LocalDate.of(2026, 12, 1);
    private static final LocalDate DEC_2 = LocalDate.of(2026, 12, 2);
    private static final LocalDate DEC_3 = LocalDate.of(2026, 12, 3);
    private static final LocalDate DEC_10 = LocalDate.of(2026, 12, 10);

    @Autowired
    private DailyBatchRunner runner;

    private MultiDayRunner days;

    @BeforeEach
    void multiDayRunner() {
        days = new MultiDayRunner(clock, trending, github, llm, mailSender, runner, jdbc);
    }

    /** 12/1 탑10 10개, 12/2 그중 2·5·8·9위 자리에 새로 들어온 레포 4개, 12/3은 12/2와 같은 탑10(새로 들어온 레포 0개). */
    private List<String> threeDays(List<String> base, List<String> fresh) {
        days.runDay(DEC_1, list(base));
        List<String> dec2 = new ArrayList<>(base);
        dec2.set(1, fresh.get(0));
        dec2.set(4, fresh.get(1));
        dec2.set(7, fresh.get(2));
        dec2.set(8, fresh.get(3));
        days.runDay(DEC_2, list(dec2));
        days.runDay(DEC_3, list(dec2));
        return dec2;
    }

    @Test
    @DisplayName("F-012: W9(/archive/{date})는 메일과 같은 순서다: 새로 들어온 레포(순위순) 다음 계속 있는 레포(순위순)")
    void archiveDetailHasMailOrder() throws Exception {
        List<String> base = names("base", "k", 10);
        List<String> fresh = names("fresh", "n", 4);
        List<String> dec2 = threeDays(base, fresh);

        List<String> stay = dec2.stream().filter(n -> !fresh.contains(n)).toList();
        List<String> expected = concat(fresh, stay);
        assertThat(orderOfAppearance(days.mailOn(DEC_2).text(), expected))
                .as("12/2 메일 순서")
                .isEqualTo(expected);
        Document page = page("/archive/" + DEC_2);
        List<String> anchors = page.select("main li.rank-item").eachAttr("id");
        assertThat(anchors)
                .as("12/2 W9 줄 순서(앵커)")
                .isEqualTo(expected.stream().map(n -> n.replace("/", "--")).toList());
        assertThat(page.select("main .digest__new li.rank-item").eachAttr("id"))
                .as("12/2 W9 새로 들어온 레포")
                .isEqualTo(fresh.stream().map(n -> n.replace("/", "--")).toList());
        assertThat(page.select("main .digest__stay li.rank-item").eachAttr("id"))
                .as("12/2 W9 계속 있는 레포")
                .isEqualTo(stay.stream().map(n -> n.replace("/", "--")).toList());
    }

    @Test
    @DisplayName("F-029: W1은 새로 들어온 레포가 0개인 날(12/3)을 건너뛰고 그 앞 날(12/2)의 탑10을 순위순으로 보여 준다")
    void homePreviewSkipsNoNewEntryDay() throws Exception {
        List<String> fresh = names("fresh", "n", 4);
        List<String> dec2 = threeDays(names("base", "k", 10), fresh);
        assertThat(days.mailOn(DEC_3).subject()).as("12/3은 0개인 날").isEqualTo("[깃줍] 12/3 오늘은 새 저장소가 없어요");

        Document home = page("/");

        assertThat(home.select(".home-board__date").text()).as("W1 판 날짜").isEqualTo("12월 2일 (수)");
        assertThat(home.select(".home-board li h3 a").eachText())
                .as("W1 판: 12/2 탑10의 1~3위(계속 있는 레포 포함)")
                .containsExactlyElementsOf(hooks(dec2.subList(0, 3)));
        assertThat(home.select(".home-more li h3 a").eachText())
                .as("W1 이런 레포도 주웠어요: 12/2 탑10의 4~10위")
                .containsExactlyElementsOf(hooks(dec2.subList(3, 10)));
        assertThat(home.select(".home-story h3 a").eachText())
                .as("W1 소개 글: 12/2에 새로 들어온 레포 중 순위가 가장 높은 1개")
                .containsExactly(hookOf(fresh.getFirst()));
        assertThat(home.select(".home-board li h3 a, .home-more li h3 a, .home-story h3 a")
                        .eachAttr("href"))
                .as("W1 제목 링크는 모두 12/2 W9로")
                .hasSize(11)
                .allSatisfy(href -> assertThat(href).contains("/archive/" + DEC_2 + "#"));
    }

    private static List<String> hooks(List<String> repos) {
        return repos.stream().map(MultiDayRunner::hookOf).toList();
    }

    @Test
    @DisplayName("F-013: W10 소개 기록에는 계속 있는 레포로 실린 날이 없고, 다시 돌아온 날 줄에 돌아온 안내가 있다")
    void repoPageLogShowsNewEntryDaysOnly() throws Exception {
        String repo = "log/back";
        List<String> others = names("plain", "p", 9);
        List<String> top = concat(others.subList(0, 2), List.of(repo), others.subList(2, 9));
        days.runDay(DEC_1, list(top));
        days.runDay(DEC_2, list(top));
        List<String> returnTop = concat(List.of(names("new", "n", 1).getFirst(), repo), names("new", "m", 8));
        days.runDay(DEC_10, list(returnTop));
        assertThat(days.introduction(DEC_2, repo)).as("12/2 %s", repo).containsEntry("entry_kind", "STAYING");
        assertThat(days.introduction(DEC_10, repo)).as("12/10 %s", repo).containsEntry("entry_kind", "RETURNED");

        Document page = page("/repos/" + repo);

        List<Element> rows = page.select(".intro-log__row");
        assertThat(rows).as("W10 %s 소개 기록 줄(12/10, 12/1)", repo).hasSize(2);
        assertThat(rows.get(0).select(".intro-log__date").text()).isEqualTo("2026년 12월 10일");
        assertThat(rows.get(0).select(".intro-log__rank").text()).isEqualTo("2위");
        assertThat(rows.get(0).select(".intro-log__line").text())
                .as("W10 12/10 줄: 돌아온 안내")
                .isEqualTo("12/1 이후 처음으로 탑10에 돌아왔어요. 이번에 돌아온 이유는 확인하지 못했어요.");
        assertThat(rows.get(1).select(".intro-log__date").text()).isEqualTo("2026년 12월 1일");
        assertThat(rows.get(1).select(".intro-log__line").text())
                .as("W10 12/1 줄: 전체 소개는 이유가 있으면 이유")
                .isEqualTo("지금 뜨는 이유");
        assertThat(page.select(".intro-log").text())
                .as("W10 소개 기록에 계속 있는 레포로 실린 12/2 없음")
                .doesNotContain("2026년 12월 2일");
    }

    private Document page(String path) throws Exception {
        MvcResult result =
                mvc.perform(get(path).header(HttpHeaders.HOST, "localhost")).andReturn();
        assertThat(result.getResponse().getStatus()).as("GET %s", path).isEqualTo(200);
        return Jsoup.parse(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }
}
