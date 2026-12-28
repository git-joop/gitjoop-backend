package com.gitjoop.acceptance.welcome;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.acceptance.support.FakeLlmClient.Behavior;
import com.gitjoop.acceptance.support.RecordingMailSender.SentMail;
import com.gitjoop.acceptance.support.TrendingFixtures;
import com.gitjoop.batch.collect.TrendingItem;
import com.gitjoop.batch.schedule.DailyBatchRunner;
import com.gitjoop.core.archive.ArchiveQueryService;
import com.gitjoop.core.config.GitjoopProperties;
import com.gitjoop.core.run.DailyRunStatus;
import com.gitjoop.mail.render.MailContentRenderer;
import com.gitjoop.mail.send.OutgoingMail;
import com.gitjoop.mail.send.WelcomeMailSender;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.stream.IntStream;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MvcResult;

/**
 * TE-015 환영 메일: 보냄·한 번만·빈 아카이브·미리보기 모드·실패 (F-042, F-007, DEC-32).
 * 규칙은 02-architecture.md §4.4 "환영 메일", 문구는 04-ui-design.md §4.4·§8.3.
 */
@DisplayName("F-042 환영 메일")
class WelcomeMailAcceptanceTest extends WelcomeAcceptanceSupport {

    /** 기본 시계(2026-11-25 수)의 그제·어제. */
    private static final LocalDate OLDER = LocalDate.of(2026, 11, 23);

    private static final LocalDate LATEST = LocalDate.of(2026, 11, 24);
    private static final LocalDate TODAY = LocalDate.of(2026, 11, 25);

    @Autowired
    private DailyBatchRunner runner;

    @Autowired
    private ArchiveQueryService archive;

    @Autowired
    private MailContentRenderer contents;

    @Autowired
    private GitjoopProperties properties;

    // ── 1. 보냄 ─────────────────────────────────────────────

    @Test
    @DisplayName("TE-015 ①보냄: 구독 확인 POST → 그 주소로 환영 메일 1통. 제목, 가장 최근 공개된 날의 탑10(1위 hook), 안내 문장의 날짜")
    void sendsWelcomeMailWithLatestPublicDigest() throws Exception {
        publishDay(OLDER, "older");
        long latest = publishDay(LATEST, "latest");
        day(TODAY, DailyRunStatus.READY, "draft"); // 공개되지 않은 날은 담지 않는다

        SentMail sent = subscribeAndReceiveWelcome(READER);

        OutgoingMail mail = sent.mail();
        assertThat(mail.to()).isEqualTo(READER);
        assertThat(mail.subject()).as("제목 (04 §8.3)").isEqualTo(WELCOME_SUBJECT);
        assertThat(mailSender.sentTo(READER)).as("그 주소로 간 메일은 인증 메일과 환영 메일뿐").hasSize(2);
        assertThat(welcomeRunId(READER)).as("담은 날 = 가장 최근 공개된 날").isEqualTo(latest);

        Document doc = Jsoup.parse(mail.html());
        assertThat(doc.text())
                .contains(THANKS, WITH_DIGEST, "아래는 11월 24일 (화) 메일이에요.", TOP10_TITLE)
                .doesNotContain(WITHOUT_DIGEST, FIRST_MAIL_LATER);
        assertThat(mail.text()).contains(THANKS, WITH_DIGEST, "아래는 11월 24일 (화) 메일이에요.");
        assertThat(preheader(doc)).isEqualTo("11월 24일 (화) 메일을 담았어요. 매일 아침 8시에 이런 메일이 와요.");

        assertThat(doc.text()).as("1위 hook").contains(hookOf("latest", 1));
        assertThat(mail.text()).as("텍스트 본문의 1위 hook").contains(hookOf("latest", 1));
        assertThat(githubLinks(doc))
                .as("가장 최근 공개된 날의 탑10이 순위대로")
                .containsExactlyElementsOf(IntStream.rangeClosed(1, 10)
                        .mapToObj(rank -> "https://github.com/" + repo("latest", rank))
                        .toList());
        for (String body : List.of(mail.html(), mail.text())) {
            assertThat(body).as("더 오래된 날·공개되지 않은 날의 레포는 담지 않는다").doesNotContain(repo("older", 1), repo("draft", 1));
        }
        assertThat(deliveryCount())
                .as("환영 메일은 delivery 행을 만들지 않는다 (02 §4.4 발송 기록)")
                .isZero();
    }

    // ── 2. 한 번만 ──────────────────────────────────────────

