package com.gitjoop.acceptance.ops;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.acceptance.support.AcceptanceTest;
import com.gitjoop.acceptance.support.MailLinks;
import com.gitjoop.acceptance.support.MultiDayRunner;
import com.gitjoop.acceptance.support.RealServerClient;
import com.gitjoop.acceptance.support.RealServerTest;
import com.gitjoop.batch.schedule.DailyBatchRunner;
import com.gitjoop.core.run.DailyRunStatus;
import com.gitjoop.core.testsupport.TestGitjoopProperties;
import java.net.URLEncoder;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.jsoup.Jsoup;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;

/**
 * TE-044: 하루 운영 숫자 (F-061, DEC-63, 02-architecture.md §4.8, §6.7 "결과 없는 검색 세기"). 구독, 해지, 웹훅, 검색은 모두 실제 서버
 * 포트로 보내고, 발송은 앱의 하루 배치({@link DailyBatchRunner})를 돌린다.
 */
@RealServerTest
@ExtendWith(OutputCaptureExtension.class)
@DisplayName("F-061 하루 운영 숫자")
class DailyOpsStatAcceptanceTest extends AcceptanceTest {

    private static final LocalDate DAY = LocalDate.of(2026, 11, 25);
    private static final LocalDate NEXT = DAY.plusDays(1);

    private static final List<String> TOP10 = MultiDayRunner.names("photo", "keeper", 10);
    private static final String REPO = TOP10.getFirst();

    /** 어느 레포에도 없는 검색어. 로그에 남으면 한글, 영어, 인코딩한 글자 가운데 하나로 나타난다. */
    private static final String NOWHERE = "비밀검색어 zqxsecret";

    private static final String NOWHERE_ENCODED = encode(NOWHERE);

    /** {@code daily_ops_stat} 한 행. 숫자가 {@code null}이면 읽다가 실패한다. */
    private record Day(LocalDate date, int active, int joined, int left, int sendFailures, int emptySearches) {}

    /** 응답에서 비교하는 것: 상태 코드, 이동 주소, 저장 금지 머리, 본문. */
    private record Reply(int status, Optional<String> location, Optional<String> cacheControl, String body) {

        static Reply of(HttpResponse<String> response) {
            return new Reply(
                    response.statusCode(),
                    response.headers().firstValue("Location"),
                    response.headers().firstValue("Cache-Control"),
                    response.body());
        }

        List<String> repos() {
            return Jsoup.parse(body).select("li.repo-row a.repo-row__link").eachAttr("href");
        }
    }

    @LocalServerPort
    private int port;

    @Autowired
    private DailyBatchRunner runner;

    private RealServerClient server;

    @BeforeEach
    void connect() {
        server = new RealServerClient(port);
        clock.set(DAY, LocalTime.of(10, 0));
    }

    @AfterEach
    void restoreTable() {
        jdbc.execute("alter table if exists daily_ops_stat_gone rename to daily_ops_stat");
    }

    private void breakTable() {
        jdbc.execute("alter table daily_ops_stat rename to daily_ops_stat_gone");
    }

    // ── 구독과 해지 ────────────────────────────────────────────

