package com.gitjoop.web.subscription;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.gitjoop.core.subscription.SubscribeResult;
import com.gitjoop.core.subscription.SubscriptionService;
import com.gitjoop.core.view.SubscribeError;
import com.gitjoop.core.view.SubscribeForm;
import com.gitjoop.core.view.archive.ArchiveQueryService;
import com.gitjoop.web.WebSliceTest;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** BE-052: 구독 폼이 오류 판정 값을 들고 있고, 폼을 쓰는 화면의 모델에 폼이 늘 있다 (06-code-rules.md FS-1). */
@WebSliceTest
class SubscribeFormFlagsTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    SubscriptionService subscriptions;

    @Autowired
    ArchiveQueryService archive;

    static Stream<Arguments> 오류_응답() {
        return Stream.of(
                Arguments.of("not-an-email", "true", true, Set.of(SubscribeError.INVALID_EMAIL), true, false),
                Arguments.of("me@example.com", null, false, Set.of(SubscribeError.CONSENT_REQUIRED), false, true),
                Arguments.of(
                        "bad",
                        null,
                        false,
                        Set.of(SubscribeError.INVALID_EMAIL, SubscribeError.CONSENT_REQUIRED),
                        true,
                        true));
    }

    @ParameterizedTest
    @MethodSource("오류_응답")
    void 오류_응답의_폼은_오류_종류대로_emailError와_consentError가_참(
            String email,
            String consent,
            boolean consented,
            Set<SubscribeError> errors,
            boolean emailError,
            boolean consentError)
            throws Exception {
        given(subscriptions.subscribe(email, consented)).willReturn(SubscribeResult.rejected(errors));
        MockHttpServletRequestBuilder request = post("/subscribe").param("email", email);
        if (consent != null) {
            request.param("consent", consent);
        }

        SubscribeForm form =
                form(mvc.perform(request).andExpect(status().isBadRequest()).andReturn());

        assertThat(form.errors()).isEqualTo(errors);
        assertThat(form.emailError()).isEqualTo(emailError);
        assertThat(form.consentError()).isEqualTo(consentError);
    }

    @Test
    void 구독_화면_모델의_폼은_null이_아니고_오류가_없다() throws Exception {
        SubscribeForm form =
                form(mvc.perform(get("/subscribe")).andExpect(status().isOk()).andReturn());

        assertThat(form.emailError()).isFalse();
        assertThat(form.consentError()).isFalse();
    }

    @Test
    void 첫_화면_모델의_폼은_공개된_날이_없어도_null이_아니다() throws Exception {
        given(archive.latestDigest()).willReturn(Optional.empty());

        SubscribeForm form = form(mvc.perform(get("/").accept(MediaType.TEXT_HTML))
                .andExpect(status().isOk())
                .andReturn());

        assertThat(form.consent()).isFalse();
        assertThat(form.errors()).isEmpty();
    }

    private static SubscribeForm form(MvcResult result) {
        Object form = result.getModelAndView().getModel().get("form");
        assertThat(form).isInstanceOf(SubscribeForm.class);
        return (SubscribeForm) form;
    }
}
