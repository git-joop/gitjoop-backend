package com.gitjoop.acceptance.admin;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.acceptance.support.TrendingFixtures;
import com.gitjoop.core.view.admin.AdminSettingsView;
import java.time.LocalDate;
import java.time.LocalTime;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * TE-012: F-037 배치 실행 — 미리보기 모드(기본값)인 운영 앱. 미리보기 모드를 끈 앱은
 * {@link AdminBatchConfirmAcceptanceTest}.
 */
class AdminBatchAcceptanceTest extends AdminAcceptanceSupport {

    private static final LocalDate YESTERDAY = LocalDate.of(2026, 11, 24);
    private static final LocalDate TODAY = LocalDate.of(2026, 11, 25);

    @Test
    @DisplayName("F-037: 미리보기 모드에서 실행하면 운영자 1통·구독자 0통이고 확인 화면 없이 바로 실행된다")
    void previewModeRunSendsOperatorOnly() throws Exception {
        givenNormalDay();
        data.activeSubscriber("alice@example.com");
        data.activeSubscriber("bob@example.com");

        Page redirect = runBatch(YESTERDAY);

        assertThat(redirect.location()).isEqualTo("/admin/runs/" + YESTERDAY + "?notice=BATCH_STARTED");
        assertThat(status(YESTERDAY)).isEqualTo("SENT");
        assertThat(dailyMails())
                .singleElement()
                .satisfies(m -> assertThat(m.mail().to()).isEqualTo(OPERATOR));
        assertThat(dailyMailsTo("alice@example.com")).isEmpty();
        assertThat(dailyMailsTo("bob@example.com")).isEmpty();
        Page detail = follow(redirect);
        assertThat(detail.status()).isEqualTo(200);
        assertThat(detail.html()).contains("배치를 시작했어요");
    }

    @Test
    @DisplayName("F-037: 같은 날짜를 다시 실행하면 \"이미 발송했거나 발송 중인 날\" 안내이고 메일이 더 가지 않는다")
    void rerunSentDayIsRefused() throws Exception {
        givenNormalDay();
        data.activeSubscriber("alice@example.com");
        runBatch(YESTERDAY);
        assertThat(dailyMails()).hasSize(1);
        int trendingCalls = trending.calls();
        int llmCalls = llm.requests().size();

        Page again = runBatch(YESTERDAY);

        assertThat(again.location()).isEqualTo("/admin/runs/" + YESTERDAY + "?notice=BATCH_ALREADY_SENT");
        assertThat(follow(again).html()).contains("이미 발송했거나 발송 중인 날");
        assertThat(dailyMails()).as("메일이 더 가지 않는다").hasSize(1);
        assertThat(trending.calls()).as("수집을 다시 하지 않는다").isEqualTo(trendingCalls);
        assertThat(llm.requests()).hasSize(llmCalls);
        assertThat(status(YESTERDAY)).isEqualTo("SENT");
    }

    @Test
    @DisplayName("F-037: 수집이 실패한 날(COLLECT_FAILED)을 Trending을 정상으로 바꾼 뒤 다시 실행하면 발송 끝이 되고 메일이 간다")
    void rerunCollectFailedDay() throws Exception {
        givenNormalDay();
        trending.failWithNetworkError();

        runBatch(YESTERDAY);

        assertThat(status(YESTERDAY)).isEqualTo("COLLECT_FAILED");
        assertThat(dailyMails()).isEmpty();
        Page failed = adminGet("/admin/runs/" + YESTERDAY);
        assertThat(failed.html()).contains("수집 실패");

        trending.respondWith(TrendingFixtures.normal());
        Page again = runBatch(YESTERDAY);

        assertThat(again.location()).isEqualTo("/admin/runs/" + YESTERDAY + "?notice=BATCH_STARTED");
        assertThat(status(YESTERDAY)).isEqualTo("SENT");
        assertThat(follow(again).html()).contains("발송 끝");
        assertThat(dailyMails())
                .singleElement()
                .satisfies(m -> assertThat(m.mail().to()).isEqualTo(OPERATOR));
        assertThat(count("select count(*) from daily_run where run_date = ?", YESTERDAY))
                .isEqualTo(1);
    }

    @Test
    @DisplayName("F-037: 시계를 그날 07:50 이후로 두고 실행해도 소개에 DEADLINE_PASSED가 없다 (관리 실행은 07:50 마감 없음)")
    void noDeadlineForAdminRun() throws Exception {
        AdminSettingsView settings = adminGet("/admin/settings").model("settings", AdminSettingsView.class);
        assertThat(settings.deadlineEnabled())
                .as("이 앱은 07:50 마감 설정이 켜져 있다 (정기 배치는 마감을 본다)")
                .isTrue();
        givenNormalDay();
        clock.set(TODAY, LocalTime.of(9, 0));

        runBatch(TODAY);

        assertThat(status(TODAY)).isEqualTo("SENT");
        String intros = "select count(*) from introduction i join daily_run r on r.id = i.run_id where r.run_date = ?";
        assertThat(count(intros, TODAY)).isEqualTo(10);
        assertThat(count(intros + " and i.short_reason = 'DEADLINE_PASSED'", TODAY))
                .isZero();
        assertThat(count(intros + " and coalesce(i.final_volume, i.volume) = 'FULL'", TODAY))
                .isEqualTo(10);
        assertThat(adminGet("/admin/runs/" + TODAY).html()).doesNotContain(">마감<");
    }

    @Test
    @DisplayName("F-037: 오늘 이후 날짜는 실행하지 않고 안내가 나온다")
    void futureDateIsRefused() throws Exception {
        givenNormalDay();
        LocalDate tomorrow = TODAY.plusDays(1);

        Page page = runBatch(tomorrow);

        assertThat(page.location()).isEqualTo("/admin/runs/" + tomorrow + "?notice=BATCH_FUTURE_DATE");
        assertThat(runRows(tomorrow)).isZero();
        assertThat(trending.calls()).isZero();
    }
}