    @Test
    @DisplayName("신청만 하면 그대로이고 인증을 마치면 새 구독과 활성이 1 늘며, 수신 거부와 스팸 신고는 해지를 1씩 늘린다")
    void countsJoinsAndLeaves() throws Exception {
        activate("first@example.com");
        assertThat(days()).containsExactly(new Day(DAY, 1, 1, 0, 0, 0));

        String token = subscribe("second@example.com");
        assertThat(days()).as("신청만 함").containsExactly(new Day(DAY, 1, 1, 0, 0, 0));
        confirm(token);
        assertThat(days()).as("인증을 마침").containsExactly(new Day(DAY, 2, 2, 0, 0, 0));
        confirm(token);
        assertThat(days()).as("같은 링크를 다시 확인함").containsExactly(new Day(DAY, 2, 2, 0, 0, 0));

        activate("third@example.com");
        activate("fourth@example.com");
        assertThat(days()).containsExactly(new Day(DAY, 4, 4, 0, 0, 0));

        String leaving = unsubscribeToken("first@example.com");
        unsubscribe(leaving);
        assertThat(days()).as("화면 수신 거부").containsExactly(new Day(DAY, 3, 4, 1, 0, 0));
        unsubscribe(leaving);
        assertThat(days()).as("같은 수신 거부를 다시 함").containsExactly(new Day(DAY, 3, 4, 1, 0, 0));

        oneClick(unsubscribeToken("second@example.com"));
        assertThat(days()).as("원클릭 수신 거부").containsExactly(new Day(DAY, 2, 4, 2, 0, 0));

        complain("third@example.com");
        assertThat(days()).as("스팸 신고 웹훅").containsExactly(new Day(DAY, 1, 4, 3, 0, 0));
        assertThat(emails()).containsExactly("fourth@example.com");
    }

    @Test
    @DisplayName("하루가 지난 뒤 모두 해지해도 전날의 숫자는 그대로이고 해지는 그날에 들어간다")
    void yesterdayDoesNotChange() throws Exception {
        clock.set(DAY, LocalTime.of(23, 59));
        activate("page@example.com");
        activate("click@example.com");
        activate("spam@example.com");
        activate("gone@example.com");
        unsubscribe(unsubscribeToken("gone@example.com"));
        find("q=" + NOWHERE_ENCODED);
        Day yesterday = new Day(DAY, 3, 4, 1, 0, 1);
        assertThat(days()).containsExactly(yesterday);

        clock.set(NEXT, LocalTime.MIDNIGHT);
        unsubscribe(unsubscribeToken("page@example.com"));
        oneClick(unsubscribeToken("click@example.com"));
        complain("spam@example.com");

        assertThat(emails()).isEmpty();
        assertThat(days()).containsExactly(yesterday, new Day(NEXT, 0, 0, 3, 0, 0));
    }

    // ── 발송 실패 ─────────────────────────────────────────────

    @Test
    @DisplayName("발송에 실패한 구독자 수가 그날에 남고, 그 구독자가 해지해 발송 행이 지워진 뒤에도 그대로다")
    void sendFailuresStayAfterLeaving() throws Exception {
        List.of("ok@example.com", "bad1@example.com", "bad2@example.com").forEach(data::activeSubscriber);
        mailSender.failFor("bad1@example.com");
        mailSender.failFor("bad2@example.com");

        sendDay(DAY);
        assertThat(failedDeliveries()).isEqualTo(2);
        assertThat(days()).containsExactly(new Day(DAY, 3, 0, 0, 2, 0));

        oneClick(unsubscribeToken("bad1@example.com"));
        clock.set(DAY, LocalTime.of(8, 10));
        runner.tick();
        assertThat(failedDeliveries()).as("해지한 구독자의 발송 행은 지워짐").isEqualTo(1);
        Day first = new Day(DAY, 2, 0, 1, 2, 0);
        assertThat(days()).containsExactly(first);

        sendDay(NEXT);
        assertThat(days()).as("다음 날 실패는 다음 날에만").containsExactly(first, new Day(NEXT, 2, 0, 0, 1, 0));
        oneClick(unsubscribeToken("bad2@example.com"));

        assertThat(failedDeliveries()).isZero();
        assertThat(days()).containsExactly(first, new Day(NEXT, 1, 0, 1, 1, 0));
    }

    // ── 결과 없는 검색 ─────────────────────────────────────────