    @Test
    @DisplayName("TE-015 ②한 번만: 같은 링크로 다시 확정해도 환영 메일이 더 가지 않는다")
    void secondConfirmWithSameLinkSendsNothing() throws Exception {
        long latest = publishDay(LATEST, "latest");
        String token = subscribeAndGetToken(READER);
        assertThat(viewName(openAndConfirm(token))).isEqualTo("pages/verify-done");
        assertThat(welcomeMails(READER)).hasSize(1);

        MvcResult again = confirm(token);

        assertThat(viewName(again)).as("이미 인증한 링크도 완료 화면").isEqualTo("pages/verify-done");
        assertThat(welcomeAttempts(READER)).as("환영 메일을 보내려고 한 수").isEqualTo(1);
        assertThat(welcomeMails(READER)).hasSize(1);
        assertThat(welcomeRunId(READER)).as("담은 날은 그대로").isEqualTo(latest);
    }

    // ── 3. 빈 아카이브 ──────────────────────────────────────

    @Test
    @DisplayName("TE-015 ③빈 아카이브: 공개된 날이 없으면 탑10 없이 안내 문장만 보낸다")
    void withoutPublicDayHasNoTop10() throws Exception {
        day(TODAY, DailyRunStatus.READY, "draft"); // 준비만 된 날은 공개된 날이 아니다

        SentMail sent = subscribeAndReceiveWelcome(READER);

        assertNoDigest(sent.mail());
        assertThat(welcomeRunId(READER)).as("담은 날 없음").isNull();
        assertThat(deliveryCount()).isZero();
    }

    @Test
    @DisplayName("TE-015 ③빈 아카이브(gitjoop-docs#170): 가장 최근 공개된 날의 탑10이 비었으면 공개된 날이 없을 때와 똑같이 보내고, 담은 날은 그날로 남는다")
    void emptyTop10IsSentLikeNoPublicDay() throws Exception {
        publishDay(OLDER, "older");
        long empty = publishEmptyDay(LATEST, "empty");

        SentMail sent = subscribeAndReceiveWelcome(READER);

        assertNoDigest(sent.mail());
        assertThat(sent.mail().html() + sent.mail().text())
                .as("더 오래된 날로 바꿔 담지 않는다")
                .doesNotContain(repo("older", 1));
        assertThat(welcomeRunId(READER)).as("welcome_run_id는 바꾸지 않는다").isEqualTo(empty);
    }

    private static void assertNoDigest(OutgoingMail mail) {
        Document doc = Jsoup.parse(mail.html());
        assertThat(doc.text())
                .contains(THANKS, WITHOUT_DIGEST, FIRST_MAIL_LATER)
                .doesNotContain(WITH_DIGEST, "메일이에요", TOP10_TITLE, "hook");
        assertThat(mail.text())
                .contains(THANKS, WITHOUT_DIGEST, FIRST_MAIL_LATER)
                .doesNotContain(WITH_DIGEST, TOP10_TITLE, "hook");
        assertThat(preheader(doc)).isEqualTo(PREHEADER_WITHOUT_DIGEST);
        assertThat(githubLinks(doc)).as("탑10 레포 링크 없음").isEmpty();
        assertThat(doc.select("img[width=40]")).as("탑10 표정 없음").isEmpty();
    }

    // ── 4. 미리보기 모드 ────────────────────────────────────

    @Test
    @DisplayName("TE-015 ④미리보기 모드(F-007, DEC-32): 켜져 있어도 구독자 주소로 가고 준비 기간 문장이 있으며 운영자에게는 가지 않는다. 그 뒤 하루 배치는 운영자에게만 보낸다")
    void previewModeSendsWelcomeToSubscriberButDailyOnlyToOperator() throws Exception {
        assertThat(properties.mail().previewMode())
                .as("인수 테스트 설정은 미리보기 켜짐(기본값)")
                .isTrue();
        long latest = publishDay(LATEST, "latest");
        jdbc.update("update daily_run set preview = true where id = ?", latest); // 미리보기 기간에 공개된 날

        SentMail sent = subscribeAndReceiveWelcome(READER);

        assertThat(sent.mail().to()).isEqualTo(READER);
        assertThat(Jsoup.parse(sent.mail().html()).text()).contains(PREPARING);
        assertThat(sent.mail().text()).contains(PREPARING);
        assertThat(sent.mail().html() + sent.mail().text())
                .as("미리보기로 만든 날이어도 미리보기 띠는 없다 (04 §4.4)")
                .contains(hookOf("latest", 1))
                .doesNotContain("미리보기 메일이에요");
        assertThat(mailSender.sentTo(OPERATOR)).as("운영자 주소로는 환영 메일이 가지 않는다").isEmpty();

        givenNormalDay();
        runWholeDay(TODAY);

        assertThat(jdbc.queryForObject("select status from daily_run where run_date = ?", String.class, TODAY))
                .isEqualTo("SENT");
        assertThat(dailyMails(OPERATOR)).as("미리보기 날의 정기 메일은 운영자에게만").hasSize(1);
        assertThat(dailyMails(READER)).as("환영 메일을 받은 구독자도 미리보기 날에는 받지 않는다").isEmpty();
        assertThat(welcomeMails(READER)).as("하루 배치는 환영 메일을 다시 보내지 않는다").hasSize(1);
        assertThat(jdbc.queryForObject(
                        "select count(*) from delivery where recipient_kind = 'SUBSCRIBER'", Integer.class))
                .isZero();
    }

