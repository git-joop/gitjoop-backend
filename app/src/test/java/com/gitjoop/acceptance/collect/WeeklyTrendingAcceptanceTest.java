package com.gitjoop.acceptance.collect;

import static com.gitjoop.acceptance.support.MultiDayRunner.hookOf;
import static com.gitjoop.acceptance.support.MultiDayRunner.list;
import static com.gitjoop.acceptance.support.MultiDayRunner.names;
import static com.gitjoop.acceptance.support.MultiDayRunner.newCard;
import static com.gitjoop.acceptance.support.MultiDayRunner.newSection;
import static com.gitjoop.acceptance.support.MultiDayRunner.orderOfAppearance;
import static com.gitjoop.acceptance.support.MultiDayRunner.stayLine;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import com.gitjoop.acceptance.support.AcceptanceTest;
import com.gitjoop.acceptance.support.MultiDayRunner;
import com.gitjoop.acceptance.support.RecordingMailSender.SentMail;
import com.gitjoop.batch.collect.TrendingItem;
import com.gitjoop.batch.schedule.DailyBatchRunner;
import com.gitjoop.core.port.AlertType;
import com.gitjoop.mail.send.OutgoingMail;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;

/**
 * TE-032: 주간 목록 저장(F-053)이 하루 배치 전체에서 daily와 섞이지 않는지 확인한다(F-018, DEC-48).
 * 주간 목록은 순서가 daily와 반대이고 맨 앞에 daily에 없는 레포({@link #WEEKLY_ONLY})가 있다. 주간 항목의 설명·언어·스타는
 * daily에 없는 값이라, 화면·메일에 주간 값이 섞이면 {@link #assertNoWeeklyValue}가 알아챈다.
 */