    @Test
    @DisplayName("결과 없는 검색은 find=1일 때만 1번 세고, 분류로만 0개인 검색, 쪽·정렬 주소, 303 뒤 화면은 세지 않으며 로그에 검색어가 없다")
    void countsOnlyRequestedEmptySearches(CapturedOutput output) throws Exception {
        archiveWithOneMediaRepo();
        assertThat(days()).containsExactly(new Day(DAY, 0, 0, 0, 0, 0));

        Reply found = find("q=" + NOWHERE_ENCODED);
        assertThat(found.location()).contains("/archive?q=" + NOWHERE_ENCODED);
        assertEmptySearches(1);
        assertThat(open(found.location().orElseThrow()).repos()).isEmpty();
        assertThat(open(found.location().orElseThrow()).status()).isEqualTo(200);
        assertEmptySearches(1);

        for (String address : List.of(
                "/archive?q=" + NOWHERE_ENCODED + "&page=2",
                "/archive?q=" + NOWHERE_ENCODED + "&sort=stars",
                "/archive?q=" + NOWHERE_ENCODED + "&sort=name&page=3",
                "/archive?q=" + NOWHERE_ENCODED + "&cat=media",
                "/archive?q=" + NOWHERE_ENCODED + "&find=0",
                "/archive?q=" + NOWHERE_ENCODED + "&find=")) {
            Reply reply = open(address);
            assertThat(reply.status()).as(address).isEqualTo(200);
            assertThat(reply.repos()).as(address).isEmpty();
        }
        assertEmptySearches(1);

        String repo = encode(REPO);
        assertThat(open("/archive?q=" + repo + "&cat=media").repos()).containsExactly("/repos/" + REPO);
        assertThat(open("/archive?q=" + repo + "&cat=docs").repos())
                .as("분류로만 0개")
                .isEmpty();
        find("q=" + repo + "&cat=docs");
        find("q=" + repo);
        find("cat=docs");
        assertEmptySearches(1);

        find("q=" + NOWHERE_ENCODED + "&cat=docs&lang=&sort=");
        assertEmptySearches(2);
        assertThat(days()).containsExactly(new Day(DAY, 0, 0, 0, 0, 2));
        assertThat(output.getAll()).as("로그를 잡고 있음").contains("발송 끝");
        assertNoSearchWords(output);
    }

    @Test
    @DisplayName("결과 없는 검색을 센 바로 뒤에 활성 구독자, 새 구독, 해지, 발송 실패 숫자는 그대로다")
    void emptySearchLeavesTheOtherNumbersAlone() throws Exception {
        List.of("ok@example.com", "bad1@example.com", "bad2@example.com").forEach(data::activeSubscriber);
        mailSender.failFor("bad1@example.com");
        mailSender.failFor("bad2@example.com");
        sendDay(DAY);
        activate("new@example.com");
        oneClick(unsubscribeToken("bad1@example.com"));
        assertThat(days()).containsExactly(new Day(DAY, 3, 1, 1, 2, 0));

        find("q=" + NOWHERE_ENCODED);

        assertThat(days()).containsExactly(new Day(DAY, 3, 1, 1, 2, 1));
    }

    // ── 숫자를 쓰지 못할 때 ─────────────────────────────────────

    @Test
    @DisplayName("숫자 표를 쓸 수 없어도 구독, 해지, 검색이 되고 로그에 검색어가 없으며, 표가 돌아오면 다시 센다")
    void everythingWorksWithoutTheTable(CapturedOutput output) throws Exception {
        archiveWithOneMediaRepo();
        Reply emptyBefore = find("q=" + NOWHERE_ENCODED);
        Reply foundBefore = find("q=" + encode(REPO));
        List<Day> before = days();
        breakTable();

        activate("page@example.com");
        activate("click@example.com");
        activate("spam@example.com");
        assertThat(emails()).containsExactly("click@example.com", "page@example.com", "spam@example.com");
        unsubscribe(unsubscribeToken("page@example.com"));
        assertThat(emails()).containsExactly("click@example.com", "spam@example.com");
        oneClick(unsubscribeToken("click@example.com"));
        assertThat(emails()).containsExactly("spam@example.com");
        complain("spam@example.com");
        assertThat(emails()).isEmpty();

        Reply empty = find("q=" + NOWHERE_ENCODED);
        assertThat(empty).isEqualTo(emptyBefore);
        Reply emptyPage = open(empty.location().orElseThrow());
        assertThat(emptyPage.status()).isEqualTo(200);
        assertThat(emptyPage.repos()).isEmpty();
        Reply found = find("q=" + encode(REPO));
        assertThat(found).isEqualTo(foundBefore);
        assertThat(open(found.location().orElseThrow()).repos()).containsExactly("/repos/" + REPO);

        assertThat(output.getAll())
                .as("세 가지 기록이 실제로 실패함")
                .contains("하루 운영 숫자를 적지 못함(새 구독)")
                .contains("하루 운영 숫자를 적지 못함(해지)")
                .contains("하루 운영 숫자를 적지 못함(결과 없는 검색)");
        assertNoSearchWords(output);

        restoreTable();
        assertThat(days()).isEqualTo(before).containsExactly(new Day(DAY, 0, 0, 0, 0, 1));
        activate("later@example.com");
        find("q=" + NOWHERE_ENCODED);
        assertThat(days()).containsExactly(new Day(DAY, 1, 1, 0, 0, 2));
    }

