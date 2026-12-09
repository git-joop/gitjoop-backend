package com.gitjoop.web.subscription;

import static com.gitjoop.web.subscription.SubscriptionPages.SUBSCRIBE;
import static com.gitjoop.web.subscription.SubscriptionPages.SUBSCRIBE_SENT;
import static com.gitjoop.web.subscription.SubscriptionPages.UNSUBSCRIBE;
import static com.gitjoop.web.subscription.SubscriptionPages.UNSUBSCRIBE_DONE;
import static com.gitjoop.web.subscription.SubscriptionPages.VERIFY;
import static com.gitjoop.web.subscription.SubscriptionPages.VERIFY_DONE;
import static com.gitjoop.web.subscription.SubscriptionPages.VERIFY_EXPIRED;

import com.gitjoop.core.config.GitjoopProperties;
import com.gitjoop.core.log.LogSafe;
import com.gitjoop.core.subscription.ActivationResult;
import com.gitjoop.core.subscription.SubscribeResult;
import com.gitjoop.core.subscription.SubscriptionService;
import com.gitjoop.core.subscription.VerificationCheck;
import com.gitjoop.core.view.SiteView;
import com.gitjoop.core.view.SubscribeForm;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.ModelAndView;
import org.springframework.web.servlet.view.RedirectView;

/**
 * 구독·인증·수신 거부·원클릭 화면 (02-architecture.md §6.2, F-001~F-004, F-008~F-010, F-027).
 * 로직은 {@link SubscriptionService}에 있고, 여기서는 결과에 맞는 화면과 모델만 고른다.
 *
 * <ul>
 *   <li>폼 POST 성공은 303 리다이렉트다. 구독 확정 POST만 결과 화면(W4·W5)을 바로 보여준다 (§6.1).</li>
 *   <li>구독 신청은 형식 오류·동의 없음만 400이고, 예기치 못한 예외까지 포함해 나머지는 모두 같은 303이다 (F-002).</li>
 *   <li>수신 거부 POST는 항상 303, 원클릭 POST는 항상 200·본문 없음이다 (F-008, F-009).</li>
 *   <li>로그에는 이메일·토큰을 쓰지 않는다. 예외는 메시지·스택 없이 클래스 이름 사슬({@link LogSafe#describe})만 남긴다
 *       (02-architecture.md §4.3).</li>
 * </ul>
 */
@Controller
class SubscriptionController {

    private static final Logger log = LoggerFactory.getLogger(SubscriptionController.class);

    private final SubscriptionService subscriptions;
    private final SubscriptionPages pages;
    private final boolean previewMode;

    SubscriptionController(SubscriptionService subscriptions, SiteView site, GitjoopProperties properties) {
        this.subscriptions = subscriptions;
        this.pages = new SubscriptionPages(site);
        this.previewMode = properties.mail().previewMode();
    }

    // ── 구독 신청 ────────────────────────────────────────────────────

    /** W2 구독 페이지. {@code errors}는 넣지 않는다 (gitjoop-docs#19). */
    @GetMapping("/subscribe")
    ModelAndView subscribePage() {
        return page(SUBSCRIBE).addObject("form", SubscribeForm.blank());
    }

    @PostMapping("/subscribe")
    ModelAndView subscribe(
            @RequestParam(name = "email", required = false) String email,
            @RequestParam(name = "consent", required = false) String consent) {
        boolean consented = isChecked(consent);
        SubscribeResult result;
        try {
            result = subscriptions.subscribe(email, consented);
        } catch (RuntimeException e) {
            // 신청 결과가 응답으로 드러나지 않게 같은 303으로 보낸다 (02-architecture.md §6.2).
            log.error("구독 신청 처리 중 예외. 같은 안내 화면으로 보냄: {}", LogSafe.describe(e));
            return redirect("/subscribe/sent");
        }
        if (result.isAccepted()) {
            return redirect("/subscribe/sent");
        }
        ModelAndView mav = page(SUBSCRIBE)
                .addObject("form", new SubscribeForm(email == null ? "" : email, consented, result.errors()))
                .addObject("errors", result.errors());
        mav.setStatus(HttpStatus.BAD_REQUEST);
        return mav;
    }

