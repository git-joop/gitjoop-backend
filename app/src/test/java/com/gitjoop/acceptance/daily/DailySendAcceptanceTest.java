package com.gitjoop.acceptance.daily;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.acceptance.support.FakeLlmClient.Behavior;
import com.gitjoop.acceptance.support.RecordingMailSender.SentMail;
import com.gitjoop.acceptance.support.TrendingFixtures;
import com.gitjoop.batch.collect.TrendingItem;
import com.gitjoop.batch.schedule.DailyBatchRunner;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * TE-006: 하루 배치 전체(05:00 수집 → 08:00 발송)와 정기 메일 발송.
 * F-014 Trending 수집, F-006 정기 메일 발송, F-031 메일 제목과 미리보기 문구, F-017 폐기(첫 성공 수집한 날도 발송, gitjoop-docs#41).
 */
class DailySendAcceptanceTest extends DailyAcceptanceTest {

    private static final LocalTime FIVE = LocalTime.of(5, 0);
    private static final LocalTime EIGHT = LocalTime.of(8, 0);

    // ── F-014 ────────────────────────────────────────────────

    @Test
    @DisplayName("F-014: 05:00 전에는 수집하지 않고, 05:00에 Trending 전체 목록을 1번 수집해 순위·이름·설명·언어·스타 수를 저장한다")
    void collectsWholeTrendingListAtFive() {
        givenNormalDay();

        tickAt(LocalTime.of(4, 59, 50));
        assertThat(trending.calls()).isZero();
        assertThat(count("select count(*) from daily_run")).isZero();

        tickAt(FIVE);

        assertThat(trending.calls()).isEqualTo(1);
        Map<String, Object> snapshot = jdbc.queryForMap("""
                select s.success, s.entry_count from trending_snapshot s
                join daily_run d on d.id = s.run_id where d.run_date = ? and s.period = 'DAILY'""", today());
        assertThat(snapshot).containsEntry("success", true).containsEntry("entry_count", TrendingFixtures.NORMAL_SIZE);
        List<Map<String, Object>> entries = jdbc.queryForList("""
                select e.rank, r.full_name, e.description, e.language, e.total_stars, e.today_stars
                from trending_entry e join repository r on r.id = e.repo_id
                join trending_snapshot s on s.id = e.snapshot_id where s.period = 'DAILY' order by e.rank""");
        assertThat(entries).hasSize(TrendingFixtures.NORMAL_SIZE);
        var first = TrendingFixtures.item(1);
        assertThat(entries.getFirst())
                .containsEntry("rank", 1)
                .containsEntry("full_name", first.fullName())
                .containsEntry("description", first.description())
                .containsEntry("language", first.language())
                .containsEntry("total_stars", first.totalStars())
                .containsEntry("today_stars", first.todayStars());
        assertThat(entries.getLast()).containsEntry("rank", 25);

        // 같은 날 tick을 더 불러도 다시 수집하지 않는다
        tickAt(LocalTime.of(5, 1));
        tickAt(LocalTime.of(6, 0));
        assertThat(trending.calls()).isEqualTo(1);
    }

    // ── F-053 ────────────────────────────────────────────────

    @Test
    @DisplayName("F-053: 05:00 수집이 끝나면 daily와 주간 목록이 성공 행 1개씩 저장되고, 주간 항목의 스타는 이번 주 받은 스타다")
    void savesWeeklyListAfterDaily() {
        givenNormalDay();
        trending.respondWeeklyWith(List.of(
                TrendingFixtures.item(1, "weekly/a"),
                TrendingFixtures.item(2, "weekly/b"),
                TrendingFixtures.item(3, "weekly/c"),
                TrendingFixtures.item(4, "weekly/d"),
                TrendingFixtures.item(5, "weekly/e"),
                TrendingFixtures.item(6, "weekly/f"),
                TrendingFixtures.item(7, "weekly/g"),
                TrendingFixtures.item(8, "weekly/h"),
                TrendingFixtures.item(9, "weekly/i"),
                new TrendingItem(10, "weekly/j", "설명", "Go", 50_000, 7_777)));

        tickAt(FIVE);

        assertThat(jdbc.queryForList(
                        "select period from trending_snapshot where success order by period", String.class))
                .containsExactly("DAILY", "WEEKLY");
        assertThat(jdbc.queryForObject("""
                select e.today_stars from trending_entry e join trending_snapshot s on s.id = e.snapshot_id
                where s.period = 'WEEKLY' and e.rank = 10""", Integer.class)).isEqualTo(7_777);
        assertThat(trending.weeklyCalls()).isEqualTo(1);
    }

    @Test
    @DisplayName("F-053: 주간 목록 수집이 실패해도 그날 발송까지 가고 운영자 알림이 없으며 실패 이유가 남는다")
    void weeklyFailureDoesNotAffectTheDay() {
        givenNormalDay();
        data.activeSubscriber("alice@example.com");

        runWholeDay(runner(false), today());

        assertThat(status(today())).isEqualTo("SENT");
        assertThat(dailyMailsTo("alice@example.com")).hasSize(1);
        assertThat(operatorAlerts.sent()).isEmpty();
        assertThat(jdbc.queryForObject(
                        "select failure_reason from trending_snapshot where period = 'WEEKLY' and not success",
                        String.class))
                .contains("네트워크 오류");
    }

    // ── F-006 ────────────────────────────────────────────────

    @Test
    @DisplayName("F-006: 미리보기를 끈 날 08:00에 활성 구독자마다 1통 발송을 시작하고, 08:00 전에는 보내지 않으며, 인증 대기 구독자에게는 보내지 않는다")
    void sendsOneMailPerActiveSubscriberAtEight() {
        givenNormalDay();
        data.activeSubscriber("alice@example.com");
        data.activeSubscriber("bob@example.com");
        data.pendingSubscriber("pending@example.com", "pending-hash", Duration.ofHours(24));
        DailyBatchRunner app = runner(false);

        tickAt(app, FIVE);
        tickAt(app, LocalTime.of(7, 59, 50));
        assertThat(status(today())).isEqualTo("READY");
        assertThat(dailyMails()).isEmpty();

        tickAt(app, EIGHT);

        assertThat(status(today())).isEqualTo("SENT");
        assertThat(dailyMailsTo("alice@example.com")).hasSize(1);
        assertThat(dailyMailsTo("bob@example.com")).hasSize(1);
        assertThat(dailyMailsTo(OPERATOR)).isEmpty();
        assertThat(dailyMailsTo("pending@example.com")).isEmpty();
        assertThat(dailyMails()).hasSize(2);
        assertThat(count("select count(*) from delivery")).isEqualTo(2);
        assertThat(count("""
                select count(*) from delivery d join subscriber s on s.id = d.subscriber_id
                where s.email = 'pending@example.com'""")).isZero();
        Map<String, Object> run = runRow(today());
        assertThat(run.get("ready_at")).isNotNull();
        assertThat(run.get("send_started_at")).isNotNull();
        assertThat(run.get("sent_at")).isNotNull();
        assertThat(run).containsEntry("send_interrupted", false);
        assertThat(sentAlerts()).isEmpty();
    }

    @Test
    @DisplayName("F-006: 같은 날 배치를 두 번 돌려도(tick 반복·관리용 명령·재시작) 구독자당 메일은 1통이다")
    void runningTheSameDayTwiceSendsOnce() {
        givenNormalDay();
        data.activeSubscriber("alice@example.com");
        data.activeSubscriber("bob@example.com");
        DailyBatchRunner app = runner(false);

        runWholeDay(app, today());
        assertThat(dailyMails()).hasSize(2);

        // 두 번째 실행: 같은 날 tick 반복, 앱 재시작, 관리용 명령으로 그 날짜를 다시 돌림
        tickAt(app, LocalTime.of(8, 1));
        tickAt(app, LocalTime.of(8, 2));
        app.finishStuckSends();
        tickAt(app, LocalTime.of(8, 3));
        app.runDay(today());
        runWholeDay(app, today());

        assertThat(dailyMailsTo("alice@example.com")).hasSize(1);
        assertThat(dailyMailsTo("bob@example.com")).hasSize(1);
        assertThat(count("select count(*) from delivery")).isEqualTo(2);
        assertThat(trending.calls()).isEqualTo(1);
        assertThat(status(today())).isEqualTo("SENT");
        assertThat(sentAlerts()).isEmpty();
    }

    @Test
    @DisplayName("F-006: 날짜가 바뀌면 다음 날 메일은 따로 1통 간다 (날짜마다 1통)")
    void eachDayGetsItsOwnMail() {
        givenNormalDay();
        data.activeSubscriber("alice@example.com");
        DailyBatchRunner app = runner(false);
        LocalDate day1 = today();

        runWholeDay(app, day1);
        // 둘째 날은 첫날과 겹치지 않는 탑10(겹치면 계속 있는 레포만 남아 제목이 바뀜, BE-081)
        givenNormalDay(TrendingFixtures.items(TrendingFixtures.NORMAL_SIZE, "next"));
        runWholeDay(app, day1.plusDays(1));

        List<SentMail> mails = dailyMailsTo("alice@example.com");
        assertThat(mails)
                .extracting(m -> m.mail().subject())
                .containsExactly("[깃줍] 11/25 오늘 주운 저장소 10개", "[깃줍] 11/26 오늘 주운 저장소 10개");
    }

    // ── F-031 ────────────────────────────────────────────────

    @Test
    @DisplayName("F-031: 보낸 메일 제목은 `[깃줍] M/D 오늘 주운 레포 N개`이고, 미리보기 문구는 1위 레포의 hook이다")
    void subjectAndPreheaderWhenFirstIsFullIntro() {
        givenNormalDay();
        data.activeSubscriber("alice@example.com");

        runWholeDay(runner(false), today());

        SentMail mail = dailyMailsTo("alice@example.com").getFirst();
        int n = count(
                "select count(*) from introduction i join daily_run d on d.id = i.run_id where d.run_date = ?",
                today());
        assertThat(n).isEqualTo(10);
        assertThat(mail.mail().subject()).isEqualTo("[깃줍] 11/25 오늘 주운 저장소 " + n + "개");
        assertThat(mail.mail().subject()).matches("\\[깃줍] \\d{1,2}/\\d{1,2} 오늘 주운 저장소 \\d+개");
        assertThat(runRow(today()))
                .containsEntry("subject", mail.mail().subject())
                .containsEntry("preheader", FIRST_HOOK);
        assertThat(mail.mail().html()).contains(FIRST_HOOK);
    }

    @Test
    @DisplayName("F-031: 1위가 hook 없이(짧은 소개로) 소개되면 미리보기 문구는 `오늘의 새 레포: owner/name`이다")
    void preheaderFallsBackWhenFirstHasNoHook() {
        givenNormalDay();
        String first = TrendingFixtures.item(1).fullName();
        llm.forPrompt("- 이름: " + first + "\n", Behavior.failure()); // 이미 등록한 키를 실패로 바꾼다
        data.activeSubscriber("alice@example.com");

        runWholeDay(runner(false), today());

        SentMail mail = dailyMailsTo("alice@example.com").getFirst();
        assertThat(mail.mail().subject()).isEqualTo("[깃줍] 11/25 오늘 주운 저장소 10개");
        assertThat(runRow(today())).containsEntry("preheader", "오늘의 새 저장소: " + first);
        assertThat(mail.mail().html()).contains("오늘의 새 저장소: " + first);
    }

    @Test
    @DisplayName("F-031: 미리보기 메일(운영자)도 같은 제목 형식이다")
    void previewMailHasSameSubject() {
        givenNormalDay();

        runWholeDay(runner, today()); // 기본 설정: 미리보기 켜짐

        assertThat(dailyMails())
                .singleElement()
                .satisfies(m -> assertThat(m.mail().subject()).isEqualTo("[깃줍] 11/25 오늘 주운 저장소 10개"));
    }

    // ── F-017 폐기: 첫 성공 수집한 날 ──────────────────────────

    @Test
    @DisplayName("F-017 폐기(#41): 과거 수집이 하나도 없는 서비스 첫 성공 수집한 날에도 그날 메일이 발송된다")
    void firstSuccessfulDaySendsMail() {
        givenNormalDay();
        data.activeSubscriber("alice@example.com");
        assertThat(count("select count(*) from trending_snapshot where period = 'DAILY'"))
                .isZero();

        runWholeDay(runner(false), today());

        assertThat(status(today())).isEqualTo("SENT");
        assertThat(runRow(today()).get("previous_success_run_date")).isNull();
        assertThat(dailyMailsTo("alice@example.com"))
                .singleElement()
                .satisfies(m -> assertThat(m.mail().subject()).isEqualTo("[깃줍] 11/25 오늘 주운 저장소 10개"));
    }

    @Test
    @DisplayName("F-017 폐기(#41): 그전에 실패한 수집만 있었던 날도 첫 성공 수집한 날로 메일이 발송된다")
    void firstSuccessAfterOnlyFailuresSendsMail() {
        data.failedSnapshot(today().minusDays(2), "가짜 실패");
        data.failedSnapshot(today().minusDays(1), "가짜 실패");
        givenNormalDay();
        data.activeSubscriber("alice@example.com");

        runWholeDay(runner(false), today());

        assertThat(status(today())).isEqualTo("SENT");
        assertThat(runRow(today()).get("previous_success_run_date")).isNull();
        assertThat(dailyMailsTo("alice@example.com")).hasSize(1);
    }
}