    // ── 개인정보 ──────────────────────────────────────────────

    @Test
    @DisplayName("표에는 날짜와 숫자 다섯 칸뿐이라 이메일 주소, 구독자 번호, 검색어, IP 주소를 담을 칸이 없다")
    void tableHoldsOnlyADateAndCounts() {
        List<String> columns = jdbc.queryForList("""
                select column_name || ' ' || data_type from information_schema.columns
                where table_schema = current_schema() and table_name = 'daily_ops_stat'
                """, String.class);

        assertThat(columns)
                .containsExactlyInAnyOrder(
                        "stat_date date",
                        "active_subscribers integer",
                        "new_subscribers integer",
                        "left_subscribers integer",
                        "send_failures integer",
                        "empty_searches integer");
    }

    // ── 도우미: 요청 ───────────────────────────────────────────

    /** 신청하고 인증 메일의 토큰을 돌려준다. */
    private String subscribe(String email) throws Exception {
        assertThat(server.postForm("/subscribe", "consent=true&email=" + encode(email))
                        .statusCode())
                .isEqualTo(303);
        return tokenIn(MailLinks.VERIFY_URL, email);
    }

    private void confirm(String token) throws Exception {
        assertThat(server.postForm("/subscribe/verify", "token=" + token).statusCode())
                .isEqualTo(200);
    }

    private void activate(String email) throws Exception {
        confirm(subscribe(email));
        assertThat(jdbc.queryForObject("select status from subscriber where email = ?", String.class, email))
                .isEqualTo("ACTIVE");
    }

    private void unsubscribe(String token) throws Exception {
        assertThat(server.postForm("/unsubscribe", "token=" + token).statusCode())
                .isEqualTo(303);
    }

    private void oneClick(String token) throws Exception {
        assertThat(server.postForm("/unsubscribe/one-click?token=" + token, "List-Unsubscribe=One-Click")
                        .statusCode())
                .isEqualTo(200);
    }

    /** 이 주소로 보내려고 한 마지막 메일(환영 메일, 정기 메일)의 수신 거부 토큰. */
    private String unsubscribeToken(String email) {
        return tokenIn(MailLinks.UNSUBSCRIBE_URL, email);
    }

    private String tokenIn(Pattern link, String email) {
        String text = mailSender.attempts().stream()
                .filter(mail -> mail.to().equals(email))
                .toList()
                .getLast()
                .text();
        Matcher matcher = link.matcher(text);
        assertThat(matcher.find()).as("%s가 받은 메일의 링크", email).isTrue();
        return matcher.group(1);
    }

