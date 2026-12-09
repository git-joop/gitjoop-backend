package com.gitjoop.acceptance.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import com.gitjoop.acceptance.support.FakeLlmClient.Behavior;
import com.gitjoop.acceptance.support.RecordingMailSender.SentMail;
import com.gitjoop.batch.analyze.LlmResponse.StopReason;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MvcResult;

/**
 * TE-012: F-038 레포 하나 다시 분석, F-039 미리보기 메일 다시 보내기.
 * 지난 날 하나를 관리 페이지로 실행해 발송까지 끝낸 뒤(2위 레포는 AI 거절로 짧은 소개) 그날을 다룬다.
 */
class AdminReanalyzeAcceptanceTest extends AdminAcceptanceSupport {

    private static final LocalDate DAY = LocalDate.of(2026, 11, 24);
    private static final String NEW_HOOK = "다시 분석해서 새로 나온 hook";
    private static final String REANALYZE_URL = "/admin/runs/" + DAY + "/repos/owner2/repo2/reanalyze";

    /** 발송까지 끝난 날. 2위 레포는 AI 거절(REFUSAL)로 짧은 소개(AI_FAILED). 구독자 1명(미리보기 모드라 받지 않음). */
    private void sentDayWithShortRepo() throws Exception {
        givenNormalDay();
        data.activeSubscriber("alice@example.com");
        llm.forPrompt(promptKey(repoOf(2)), Behavior.stop(StopReason.REFUSAL));
        runBatch(DAY);
        assertThat(status(DAY)).isEqualTo("SENT");
        assertThat(jdbc.queryForObject(
                        "select i.short_reason from introduction i join repository p on p.id = i.repo_id"
                                + " where p.full_name = ?",
                        String.class,
                        repoOf(2)))
                .isEqualTo("AI_FAILED");
        llm.reset();
    }

    private String archive() throws Exception {
        MvcResult result = mvc.perform(get("/archive/" + DAY).header(HttpHeaders.HOST, "localhost"))
                .andReturn();
        assertThat(result.getResponse().getStatus()).isEqualTo(200);
        return result.getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    // ── F-038 ────────────────────────────────────────────────

    @Test
    @DisplayName("F-038: 짧은 소개 레포를 다시 분석하면 W9(/archive/{date})에 새 hook이 나오고, 이미 보낸 메일은 그대로다")
    void reanalyzeUpdatesArchiveNotSentMail() throws Exception {
        sentDayWithShortRepo();
        List<SentMail> sentBefore = mailSender.sent();
        assertThat(sentBefore).isNotEmpty();
        assertThat(archive()).doesNotContain(NEW_HOOK);
        llm.forPrompt(promptKey(repoOf(2)), Behavior.success(analysis(NEW_HOOK)));

        Page page = adminPost(REANALYZE_URL);

        assertThat(page.status()).isEqualTo(303);
        assertThat(page.location()).isEqualTo("/admin/runs/" + DAY + "?notice=REANALYZED#owner2--repo2");
        assertThat(follow(page).html()).contains("다시 분석했어요");
        assertThat(llm.requests())
                .singleElement()
                .satisfies(r -> assertThat(r.userPrompt()).contains(promptKey(repoOf(2))));
        assertThat(archive()).as("웹 아카이브에 반영").contains(NEW_HOOK);
        assertThat(mailSender.sent())
                .as("이미 보낸 메일(가짜 MailSender 기록)은 그대로, 새 메일도 없음")
                .isEqualTo(sentBefore);
        assertThat(sentBefore).allSatisfy(m -> assertThat(m.mail().html()).doesNotContain(NEW_HOOK));
    }

    @Test
    @DisplayName("F-038: 그날 비용이 한도를 넘었으면 \"비용이 한도를 넘어\" 안내이고 AI 호출이 0번이다")
    void reanalyzeOverCostLimit() throws Exception {
        sentDayWithShortRepo();
        // 하루 비용 한도는 기본값 $5. 그날 1위 소개 행의 비용을 한도보다 크게 만든다
        jdbc.update(
                "update introduction set cost_usd = 6 where rank = 1 and run_id ="
                        + " (select id from daily_run where run_date = ?)",
                DAY);
        llm.forPrompt(promptKey(repoOf(2)), Behavior.success(analysis(NEW_HOOK)));

        Page page = adminPost(REANALYZE_URL);

        assertThat(page.location()).isEqualTo("/admin/runs/" + DAY + "?notice=REANALYZE_COST_LIMIT#owner2--repo2");
        assertThat(follow(page).html()).contains("비용이 한도를 넘어");
        assertThat(llm.requests()).as("AI 호출 0번").isEmpty();
        assertThat(archive()).doesNotContain(NEW_HOOK);
    }

    // ── F-039 ────────────────────────────────────────────────

    @Test
    @DisplayName("F-039: 미리보기 메일 다시 보내기는 운영자 주소로만 1통 가고 구독자 0통이다")
    void resendPreviewToOperatorOnly() throws Exception {
        sentDayWithShortRepo();
        long deliveries = count("select count(*) from delivery");
        mailSender.reset();

        Page page = adminPost("/admin/runs/" + DAY + "/preview-mail");

        assertThat(page.status()).isEqualTo(303);
        assertThat(page.location()).isEqualTo("/admin/runs/" + DAY + "?notice=PREVIEW_SENT");
        assertThat(follow(page).html()).contains("운영자 주소로 미리보기 메일을 보냈어요");
        assertThat(mailSender.sent()).singleElement().satisfies(m -> {
            assertThat(m.mail().to()).isEqualTo(OPERATOR);
            assertThat(m.mail().subject()).startsWith(SITE_SUBJECT_PREFIX);
        });
        assertThat(mailSender.sentTo("alice@example.com")).as("구독자 0통").isEmpty();
        assertThat(count("select count(*) from delivery")).as("발송 행을 만들지 않음").isEqualTo(deliveries);
    }
}
