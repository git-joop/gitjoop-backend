package com.gitjoop.acceptance.welcome;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.gitjoop.acceptance.support.AcceptanceTest;
import com.gitjoop.acceptance.support.MailLinks;
import com.gitjoop.acceptance.support.MvcHelpers;
import com.gitjoop.acceptance.support.RecordingMailSender.SentMail;
import com.gitjoop.acceptance.support.TrendingFixtures;
import com.gitjoop.batch.collect.TrendingItem;
import com.gitjoop.batch.send.PrepareStep;
import com.gitjoop.batch.send.SendStep;
import com.gitjoop.core.intro.AnalysisStatus;
import com.gitjoop.core.intro.IntroVolume;
import com.gitjoop.core.intro.ShortReason;
import com.gitjoop.core.run.DailyRunStatus;
import com.gitjoop.core.testsupport.TestGitjoopProperties;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.stream.IntStream;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

/**
 * 환영 메일 인수 테스트(TE-015) 공용 도우미.
 *
 * <ul>
 *   <li><b>구독</b>: 신청(W3) → 인증 메일의 링크 → 구독 확인 POST(W4)를 {@code MockMvc}로 앱 전체에 보낸다. 인증 메일 실행기는
 *       동기라서({@code FakeExternalConfiguration}) 확인 응답이 온 뒤에는 환영 메일이 이미 {@code RecordingMailSender}에 있다.</li>
 *   <li><b>공개된 날</b>: 그날 성공 스냅샷(SENT)과 탑10 전체 소개를 {@code TestData}로 만들고 메일 준비 단계를 돌린다.
 *       레포 이름은 {@code {owner}/repo{순위}}, 1위 hook은 {@code {owner}/repo1 hook}이다. 그날 {@code preview}는
 *       {@code false}로 고정한다(발송 단계를 다시 불러도 운영자에게 가지 않게).</li>
 *   <li><b>미리보기 모드</b>: 인수 테스트 설정은 기본값(켜짐)이다. 그래서 이 패키지의 환영 메일에는 모두 준비 기간 문장이 있다.</li>
 *   <li><b>서명한 가짜 Resend 웹훅</b>: TE-003 {@code UnsubscribeAcceptanceSupport}와 같은 Svix 방식으로 테스트가 직접 서명한다.</li>
 * </ul>
 */
abstract class WelcomeAcceptanceSupport extends AcceptanceTest {

    static final String READER = "reader@example.com";
    static final String OPERATOR = TestGitjoopProperties.OPERATOR_ADDRESS_VALUE;
    static final String BASE = MailLinks.BASE_URL;

    /** 04-ui-design.md §8.3 환영 메일 문구. */
    static final String WELCOME_SUBJECT = "[깃줍] 구독을 환영해요";

    static final String VERIFY_SUBJECT = "[깃줍] 구독 인증을 완료해 주세요";
    static final String THANKS = "구독해 주셔서 고마워요.";
    static final String WITH_DIGEST = "매일 아침 8시(KST)에 아래와 같은 메일이 와요.";
    static final String WITHOUT_DIGEST = "매일 아침 8시(KST)에 GitHub Trending 탑10을 한국어로 보내 드려요.";
    static final String FIRST_MAIL_LATER = "첫 메일이 나가면 아침 8시에 보내 드릴게요.";
    static final String PREPARING = "지금은 준비 기간이라, 정기 메일은 정식 발송이 시작되면 보내드려요.";
    static final String PREHEADER_WITHOUT_DIGEST = "매일 아침 8시에 GitHub Trending 탑10을 보내 드려요.";
    static final String TOP10_TITLE = "새로 들어온 레포";

    @Autowired
    PrepareStep prepareStep;

    @Autowired
    SendStep sendStep;

    // ── 아카이브 ───────────────────────────────────────────────

    /** 그날 레포 10개 ({@code owner/repo1} … {@code owner/repo10}). */
    static List<TrendingItem> items(String owner) {
        return IntStream.rangeClosed(1, 10)
                .mapToObj(rank -> TrendingFixtures.item(rank, repo(owner, rank)))
                .toList();
    }

