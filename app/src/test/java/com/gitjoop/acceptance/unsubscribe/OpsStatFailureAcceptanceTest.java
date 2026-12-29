package com.gitjoop.acceptance.unsubscribe;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.gitjoop.acceptance.support.MailLinks;
import com.gitjoop.acceptance.support.RecordingMailSender.SentMail;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** F-061 하루 운영 숫자(BE-149): 숫자를 쓰지 못해도 구독 확인, 수신 거부, 반송 웹훅의 응답과 결과가 쓸 때와 같다. */
@DisplayName("F-061 숫자를 세지 못해도 구독과 해지는 그대로 된다")
class OpsStatFailureAcceptanceTest extends UnsubscribeAcceptanceSupport {

    private static final LocalDate DAY = LocalDate.of(2026, 11, 25);

    @AfterEach
    void restore() {
        jdbc.execute("alter table daily_ops_stat drop constraint if exists test_ops_stat_fails");
    }

    @Test
    @DisplayName("F-061: 숫자 표에 쓰기가 실패해도 응답(상태, 이동 주소, 본문)이 전과 같고 행은 활성이 되거나 지워진다")
    void responsesAreTheSame() throws Exception {
        List<String> recorded = flow("ok");
        assertThat(jdbc.queryForMap("select * from daily_ops_stat"))
                .containsEntry("active_subscribers", 1)
                .containsEntry("new_subscribers", 1)
                .containsEntry("left_subscribers", 3);

        resetAll();
        jdbc.execute("alter table daily_ops_stat add constraint test_ops_stat_fails check (stat_date is null)");
        List<String> notRecorded = flow("ok");

        assertThat(notRecorded).isEqualTo(recorded);
        assertThat(jdbc.queryForObject("select count(*) from daily_ops_stat", Integer.class))
                .isZero();
    }

    private void resetAll() {
        jdbc.execute(
                "truncate table daily_ops_stat, daily_run, repository, subscriber, processed_webhook_event cascade");
        mailSender.reset();
    }

    /** 구독 확인 1명, 화면·원클릭 수신 거부 1명씩, 영구 반송 1명. 응답을 차례로 모은다. */
    private List<String> flow(String name) throws Exception {
        String page = name + "-page@example.com";
        String oneClick = name + "-click@example.com";
        String bounce = name + "-bounce@example.com";
        String joining = name + "-join@example.com";
        List.of(page, oneClick, bounce).forEach(data::activeSubscriber);
        sendDailyMail(DAY);

        List<String> responses = new ArrayList<>();
        responses.add(perform(post("/subscribe").param("email", joining).param("consent", "true")));
        Matcher verify = MailLinks.VERIFY_URL.matcher(
                mailSender.sentTo(joining).getFirst().mail().text());
        assertThat(verify.find()).isTrue();
        responses.add(perform(post("/subscribe/verify").param("token", verify.group(1))));
        responses.add(perform(post("/unsubscribe").param("token", unsubscribeTokenOf(onlyDailyMail(page)))));
        responses.add(perform(post("/unsubscribe/one-click").param("token", oneClickTokenOf(onlyDailyMail(oneClick)))));
        SentMail bounced = onlyDailyMail(bounce);
        responses.add(describe(webhook("msg_" + name, bounced(bounced, "Permanent"))));

        assertThat(subscriber(joining)).containsEntry("status", "ACTIVE");
        assertThat(subscriberCount()).as("확인한 1명만 남음").isEqualTo(1);
        return responses;
    }

    private String perform(MockHttpServletRequestBuilder request) throws Exception {
        return describe(mvc.perform(request).andReturn());
    }

    private static String describe(MvcResult result) throws Exception {
        return result.getResponse().getStatus() + " "
                + result.getResponse().getHeader("Location") + " "
                + result.getResponse().getContentAsString();
    }
}