    /** W3 신청 결과 안내. */
    @GetMapping("/subscribe/sent")
    ModelAndView subscribeSent() {
        return page(SUBSCRIBE_SENT);
    }

    // ── 인증 ─────────────────────────────────────────────────────────

    /** W4a 구독 확인(유효) 또는 W5(만료·모름). 상태를 바꾸지 않는다 (F-003). */
    @GetMapping("/subscribe/verify")
    ModelAndView verifyPage(@RequestParam(name = "token", required = false) String token) {
        if (subscriptions.checkVerification(token) == VerificationCheck.VALID) {
            return page(VERIFY).addObject("token", token);
        }
        return page(VERIFY_EXPIRED);
    }

    /** 구독 확정. 성공하면 W4, 만료·모름은 W5를 바로 보여준다. */
    @PostMapping("/subscribe/verify")
    ModelAndView verify(@RequestParam(name = "token", required = false) String token) {
        if (subscriptions.activate(token) == ActivationResult.ACTIVATED) {
            return page(VERIFY_DONE).addObject("previewMode", previewMode);
        }
        return page(VERIFY_EXPIRED);
    }

    // ── 수신 거부 ────────────────────────────────────────────────────

    /** W6 수신 거부 확인(구독자 있음, 인증 대기 포함) 또는 W7(모르는 토큰). 삭제하지 않는다 (F-008). */
    @GetMapping("/unsubscribe")
    ModelAndView unsubscribePage(@RequestParam(name = "token", required = false) String token) {
        if (subscriptions.hasSubscriberFor(token)) {
            return page(UNSUBSCRIBE).addObject("token", token);
        }
        return page(UNSUBSCRIBE_DONE);
    }

    /** 수신 거부 처리. 토큰과 결과에 상관없이 항상 303 → W7. */
    @PostMapping("/unsubscribe")
    ModelAndView unsubscribe(@RequestParam(name = "token", required = false) String token) {
        unsubscribeQuietly(token);
        return redirect("/unsubscribe/done");
    }

    /** W7 수신 거부 완료. */
    @GetMapping("/unsubscribe/done")
    ModelAndView unsubscribeDone() {
        return page(UNSUBSCRIBE_DONE);
    }

    /**
     * 원클릭 수신 거부 (RFC 8058, F-009). 토큰은 주소의 {@code token}이고, 본문은
     * {@code List-Unsubscribe=One-Click}이다. 토큰과 결과에 상관없이 항상 200, 본문 없음.
     */
    @PostMapping("/unsubscribe/one-click")
    ResponseEntity<Void> oneClickUnsubscribe(@RequestParam(name = "token", required = false) String token) {
        unsubscribeQuietly(token);
        return ResponseEntity.ok().build();
    }

    private void unsubscribeQuietly(String token) {
        try {
            subscriptions.unsubscribe(token);
        } catch (RuntimeException e) {
            log.error("수신 거부 처리 중 예외. 같은 응답을 돌려줌: {}", LogSafe.describe(e));
        }
    }

    // ── 공통 ─────────────────────────────────────────────────────────

    private ModelAndView page(String template) {
        return new ModelAndView(template).addObject("meta", pages.meta(template));
    }

    private static ModelAndView redirect(String path) {
        RedirectView view = new RedirectView(path, true);
        view.setStatusCode(HttpStatus.SEE_OTHER);
        view.setExposeModelAttributes(false);
        return new ModelAndView(view);
    }

    /** 체크박스 값. 폼은 {@code consent=true}를 보내고, 값 없이 보내는 브라우저 기본값 {@code on}도 동의로 본다. */
    private static boolean isChecked(String value) {
        return value != null && (value.equalsIgnoreCase("true") || value.equalsIgnoreCase("on"));
    }
}