    static String repo(String owner, int rank) {
        return owner + "/repo" + rank;
    }

    /** {@code fullIntroduction}이 채우는 hook. */
    static String hookOf(String owner, int rank) {
        return repo(owner, rank) + " hook";
    }

    /** 공개된 날(SENT): 스냅샷 + 탑10 전체 소개 + 메일 준비. 실행 ID를 돌려준다. */
    long publishDay(LocalDate date, String owner) {
        return day(date, DailyRunStatus.SENT, owner);
    }

    /** 공개되지 않은 날(그 상태 그대로): 스냅샷 + 탑10 전체 소개 + 메일 준비. */
    long day(LocalDate date, DailyRunStatus status, String owner) {
        return day(date, status, owner, Set.of());
    }

    /** 공개된 날(SENT): {@code shortRanks} 순위는 짧은 소개(AI 실패), 나머지는 전체 소개(DESIGN.md §8 짧은 소개 한 줄 행). */
    long publishMixedDay(LocalDate date, String owner, Set<Integer> shortRanks) {
        return day(date, DailyRunStatus.SENT, owner, shortRanks);
    }

    private long day(LocalDate date, DailyRunStatus status, String owner, Set<Integer> shortRanks) {
        long runId = data.successfulSnapshot(date, status, items(owner)).runId();
        for (int rank = 1; rank <= 10; rank++) {
            if (shortRanks.contains(rank)) {
                data.introduction(runId, repo(owner, rank), rank, IntroVolume.FULL, i -> {
                    i.setVolume(IntroVolume.SHORT);
                    i.setShortReason(ShortReason.AI_FAILED);
                    i.setAnalysisStatus(AnalysisStatus.FAILED);
                });
            } else {
                data.fullIntroduction(runId, repo(owner, rank), rank);
            }
        }
        jdbc.update("update daily_run set preview = false where id = ?", runId);
        prepareStep.run(runId);
        return runId;
    }

    /** 공개됐지만 소개 행이 하나도 없는 날(탑10이 빈 날, 04-ui-design.md §4.4). */
    long publishEmptyDay(LocalDate date, String owner) {
        long runId = data.successfulSnapshot(date, items(owner)).runId();
        jdbc.update("update daily_run set preview = false where id = ?", runId);
        return runId;
    }

    // ── 구독 ──────────────────────────────────────────────────

    /** 동의에 체크하고 신청한 뒤 받은 마지막 인증 메일의 토큰. */
    String subscribeAndGetToken(String email) throws Exception {
        MvcResult result = mvc.perform(post("/subscribe").param("email", email).param("consent", "true"))
                .andReturn();
        assertThat(result.getResponse().getStatus()).as("신청 응답").isEqualTo(303);
        List<SentMail> verify = mailSender.sentTo(email).stream()
                .filter(m -> m.mail().subject().equals(VERIFY_SUBJECT))
                .toList();
        assertThat(verify).as("%s가 받은 인증 메일", email).isNotEmpty();
        Matcher m = MailLinks.VERIFY_URL.matcher(verify.getLast().mail().text());
        assertThat(m.find()).as("인증 메일의 인증 주소").isTrue();
        return m.group(1);
    }

    /** 인증 메일의 링크를 열고(GET, W4a) 구독 확인 버튼을 누른다(POST, W4). 확인 응답을 돌려준다. */
    MvcResult openAndConfirm(String token) throws Exception {
        MvcResult opened =
                mvc.perform(get("/subscribe/verify").param("token", token)).andReturn();
        assertThat(opened.getResponse().getStatus()).as("인증 링크 열기").isEqualTo(200);
        return confirm(token);
    }

    MvcResult confirm(String token) throws Exception {
        return mvc.perform(post("/subscribe/verify").param("token", token)).andReturn();
    }

    /** 신청 → 링크 → 확인까지 마치고, 그 주소로 간 환영 메일 1통을 돌려준다. */
    SentMail subscribeAndReceiveWelcome(String email) throws Exception {
        MvcResult done = openAndConfirm(subscribeAndGetToken(email));
        assertThat(viewName(done)).as("W4 구독 완료 화면").isEqualTo("pages/verify-done");
        List<SentMail> welcome = welcomeMails(email);
        assertThat(welcome).as("%s가 받은 환영 메일", email).hasSize(1);
        return welcome.getFirst();
    }