class WeeklyTrendingAcceptanceTest extends AcceptanceTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 11, 25);
    private static final LocalDate YESTERDAY = TODAY.minusDays(1);
    private static final String SUBSCRIBER = "reader@example.com";

    private static final List<String> TOP10 = names("daily", "d", 10);
    private static final String WEEKLY_OWNER = "weekonly";
    private static final List<String> WEEKLY_ONLY = names(WEEKLY_OWNER, "w", 3);
    private static final String WEEKLY_DESCRIPTION = "주간목록설명표식";
    private static final String WEEKLY_LANGUAGE = "Zig";

    @Autowired
    private DailyBatchRunner runner;

    private MultiDayRunner days;

    @BeforeEach
    void multiDayRunner() {
        days = new MultiDayRunner(clock, trending, github, llm, mailSender, runner, jdbc);
    }

    // ── 저장 ─────────────────────────────────────────────────

    @Test
    @DisplayName("F-053: 05:00 배치 뒤 그날 daily·weekly 목록 전체가 목록 종류와 함께 저장되고, weekly 항목의 스타는 이번 주 받은 스타다")
    void savesBothListsWithPeriod() {
        List<TrendingItem> daily = list(TOP10);
        List<TrendingItem> weekly = weeklyOf(daily);
        days.prepare(daily);
        trending.respondWeeklyWith(weekly);

        tick(LocalTime.of(5, 0));

        assertThat(snapshot("DAILY")).containsEntry("success", true).containsEntry("entry_count", daily.size());
        assertThat(snapshot("WEEKLY")).containsEntry("success", true).containsEntry("entry_count", weekly.size());
        assertThat(savedItems("DAILY")).as("daily 항목").isEqualTo(daily);
        assertThat(savedItems("WEEKLY")).as("weekly 항목(이번 주 받은 스타 포함)").isEqualTo(weekly);
    }

    // ── 메일·웹에 섞이지 않음 ────────────────────────────────────

    @Test
    @DisplayName("F-053·F-018: weekly가 daily와 다른 날에도 메일 1통과 W1·W8·W9·W10·W13은 daily 순위·스타이고, weekly에만 있는 레포는 어디에도 없다")
    void mailAndScreensUseDailyOnly() throws Exception {
        List<TrendingItem> daily = list(TOP10);
        List<TrendingItem> weekly = weeklyOf(daily);
        days.prepare(daily);
        trending.respondWeeklyWith(weekly);

        OutgoingMail mail = sendDay();

        assertThat(savedItems("WEEKLY")).as("섞일 수 있는 weekly 목록이 저장돼 있다").isEqualTo(weekly);
        assertMail(mail, daily);
        assertNoWeeklyValue("메일 글", mail.text(), weekly);
        assertNoWeeklyValue("메일 HTML", mail.html(), weekly);

        assertHome(page("/"), daily);
        Document dates = page("/archive/dates");
        assertThat(dates.select(".day-row__line").eachText()).as("W8 한 줄").containsExactly(hookOf(TOP10.getFirst()));
        assertThat(dates.select(".day-row__count").eachText()).as("W8 개수").containsExactly("새 저장소 10개");
        assertArchiveDetail(page("/archive/" + TODAY), daily);
        for (TrendingItem item : daily.subList(0, 10)) {
            assertRepoPage(page("/repos/" + item.fullName()), item);
        }
        assertRepoArchive(page("/archive"), daily);

        List<String> paths = new ArrayList<>(List.of("/", "/archive/dates", "/archive/" + TODAY, "/archive"));
        TOP10.forEach(name -> paths.add("/repos/" + name));
        for (String path : paths) {
            assertNoWeeklyValue(path, page(path).outerHtml(), weekly);
        }
        for (String name : WEEKLY_ONLY) {
            assertThat(statusOf("/repos/" + name)).as("W10 %s", name).isEqualTo(404);
        }
        assertThat(page("/archive?q=daily").select("li.repo-row"))
                .as("W13 검색은 daily 레포를 찾는다")
                .hasSize(10);
        assertThat(page("/archive?q=" + WEEKLY_OWNER).select("li.repo-row"))
                .as("W13 검색에 weekly에만 있는 레포는 없다")
                .isEmpty();
    }

    @Test
    @DisplayName("F-018: 어제 weekly 1위였지만 daily 탑10에 있었던 적이 없는 레포가 오늘 daily 탑10이면 처음 들어온 레포이고, 순위 변화는 daily끼리 비교한다")
    void yesterdaysWeeklyFirstIsFirstEntry() {
        String newcomer = WEEKLY_ONLY.getFirst();
        List<TrendingItem> yesterday = list(TOP10);
        days.prepare(yesterday);
        trending.respondWeeklyWith(weeklyOf(yesterday));
        days.run(YESTERDAY);
        assertThat(savedItems("WEEKLY", YESTERDAY).getFirst().fullName())
                .as("어제 weekly 1위")
                .isEqualTo(newcomer);
        assertThat(savedItems("DAILY", YESTERDAY))
                .as("어제 daily 목록에는 없음")
                .extracting(TrendingItem::fullName)
                .contains(TOP10.getFirst())
                .doesNotContain(newcomer);

        List<String> todayTop = new ArrayList<>(TOP10);
        todayTop.set(2, newcomer);
        days.runDay(TODAY, list(todayTop));

        assertThat(days.introduction(TODAY, newcomer))
                .containsEntry("rank", 3)
                .containsEntry("entry_kind", "FIRST")
                .containsEntry("planned_volume", "FULL");
        assertThat(jdbc.queryForObject("""
                select i.previous_rank from introduction i join daily_run d on d.id = i.run_id
                join repository r on r.id = i.repo_id where d.run_date = ? and r.full_name = ?""", Integer.class, TODAY, newcomer))
                .as("직전 순위 없음")
                .isNull();
        String text = days.mailOn(TODAY).text();
        assertThat(newCard(text, newcomer))
                .startsWith("3위\n")
                .contains(hookOf(newcomer))
                .doesNotContain("다시 왔어요");
        assertThat(stayLine(text, TOP10.getFirst()))
                .as("계속 있는 레포의 순위 변화는 어제 daily 순위와 비교")
                .isEqualTo("1위 " + TOP10.getFirst() + " 2일째 · 순위 그대로");
    }

    // ── 실패 ─────────────────────────────────────────────────

    @Test
    @DisplayName("F-053: weekly가 네트워크 오류인 날에도 08:00 메일이 나가고 운영자 알림이 0통이며 실패와 이유가 남는다")
    void weeklyNetworkErrorDoesNotStopTheDay() {
        List<TrendingItem> daily = list(TOP10);
        days.prepare(daily);

        assertMail(sendDay(), daily);

        assertWeeklyFailure(0, "네트워크 오류");
    }

    @Test
    @DisplayName("F-053: weekly가 9개뿐인 날에도 08:00 메일이 나가고 운영자 알림이 0통이며 실패와 이유가 남는다")
    void weeklyNineItemsDoesNotStopTheDay() {
        List<TrendingItem> daily = list(TOP10);
        days.prepare(daily);
        trending.respondWeeklyWith(weeklyOf(daily).subList(0, 9));

        assertMail(sendDay(), daily);

        assertWeeklyFailure(9, "10개 미만");
    }

    @Test
    @DisplayName("F-053: daily가 실패한 날은 수집 실패 알림 1통이고 메일이 없으며, weekly는 저장된다")
    void weeklyIsSavedWhenDailyFails() {
        List<TrendingItem> weekly = weeklyOf(list(TOP10));
        data.activeSubscriber(SUBSCRIBER);
        trending.failWithNetworkError();
        trending.respondWeeklyWith(weekly);

        tick(LocalTime.of(5, 0));
        tick(LocalTime.of(8, 0));
        tick(LocalTime.of(8, 5));

        assertThat(days.status(TODAY)).isEqualTo("COLLECT_FAILED");
        assertThat(operatorAlerts.sent()).singleElement().satisfies(a -> {
            assertThat(a.type()).isEqualTo(AlertType.COLLECT_FAILED);
            assertThat(a.date()).isEqualTo(TODAY);
        });
        assertThat(mailSender.sent()).as("메일 없음").isEmpty();
        assertThat(snapshot("DAILY")).containsEntry("success", false);
        assertThat(snapshot("WEEKLY")).containsEntry("success", true);
        assertThat(savedItems("WEEKLY")).isEqualTo(weekly);
    }

    // ── 준비·실행 ─────────────────────────────────────────────

    /** 주간 목록: {@link #WEEKLY_ONLY} 다음에 daily 레포를 거꾸로. 설명·언어·스타는 daily에 없는 값. */
    private static List<TrendingItem> weeklyOf(List<TrendingItem> daily) {
        List<String> names = new ArrayList<>(WEEKLY_ONLY);
        daily.reversed().forEach(item -> names.add(item.fullName()));
        List<TrendingItem> weekly = new ArrayList<>();
        for (String name : names) {
            int rank = weekly.size() + 1;
            weekly.add(new TrendingItem(
                    rank, name, WEEKLY_DESCRIPTION, WEEKLY_LANGUAGE, 80_000 + rank * 100, 40_000 + rank));
        }
        return List.copyOf(weekly);
    }

    private void tick(LocalTime time) {
        clock.set(TODAY, time);
        runner.tick();
    }

    /** 오늘 하루를 미리보기가 아닌 날로 돌린다. 08:00 전에는 메일이 없고, 08:00에 구독자에게 1통만 간다. */
    private OutgoingMail sendDay() {
        data.activeSubscriber(SUBSCRIBER);
        tick(LocalTime.of(5, 0));
        assertThat(days.status(TODAY)).isEqualTo("READY");
        jdbc.update("update daily_run set preview = false where run_date = ?", TODAY);
        moveDailyEntriesBehindWeekly();
        tick(LocalTime.of(7, 59));
        assertThat(mailSender.sent()).as("08:00 전에는 메일 없음").isEmpty();
        tick(LocalTime.of(8, 0));
        assertThat(days.status(TODAY)).isEqualTo("SENT");
        assertThat(mailSender.sent()).as("메일 1통").extracting(m -> m.mail().to()).containsExactly(SUBSCRIBER);
        SentMail sent = mailSender.sent().getFirst();
        return sent.mail();
    }

    /** 정렬 없는 조회에서 먼저 저장된 daily가 우연히 앞서 통과하지 않게, 같은 값으로 갱신해 daily 행을 weekly 뒤로 보낸다. */
    private void moveDailyEntriesBehindWeekly() {
        int moved = jdbc.update("""
                update trending_entry e set rank = e.rank from trending_snapshot s
                where s.id = e.snapshot_id and s.period = 'DAILY'""");
        assertThat(moved).as("갱신한 daily 항목 수").isEqualTo(MultiDayRunner.LIST_SIZE);
    }

    // ── 확인: 메일·화면 ─────────────────────────────────────────

    private static void assertMail(OutgoingMail mail, List<TrendingItem> daily) {
        assertThat(mail.subject()).isEqualTo("[깃줍] 11/25 오늘 주운 저장소 10개");
        assertThat(orderOfAppearance(newSection(mail.text()), TOP10))
                .as("메일 순서 = daily 순위")
                .isEqualTo(TOP10);
        for (TrendingItem item : daily.subList(0, 10)) {
            assertThat(newCard(mail.text(), item.fullName()))
                    .as("메일 %s 카드", item.fullName())
                    .startsWith(item.rank() + "위\n")
                    .contains("오늘 " + today(item) + "  총 " + total(item));
            assertThat(mail.html()).contains(today(item), total(item));
        }
    }

    private static void assertHome(Document home, List<TrendingItem> daily) {
        assertThat(home.select(".home-board li .home-repo__name").eachText())
                .as("W1 판: daily 1~3위")
                .isEqualTo(TOP10.subList(0, 3));
        assertThat(home.select(".home-board li .seat__rank").eachText()).containsExactly("1위", "2위", "3위");
        List<Element> more = home.select(".home-more li");
        assertThat(more).as("W1 이런 레포도 주웠어요: daily 4~10위").hasSize(7);
        for (int i = 0; i < more.size(); i++) {
            TrendingItem item = daily.get(i + 3);
            assertThat(more.get(i).select(".home-repo__name").text()).isEqualTo(item.fullName());
            assertThat(more.get(i).select(".seat__rank").text()).isEqualTo(item.rank() + "위");
            assertThat(more.get(i).select(".repo-meta").text())
                    .contains(item.language(), "스타 " + total(item), "오늘 " + today(item));
        }
    }

    private static void assertArchiveDetail(Document page, List<TrendingItem> daily) {
        List<Element> rows = page.select("main li.rank-item");
        assertThat(rows).as("W9 줄").hasSize(10);
        for (int i = 0; i < rows.size(); i++) {
            TrendingItem item = daily.get(i);
            assertThat(rows.get(i).select(".card__repo").text()).isEqualTo(item.fullName());
            assertThat(rows.get(i).select(".rank-chip").text()).isEqualTo(item.rank() + "위");
            assertThat(rows.get(i).select(".card__stars").text())
                    .as("W9 %s 스타", item.fullName())
                    .contains("오늘 " + today(item), "총 " + total(item));
        }
    }

    private static void assertRepoPage(Document page, TrendingItem item) {
        assertThat(page.select(".repo-head__name").text()).isEqualTo(item.fullName());
        Map<String, String> info = new HashMap<>();
        page.select("dl.info-list .info-list__row")
                .forEach(r -> info.put(r.select("dt").text(), r.select("dd").text()));
        assertThat(info)
                .as("W10 %s 레포 정보", item.fullName())
                .containsEntry("별", total(item) + " 2026년 11월 25일 기준")
                .containsEntry("언어", item.language());
        assertThat(page.select(".intro-log__rank").eachText())
                .as("W10 %s 소개 기록 순위", item.fullName())
                .containsExactly(item.rank() + "위");
        assertThat(page.select(".similar-list__link").eachAttr("href"))
                .as("W10 %s 비슷한 레포", item.fullName())
                .isNotEmpty()
                .allSatisfy(href -> assertThat(href).startsWith("/repos/daily/"));
    }

    private static void assertRepoArchive(Document page, List<TrendingItem> daily) {
        assertThat(page.select("li.repo-row a.repo-row__link").eachAttr("href"))
                .as("W13 줄")
                .containsExactlyInAnyOrderElementsOf(
                        TOP10.stream().map(n -> "/repos/" + n).toList());
        for (TrendingItem item : daily.subList(0, 10)) {
            Element row = page.selectFirst("a.repo-row__link[href=/repos/" + item.fullName() + "]");
            assertThat(row.select(".repo-row__stars").text())
                    .as("W13 %s 스타", item.fullName())
                    .isEqualTo(total(item));
            assertThat(row.select(".repo-row__meta").text()).contains(item.language());
        }
    }

    /** 주간에만 있는 레포 이름과 주간 항목의 설명·언어·스타(줄인 표시와 전체 표시)가 하나도 없다. */
    private static void assertNoWeeklyValue(String where, String content, List<TrendingItem> weekly) {
        assertThat(content).as(where).doesNotContain(WEEKLY_OWNER, WEEKLY_DESCRIPTION, WEEKLY_LANGUAGE);
        for (TrendingItem item : weekly) {
            assertThat(content)
                    .as("%s: %s의 주간 스타", where, item.fullName())
                    .doesNotContain(
                            String.format(Locale.ROOT, "%.1fk", item.totalStars() / 1000.0),
                            total(item),
                            String.format(Locale.ROOT, "%,d", item.todayStars()));
        }
    }

    /** 천 단위 쉼표 표시. daily 항목의 총 스타는 모두 1만 미만이라 메일·화면이 줄여 쓰지 않는다. */
    private static String total(TrendingItem item) {
        return String.format(Locale.ROOT, "%,d", item.totalStars());
    }

    private static String today(TrendingItem item) {
        return "+" + String.format(Locale.ROOT, "%,d", item.todayStars());
    }

    private Document page(String path) throws Exception {
        var response = mvc.perform(get(path).header(HttpHeaders.HOST, "localhost"))
                .andReturn()
                .getResponse();
        assertThat(response.getStatus()).as("GET %s", path).isEqualTo(200);
        return Jsoup.parse(response.getContentAsString(StandardCharsets.UTF_8));
    }

    private int statusOf(String path) throws Exception {
        return mvc.perform(get(path).header(HttpHeaders.HOST, "localhost"))
                .andReturn()
                .getResponse()
                .getStatus();
    }

    // ── 확인: DB ─────────────────────────────────────────────

    private void assertWeeklyFailure(int entryCount, String reason) {
        assertThat(trending.weeklyCalls()).as("weekly를 1번 요청했다").isEqualTo(1);
        assertThat(operatorAlerts.sent()).as("운영자 알림 0통").isEmpty();
        Map<String, Object> weekly = snapshot("WEEKLY");
        assertThat(weekly).containsEntry("success", false).containsEntry("entry_count", entryCount);
        assertThat((String) weekly.get("failure_reason")).contains(reason);
        assertThat(savedItems("WEEKLY")).as("실패한 weekly는 항목이 없다").isEmpty();
        assertThat(snapshot("DAILY")).containsEntry("success", true);
    }

    /** 오늘 그 종류의 스냅샷. 정확히 1행이 아니면 실패한다. */
    private Map<String, Object> snapshot(String period) {
        return jdbc.queryForMap("""
                select s.success, s.entry_count, s.failure_reason from trending_snapshot s
                join daily_run d on d.id = s.run_id where d.run_date = ? and s.period = ?""", TODAY, period);
    }

    private List<TrendingItem> savedItems(String period) {
        return savedItems(period, TODAY);
    }

    private List<TrendingItem> savedItems(String period, LocalDate date) {
        return jdbc.query(
                """
                select e.rank, r.full_name, e.description, e.language, e.total_stars, e.today_stars
                from trending_entry e join trending_snapshot s on s.id = e.snapshot_id
                join daily_run d on d.id = s.run_id join repository r on r.id = e.repo_id
                where d.run_date = ? and s.period = ? order by e.rank""",
                (rs, n) -> new TrendingItem(
                        rs.getInt("rank"),
                        rs.getString("full_name"),
                        rs.getString("description"),
                        rs.getString("language"),
                        rs.getInt("total_stars"),
                        rs.getInt("today_stars")),
                date,
                period);
    }
}
