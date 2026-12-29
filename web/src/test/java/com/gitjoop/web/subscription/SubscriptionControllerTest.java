package com.gitjoop.web.subscription;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

import com.gitjoop.core.subscription.ActivationResult;
import com.gitjoop.core.subscription.SubscribeResult;
import com.gitjoop.core.subscription.SubscriptionService;
import com.gitjoop.core.subscription.VerificationCheck;
import com.gitjoop.core.view.PageMeta;
import com.gitjoop.core.view.SiteView;
import com.gitjoop.core.view.SubscribeError;
import com.gitjoop.core.view.SubscribeForm;
import com.gitjoop.core.view.ThemeView;
import com.gitjoop.web.WebSliceTest;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** BE-010 수용 기준: 구독·인증·수신 거부·원클릭 경로 (02-architecture.md §6.1·§6.2). */
@WebSliceTest
class SubscriptionControllerTest {

    static final String TOKEN = "tok-abc_123";

    @Autowired
    MockMvc mvc;
    /** {@link WebSliceTest}가 목 빈으로 둔다 (gitjoop-docs#59). 테스트마다 초기화된다. */
    @Autowired
    SubscriptionService subscriptions;

    // ── GET /subscribe (W2) ──────────────────────────────────────────

    @Test
    void 구독_페이지는_빈_폼과_구독하기_제목을_넘긴다() throws Exception {
        mvc.perform(get("/subscribe"))
                .andExpect(status().isOk())
                .andExpect(view().name("pages/subscribe"))
                .andExpect(model().attribute("form", SubscribeForm.blank()))
                .andExpect(model().attribute("meta", SUBSCRIBE_META))
                .andExpect(model().attributeExists("site", "theme"));
    }

    // ── POST /subscribe ──────────────────────────────────────────────

    static Stream<Arguments> 입력_오류() {
        return Stream.of(
                Arguments.of("not-an-email", "true", Set.of(SubscribeError.INVALID_EMAIL), true),
                Arguments.of("me@example.com", null, Set.of(SubscribeError.CONSENT_REQUIRED), false),
                Arguments.of(
                        "bad", null, Set.of(SubscribeError.INVALID_EMAIL, SubscribeError.CONSENT_REQUIRED), false));
    }

    @ParameterizedTest
    @MethodSource("입력_오류")
    void 형식_오류와_동의_없음은_400과_입력값을_유지한_구독_페이지(String email, String consent, Set<SubscribeError> errors, boolean consented)
            throws Exception {
        given(subscriptions.subscribe(email, consented)).willReturn(SubscribeResult.rejected(errors));

        MockHttpServletRequestBuilder request = post("/subscribe").param("email", email);
        if (consent != null) {
            request.param("consent", consent);
        }
        mvc.perform(request)
                .andExpect(status().isBadRequest())
                .andExpect(view().name("pages/subscribe"))
                .andExpect(model().attribute("form", new SubscribeForm(email, consented, errors)))
                .andExpect(model().attribute("errors", errors))
                .andExpect(model().attribute("meta", SUBSCRIBE_META));
    }

    @Test
    void 받아들인_신청은_303으로_신청_결과_안내로_보낸다() throws Exception {
        given(subscriptions.subscribe("me@example.com", true)).willReturn(SubscribeResult.accepted());

        mvc.perform(post("/subscribe").param("email", "me@example.com").param("consent", "true"))
                .andExpect(status().isSeeOther())
                .andExpect(redirectedUrl("/subscribe/sent"));
    }

    @Test
    void 신청_처리_중_예외가_나도_같은_303이다() throws Exception {
        given(subscriptions.subscribe(anyString(), anyBoolean())).willThrow(new IllegalStateException("db down"));

        mvc.perform(post("/subscribe").param("email", "me@example.com").param("consent", "true"))
                .andExpect(status().isSeeOther())
                .andExpect(redirectedUrl("/subscribe/sent"));
    }

    @Test
    void 브라우저_기본_체크박스_값_on도_동의로_본다() throws Exception {
        given(subscriptions.subscribe("me@example.com", true)).willReturn(SubscribeResult.accepted());

        mvc.perform(post("/subscribe").param("email", "me@example.com").param("consent", "on"))
                .andExpect(status().isSeeOther());
        verify(subscriptions).subscribe("me@example.com", true);
    }

    // ── GET /subscribe/sent (W3) ─────────────────────────────────────

    @Test
    void 신청_결과_안내() throws Exception {
        mvc.perform(get("/subscribe/sent"))
                .andExpect(status().isOk())
                .andExpect(view().name("pages/subscribe-sent"))
                .andExpect(model().attribute("meta", meta("메일함을 확인해 주세요")));
    }

