package com.gitjoop.web.webhook;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.gitjoop.mail.bounce.BounceService;
import com.gitjoop.mail.bounce.InvalidWebhookPayloadException;
import com.gitjoop.mail.bounce.ResendWebhookVerifier;
import com.gitjoop.mail.bounce.WebhookResult;
import com.gitjoop.web.WebSliceTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * {@code POST /webhooks/resend}: 서명 실패 401(처리 안 함), 서명이 맞으면 200 (02-architecture.md §6.2).
 * 서명 계산과 분류 처리는 mail 모듈 테스트(ResendWebhookVerifierTest, BounceServiceTest)가 확인한다.
 */
@WebSliceTest
class ResendWebhookControllerTest {

    static final String BODY = "{\"type\":\"email.bounced\",\"data\":{\"email_id\":\"e-1\"}}";

    @Autowired
    MockMvc mvc;

    @Autowired
    ResendWebhookVerifier verifier;

    @Autowired
    BounceService bounces;

    private static MockHttpServletRequestBuilder webhook(String id) {
        return post("/webhooks/resend")
                .header("svix-id", id)
                .header("svix-timestamp", "1764460800")
                .header("svix-signature", "v1,sig")
                .contentType(MediaType.APPLICATION_JSON)
                .content(BODY);
    }

    @Test
    void 서명이_틀리면_401이고_아무것도_처리하지_않는다() throws Exception {
        given(verifier.verify("msg_1", "1764460800", "v1,sig", BODY)).willReturn(false);
        given(verifier.enabled()).willReturn(true);

        mvc.perform(webhook("msg_1"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().string(""));

        verify(bounces, never()).handle(anyString(), anyString());
    }

    @Test
    void 서명_헤더가_없으면_401이다() throws Exception {
        mvc.perform(post("/webhooks/resend")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(BODY))
                .andExpect(status().isUnauthorized());

        verify(verifier, never()).verify(any(), any(), any(), any());
        verify(bounces, never()).handle(anyString(), anyString());
    }

    @ParameterizedTest
    @EnumSource(WebhookResult.class)
    void 서명이_맞으면_처리_결과와_상관없이_200이다(WebhookResult result) throws Exception {
        given(verifier.verify("msg_1", "1764460800", "v1,sig", BODY)).willReturn(true);
        given(bounces.handle("msg_1", BODY)).willReturn(result);

        mvc.perform(webhook("msg_1"))
                .andExpect(status().isOk())
                .andExpect(content().string(""));

        verify(bounces).handle("msg_1", BODY);
    }

    @Test
    void 서명은_맞지만_본문을_읽을_수_없으면_400이다() throws Exception {
        given(verifier.verify(anyString(), anyString(), anyString(), anyString()))
                .willReturn(true);
        given(bounces.handle(anyString(), any())).willThrow(new InvalidWebhookPayloadException("x", null));

        mvc.perform(webhook("msg_1")).andExpect(status().isBadRequest());
    }

    @Test
    void 이벤트_ID가_저장할_수_있는_길이를_넘으면_400이고_처리하지_않는다() throws Exception {
        String longId = "m".repeat(ResendWebhookController.MAX_EVENT_ID_LENGTH + 1);
        given(verifier.verify(anyString(), anyString(), anyString(), anyString()))
                .willReturn(true);

        mvc.perform(webhook(longId)).andExpect(status().isBadRequest());

        verify(bounces, never()).handle(anyString(), anyString());
    }

    @Test
    void 이벤트_ID가_200자면_처리한다() throws Exception {
        String id = "m".repeat(200);
        given(verifier.verify(anyString(), anyString(), anyString(), anyString()))
                .willReturn(true);
        given(bounces.handle(id, BODY)).willReturn(WebhookResult.RECORDED);

        mvc.perform(webhook(id)).andExpect(status().isOk());

        verify(bounces).handle(id, BODY);
    }
}