    @Test
    @DisplayName("TE-015 ④미리보기 모드 대조: 미리보기가 꺼진 설정의 환영 메일에는 준비 기간 문장이 없다")
    void previewOffHasNoPreparingSentence() {
        publishDay(LATEST, "latest");
        WelcomeMailSender previewOff = new WelcomeMailSender(archive, contents, mailSender, withPreview(false));

        previewOff.sendWelcomeMail(READER, "unsubscribe-token", LATEST);

        OutgoingMail mail = welcomeMails(READER).getFirst().mail();
        assertThat(Jsoup.parse(mail.html()).text())
                .contains("아래는 11월 24일 (화) 메일이에요.")
                .doesNotContain(PREPARING);
        assertThat(mail.text()).doesNotContain(PREPARING);
    }

    // ── 7. 실패 ────────────────────────────────────────────

    @Test
    @DisplayName("TE-015 ⑦실패: 메일 발송기가 예외를 던져도 W4 완료 화면이고 구독은 활성이며 다시 보내지 않는다")
    void sendFailureKeepsSubscriptionAndDoesNotRetry() throws Exception {
        long latest = publishDay(LATEST, "latest");
        String token = subscribeAndGetToken(READER);
        mailSender.failFor(READER);

        MvcResult done = openAndConfirm(token);

        assertThat(done.getResponse().getStatus()).isEqualTo(200);
        assertThat(viewName(done)).as("W4 구독 완료 화면").isEqualTo("pages/verify-done");
        assertThat(subscriber(READER)).containsEntry("status", "ACTIVE");
        assertThat(welcomeAttempts(READER)).as("보내려고 한 환영 메일").isEqualTo(1);
        assertThat(welcomeMails(READER)).isEmpty();
        assertThat(welcomeRunId(READER)).as("welcome_run_id는 그대로").isEqualTo(latest);

        assertThat(viewName(confirm(token))).isEqualTo("pages/verify-done");
        assertThat(welcomeAttempts(READER)).as("같은 링크로 다시 확정해도 다시 보내지 않는다").isEqualTo(1);
        assertThat(deliveryCount()).isZero();
    }

    // ── 도우미 ────────────────────────────────────────────

    private static String preheader(Document doc) {
        Element hidden = doc.selectFirst("body > div[style^=display:none]");
        assertThat(hidden).as("숨은 미리보기 문구").isNotNull();
        return hidden.text();
    }

    /** HTML 본문의 GitHub 레포 링크 (나온 순서). */
    private static List<String> githubLinks(Document doc) {
        return doc.select("a[href^=https://github.com/]").eachAttr("href");
    }

    /** 정상 하루(TE-006과 같음): Trending 25개, 탑10 GitHub 응답, 스키마에 맞는 AI 응답. */
    private void givenNormalDay() {
        List<TrendingItem> items = TrendingFixtures.normal();
        trending.respondWith(items);
        items.stream().filter(i -> i.rank() <= 10).forEach(i -> github.givenRepo(i.fullName()));
        llm.defaultBehavior(Behavior.success("""
                {"hook":"오늘의 hook","oneLiner":"한 줄 소개","easyExplanation":"쉬운 설명","reason":"지금 뜨는 이유",\
                "detail":{"overview":["자세한 설명"],"sections":[{"title":"이렇게 써요","blocks":[{"type":"paragraph","text":"명령 하나로 시작해요"}]}],"extras":[],"recentChanges":[],"who":[],"notes":[]}}"""));
    }

    /** 05:00 → 08:00 → 08:05로 하루를 돈다 (앱의 runner, 미리보기 켜짐). */
    private void runWholeDay(LocalDate date) {
        for (LocalTime time : List.of(LocalTime.of(5, 0), LocalTime.of(8, 0), LocalTime.of(8, 5))) {
            clock.set(date, time);
            runner.tick();
        }
    }

    private GitjoopProperties withPreview(boolean previewMode) {
        GitjoopProperties p = properties;
        return new GitjoopProperties(
                p.publicBaseUrl(),
                p.site(),
                new GitjoopProperties.Mail(
                        previewMode, p.mail().operatorAddress(), p.mail().fromAddress()),
                p.schedule(),
                p.llm(),
                p.subscription(),
                p.bounce(),
                p.theme(),
                p.secrets(),
                p.describe(),
                p.analyze(),
                p.send(),
                p.repoInfo());
    }
}