    // ── /subscribe/verify (W4a, W4, W5) ──────────────────────────────

    @Test
    void 유효한_인증_링크를_열면_확인_화면이고_활성화하지_않는다() throws Exception {
        given(subscriptions.checkVerification(TOKEN)).willReturn(VerificationCheck.VALID);

        mvc.perform(get("/subscribe/verify").param("token", TOKEN))
                .andExpect(status().isOk())
                .andExpect(view().name("pages/verify"))
                .andExpect(model().attribute("token", TOKEN))
                .andExpect(model().attribute("meta", meta("구독을 확인해 주세요")));
        verify(subscriptions, never()).activate(any());
    }

    @Test
    void 만료되거나_모르는_인증_링크는_만료_화면() throws Exception {
        given(subscriptions.checkVerification(TOKEN)).willReturn(VerificationCheck.INVALID);

        mvc.perform(get("/subscribe/verify").param("token", TOKEN))
                .andExpect(status().isOk())
                .andExpect(view().name("pages/verify-expired"))
                .andExpect(model().attributeDoesNotExist("token"))
                .andExpect(model().attribute("meta", meta("링크가 만료됐어요")));
        verify(subscriptions, never()).activate(any());
    }

    @Test
    void 토큰_없이_인증_링크를_열면_만료_화면() throws Exception {
        mvc.perform(get("/subscribe/verify")).andExpect(status().isOk()).andExpect(view().name("pages/verify-expired"));
    }

    /** 이미 인증한 링크도 만료 전이면 서비스가 ACTIVATED를 돌려주므로 같은 흐름이다 (02-architecture.md §4.4). */
    @Test
    void 구독_확정에_성공하면_인증_완료_화면과_previewMode() throws Exception {
        given(subscriptions.activate(TOKEN)).willReturn(ActivationResult.ACTIVATED);

        mvc.perform(post("/subscribe/verify").param("token", TOKEN))
                .andExpect(status().isOk())
                .andExpect(view().name("pages/verify-done"))
                .andExpect(model().attribute("previewMode", true)) // 기본값: 미리보기 모드 켜짐
                .andExpect(model().attribute("meta", meta("구독이 완료됐어요")));
    }

    @Test
    void 구독_확정이_만료_무효면_만료_화면() throws Exception {
        given(subscriptions.activate(TOKEN)).willReturn(ActivationResult.INVALID);

        mvc.perform(post("/subscribe/verify").param("token", TOKEN))
                .andExpect(status().isOk())
                .andExpect(view().name("pages/verify-expired"))
                .andExpect(model().attributeDoesNotExist("previewMode"))
                .andExpect(model().attribute("meta", meta("링크가 만료됐어요")));
    }

    // ── /unsubscribe (W6, W7) ────────────────────────────────────────

    @Test
    void 구독자가_있는_수신_거부_링크는_확인_화면이고_삭제하지_않는다() throws Exception {
        given(subscriptions.hasSubscriberFor(TOKEN)).willReturn(true);

        mvc.perform(get("/unsubscribe").param("token", TOKEN))
                .andExpect(status().isOk())
                .andExpect(view().name("pages/unsubscribe"))
                .andExpect(model().attribute("token", TOKEN))
                .andExpect(model().attribute("meta", meta("메일을 그만 받으시겠어요?")));
        verify(subscriptions, never()).unsubscribe(any());
    }

    @Test
    void 모르는_수신_거부_링크는_완료_화면이고_삭제하지_않는다() throws Exception {
        given(subscriptions.hasSubscriberFor(TOKEN)).willReturn(false);

        mvc.perform(get("/unsubscribe").param("token", TOKEN))
                .andExpect(status().isOk())
                .andExpect(view().name("pages/unsubscribe-done"))
                .andExpect(model().attributeDoesNotExist("token"))
                .andExpect(model().attribute("meta", meta("수신 거부가 완료됐어요")));
        verify(subscriptions, never()).unsubscribe(any());
    }

    @Test
    void 수신_거부_POST는_303으로_완료_화면에_보낸다() throws Exception {
        mvc.perform(post("/unsubscribe").param("token", TOKEN))
                .andExpect(status().isSeeOther())
                .andExpect(redirectedUrl("/unsubscribe/done"));
        verify(subscriptions).unsubscribe(TOKEN);
    }

    @Test
    void 수신_거부_POST는_토큰이_없거나_예외가_나도_303이다() throws Exception {
        willThrow(new IllegalStateException("db down")).given(subscriptions).unsubscribe(any());

        mvc.perform(post("/unsubscribe"))
                .andExpect(status().isSeeOther())
                .andExpect(redirectedUrl("/unsubscribe/done"));
        mvc.perform(post("/unsubscribe").param("token", TOKEN))
                .andExpect(status().isSeeOther())
                .andExpect(redirectedUrl("/unsubscribe/done"));
    }

