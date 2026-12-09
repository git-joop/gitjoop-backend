package com.gitjoop.web.subscription;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.gitjoop.core.subscription.SubscriptionService;
import com.gitjoop.web.WebSliceTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.web.servlet.MockMvc;

/**
 * BE-021 수용 기준: 서비스가 메시지에 이메일이 든 예외를 던져도 구독 신청·수신 거부 로그에 주소가 없고
 * 예외 클래스 이름은 있다. 응답은 그대로다 (02-architecture.md §4.3).
 */
@WebSliceTest
@ExtendWith(OutputCaptureExtension.class)
class SubscriptionControllerLogTest {

    static final String EMAIL = "someone@example.com";

    /** PostgreSQL 유일 제약 오류처럼 메시지와 원인 메시지 모두에 주소가 든 예외. */
    static RuntimeException leakyException() {
        return new DataIntegrityViolationException(
                "could not execute statement; Key (email)=(" + EMAIL + ")",
                new IllegalStateException(
                        "ERROR: duplicate key value. Detail: Key (email)=(" + EMAIL + ") already exists."));
    }

    @Autowired
    MockMvc mvc;

    @Autowired
    SubscriptionService subscriptions;

    @Test
    void 구독_신청_예외_로그에_주소가_없고_클래스_이름_사슬이_있다(CapturedOutput output) throws Exception {
        given(subscriptions.subscribe(anyString(), anyBoolean())).willThrow(leakyException());

        mvc.perform(post("/subscribe").param("email", EMAIL).param("consent", "true"))
                .andExpect(status().isSeeOther())
                .andExpect(redirectedUrl("/subscribe/sent"));

        assertThat(output.getAll())
                .contains("DataIntegrityViolationException ← IllegalStateException")
                .doesNotContain(EMAIL)
                .doesNotContain("Key (email)");
    }

    @Test
    void 수신_거부_예외_로그에_주소가_없고_클래스_이름_사슬이_있다(CapturedOutput output) throws Exception {
        willThrow(leakyException()).given(subscriptions).unsubscribe(any());

        mvc.perform(post("/unsubscribe").param("token", "tok"))
                .andExpect(status().isSeeOther())
                .andExpect(redirectedUrl("/unsubscribe/done"));
        mvc.perform(post("/unsubscribe/one-click").param("token", "tok"))
                .andExpect(status().isOk())
                .andExpect(content().string(""));

        assertThat(output.getAll())
                .contains("DataIntegrityViolationException ← IllegalStateException")
                .doesNotContain(EMAIL)
                .doesNotContain("Key (email)");
    }
}
