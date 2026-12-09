package com.gitjoop.web.webhook;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.gitjoop.mail.bounce.BounceService;
import com.gitjoop.mail.bounce.InvalidWebhookPayloadException;
import com.gitjoop.mail.bounce.ResendWebhookVerifier;
import com.gitjoop.web.WebSliceTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

/**
 * BE-021 수용 기준: 웹훅 처리 예외의 메시지에 이메일이 있어도 로그에는 클래스 이름 사슬만 남고, 응답(400)은 그대로다
 * (02-architecture.md §4.3).
 */
@WebSliceTest
@ExtendWith(OutputCaptureExtension.class)
class ResendWebhookControllerLogTest {

    static final String EMAIL = "someone@example.com";

    @Autowired
    MockMvc mvc;

    @Autowired
    ResendWebhookVerifier verifier;

    @Autowired
    BounceService bounces;

    @Test
    void 본문_오류_로그에_주소가_없고_클래스_이름_사슬이_있다(CapturedOutput output) throws Exception {
        given(verifier.verify(anyString(), anyString(), anyString(), anyString()))
                .willReturn(true);
        given(bounces.handle(anyString(), any()))
                .willThrow(new InvalidWebhookPayloadException(
                        "bad payload for " + EMAIL, new IllegalArgumentException("to: " + EMAIL)));

        mvc.perform(post("/webhooks/resend")
                        .header("svix-id", "msg_1")
                        .header("svix-timestamp", "1764460800")
                        .header("svix-signature", "v1,sig")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\":\"email.bounced\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(content().string(""));

        assertThat(output.getAll())
                .contains("InvalidWebhookPayloadException ← IllegalArgumentException")
                .doesNotContain(EMAIL);
    }
}