    @Test
    void 수신_거부_완료() throws Exception {
        mvc.perform(get("/unsubscribe/done"))
                .andExpect(status().isOk())
                .andExpect(view().name("pages/unsubscribe-done"))
                .andExpect(model().attribute("meta", meta("수신 거부가 완료됐어요")));
    }

    // ── POST /unsubscribe/one-click ──────────────────────────────────

    @Test
    void 원클릭은_200_본문_없음이고_있는_토큰이면_삭제한다() throws Exception {
        MvcResult result = mvc.perform(post("/unsubscribe/one-click")
                        .queryParam("token", TOKEN)
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .content("List-Unsubscribe=One-Click"))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(result.getResponse().getContentAsByteArray()).isEmpty();
        verify(subscriptions).unsubscribe(TOKEN);
    }

    @Test
    void 원클릭은_토큰이_없거나_예외가_나도_200_본문_없음() throws Exception {
        willThrow(new IllegalStateException("db down")).given(subscriptions).unsubscribe(any());

        mvc.perform(post("/unsubscribe/one-click"))
                .andExpect(status().isOk())
                .andExpect(content().string(""));
        mvc.perform(post("/unsubscribe/one-click").queryParam("token", "unknown"))
                .andExpect(status().isOk())
                .andExpect(content().string(""));
    }

    // ── meta: W3~W7 noindex ──────────────────────────────────────────

    @Test
    void W3부터_W7까지_meta_noindex는_true이고_W2는_false() throws Exception {
        given(subscriptions.checkVerification(TOKEN)).willReturn(VerificationCheck.VALID);
        given(subscriptions.activate(TOKEN)).willReturn(ActivationResult.ACTIVATED);
        given(subscriptions.hasSubscriberFor(TOKEN)).willReturn(true);

        assertThat(metaOf(get("/subscribe")).noindex()).isFalse(); // W2
        assertThat(metaOf(get("/subscribe/sent")).noindex()).isTrue(); // W3
        assertThat(metaOf(get("/subscribe/verify").param("token", TOKEN)).noindex())
                .isTrue(); // W4a
        assertThat(metaOf(post("/subscribe/verify").param("token", TOKEN)).noindex())
                .isTrue(); // W4
        assertThat(metaOf(get("/subscribe/verify").param("token", "x")).noindex())
                .isTrue(); // W5
        assertThat(metaOf(get("/unsubscribe").param("token", TOKEN)).noindex()).isTrue(); // W6
        assertThat(metaOf(get("/unsubscribe/done")).noindex()).isTrue(); // W7
    }

    @Test
    void 구독_화면은_공통_모델_속성_site와_theme를_받는다() throws Exception {
        MvcResult result = mvc.perform(get("/unsubscribe/done")).andReturn();
        assertThat(result.getModelAndView().getModel().get("site")).isInstanceOf(SiteView.class);
        assertThat(result.getModelAndView().getModel().get("theme")).isInstanceOf(ThemeView.class);
    }

    private PageMeta metaOf(MockHttpServletRequestBuilder request) throws Exception {
        return (PageMeta)
                mvc.perform(request).andReturn().getModelAndView().getModel().get("meta");
    }

    static final PageMeta SUBSCRIBE_META = new PageMeta(
            "구독하기 · 깃줍",
            "구독하기",
            "이메일 주소만 적으면 매일 아침 8시에 새로운 저장소를 한국어로 주워다 드려요. 무료예요.",
            false,
            "https://gitjoop.test/subscribe");

    private static PageMeta meta(String screenTitle) {
        return new PageMeta(
                screenTitle + " · 깃줍",
                screenTitle,
                "GitHub 탑10에 새로 올라온 저장소가 뭘 하는 건지, 왜 뜨는지 한국어로 풀어 매일 아침 8시에 메일로 보내 드려요.",
                true,
                null);
    }

    /** 미리보기 모드를 끄면 인증 완료 화면의 previewMode도 false다. */
    @Nested
    @TestPropertySource(properties = "gitjoop.mail.preview-mode=false")
    class 미리보기_모드_꺼짐 {

        @Test
        void 구독_확정_성공_시_previewMode는_false() throws Exception {
            given(subscriptions.activate(TOKEN)).willReturn(ActivationResult.ACTIVATED);

            mvc.perform(post("/subscribe/verify").param("token", TOKEN))
                    .andExpect(status().isOk())
                    .andExpect(view().name("pages/verify-done"))
                    .andExpect(model().attribute("previewMode", false));
        }
    }
}