    /** 이 주소로 보낸(성공한) 환영 메일. */
    List<SentMail> welcomeMails(String email) {
        return mailSender.sentTo(email).stream()
                .filter(m -> m.mail().subject().equals(WELCOME_SUBJECT))
                .toList();
    }

    /** 실패 포함 이 주소로 보내려고 한 환영 메일 수. */
    long welcomeAttempts(String email) {
        return mailSender.attempts().stream()
                .filter(m -> m.to().equals(email) && m.subject().equals(WELCOME_SUBJECT))
                .count();
    }

    /** 이 주소로 보낸 정기 메일(인증·환영 메일이 아닌 것). */
    List<SentMail> dailyMails(String email) {
        return mailSender.sentTo(email).stream()
                .filter(m -> !m.mail().subject().equals(WELCOME_SUBJECT)
                        && !m.mail().subject().equals(VERIFY_SUBJECT))
                .toList();
    }

    // ── 웹훅 ──────────────────────────────────────────────────

    /** 영구 반송({@code email.bounced}, {@code Permanent}) 본문. {@code data.to}는 그 메일의 받는 주소. */
    static String permanentBounce(SentMail sent) {
        return """
                {"type":"email.bounced","created_at":"2026-11-25T23:00:00.000Z","data":{"email_id":"%s",\
                "from":"hello@gitjoop.test","to":["%s"],"subject":"subject",\
                "bounce":{"message":"bounce","subType":"General","type":"Permanent"}}}""".formatted(sent.messageId(), sent.mail().to());
    }

    /** 새 이벤트 ID로 서명한 웹훅을 보낸다. 시각은 테스트 시계의 지금. */
    MvcResult webhook(String body) throws Exception {
        String eventId = "msg_" + UUID.randomUUID();
        String timestamp = Long.toString(clock.instant().getEpochSecond());
        return mvc.perform(post("/webhooks/resend")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body)
                        .header("svix-id", eventId)
                        .header("svix-timestamp", timestamp)
                        .header("svix-signature", sign(eventId, timestamp, body)))
                .andReturn();
    }

    /** Svix 방식 서명 {@code v1,<base64>} (01-backend-setup.md §5.2). */
    private static String sign(String eventId, String timestamp, String body) {
        String secret = TestGitjoopProperties.RESEND_WEBHOOK_SECRET_VALUE;
        byte[] key = Base64.getDecoder().decode(secret.substring("whsec_".length()));
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key, "HmacSHA256"));
            byte[] signature = mac.doFinal((eventId + "." + timestamp + "." + body).getBytes(StandardCharsets.UTF_8));
            return "v1," + Base64.getEncoder().encodeToString(signature);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    // ── DB ────────────────────────────────────────────────────

    /** 구독자 행. 없으면 {@code null}. */
    Map<String, Object> subscriber(String email) {
        List<Map<String, Object>> rows = jdbc.queryForList("select * from subscriber where email = ?", email);
        return rows.isEmpty() ? null : rows.getFirst();
    }

    /** 구독자의 {@code welcome_run_id}. 없으면 {@code null}. */
    Long welcomeRunId(String email) {
        Map<String, Object> row = subscriber(email);
        assertThat(row).as("구독자 %s", email).isNotNull();
        Object id = row.get("welcome_run_id");
        return id == null ? null : ((Number) id).longValue();
    }

    int deliveryCount() {
        return jdbc.queryForObject("select count(*) from delivery", Integer.class);
    }

    int deliveryCount(long runId, String email) {
        return jdbc.queryForObject(
                "select count(*) from delivery d join subscriber s on s.id = d.subscriber_id"
                        + " where d.run_id = ? and s.email = ?",
                Integer.class,
                runId,
                email);
    }

    static String viewName(MvcResult result) {
        return MvcHelpers.viewName(result);
    }
}