    /** 이 주소의 스팸 신고 웹훅을 Svix 방식으로 서명해 보낸다 (01-backend-setup.md §5.2). */
    private void complain(String email) throws Exception {
        String id = "msg_" + UUID.randomUUID();
        String timestamp = Long.toString(clock.instant().getEpochSecond());
        String body = """
                {"type":"email.complained","created_at":"%s","data":{"email_id":"unknown","to":["%s"]}}""".formatted(clock.instant(), email);
        Map<String, String> headers = Map.of(
                "Content-Type",
                "application/json",
                "svix-id",
                id,
                "svix-timestamp",
                timestamp,
                "svix-signature",
                sign(id + "." + timestamp + "." + body));
        assertThat(server.post("/webhooks/resend", headers, BodyPublishers.ofString(body))
                        .statusCode())
                .isEqualTo(200);
    }

    private static String sign(String content) throws GeneralSecurityException {
        String secret = TestGitjoopProperties.RESEND_WEBHOOK_SECRET_VALUE.substring("whsec_".length());
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(Base64.getDecoder().decode(secret), "HmacSHA256"));
        return "v1," + Base64.getEncoder().encodeToString(mac.doFinal(content.getBytes(StandardCharsets.UTF_8)));
    }

    private Reply open(String address) throws Exception {
        return Reply.of(server.get(address));
    }

    /** 찾기 버튼처럼 {@code find=1}을 붙여 보낸다. 결과와 상관없이 303이고 이동 주소에 {@code find}가 없다. */
    private Reply find(String query) throws Exception {
        Reply reply = open("/archive?" + query + "&find=1");
        assertThat(reply.status()).isEqualTo(303);
        assertThat(reply.cacheControl()).contains("no-store");
        assertThat(reply.location())
                .hasValueSatisfying(to -> assertThat(to).startsWith("/archive?").doesNotContain("find"));
        return reply;
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8).replace("+", "%20");
    }

    // ── 도우미: 하루 배치 ────────────────────────────────────────

    /** 미리보기가 아닌 하루를 05:00부터 08:05까지 돌린다. */
    private void sendDay(LocalDate date) {
        clock.set(date, LocalTime.of(5, 0));
        data.run(date, DailyRunStatus.COLLECTING);
        jdbc.update("update daily_run set preview = false where run_date = ?", date);
        new MultiDayRunner(clock, trending, github, llm, mailSender, runner, jdbc)
                .runDay(date, MultiDayRunner.list(TOP10));
    }

    /** 구독자 없이 하루를 돌려 아카이브를 채우고 {@link #REPO}만 분류를 준다. */
    private void archiveWithOneMediaRepo() {
        sendDay(DAY);
        assertThat(jdbc.update("""
                insert into repo_description (repo_id, kind, description_date, summary, features, category, what, how, who,
                                              source_snapshot_id, is_current, created_at)
                select r.id, 'NEW', ?, '사진을 백업하는 도구', '[]', 'MEDIA', '[]', '{"paragraphs": [], "flow": null}', '[]',
                       s.id, true, s.fetched_at
                from repository r join repo_detail_snapshot s on s.repo_id = r.id
                where r.full_name = ?
                """, DAY, REPO)).isEqualTo(1);
    }

    // ── 도우미: 확인 ───────────────────────────────────────────

    private List<Day> days() {
        return jdbc.query(
                "select * from daily_ops_stat order by stat_date",
                (rs, n) -> new Day(
                        rs.getObject("stat_date", LocalDate.class),
                        rs.getObject("active_subscribers", Integer.class),
                        rs.getObject("new_subscribers", Integer.class),
                        rs.getObject("left_subscribers", Integer.class),
                        rs.getObject("send_failures", Integer.class),
                        rs.getObject("empty_searches", Integer.class)));
    }

    private void assertEmptySearches(int expected) {
        assertThat(days()).extracting(Day::emptySearches).containsExactly(expected);
    }

    private List<String> emails() {
        return jdbc.queryForList("select email from subscriber order by email", String.class);
    }

    private int failedDeliveries() {
        return jdbc.queryForObject("select count(*) from delivery where status = 'FAILED'", Integer.class);
    }

    private static void assertNoSearchWords(CapturedOutput output) {
        assertThat(output.getAll()).doesNotContain("비밀검색어", "zqxsecret", encode("비밀검색어"));
    }
}
