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

    @GetMapping("/subscribe/sent")
    ModelAndView subscribeSent() {
        return page(SUBSCRIBE_SENT);
    }

    @GetMapping("/subscribe/verify")
    ModelAndView verifyPage(@RequestParam(name = "token", required = false) String token) {
        if (subscriptions.checkVerification(token) == VerificationCheck.VALID) {
            return page(VERIFY).addObject("token", token);
        }
        return page(VERIFY_EXPIRED);
    }

    @PostMapping("/subscribe/verify")
    ModelAndView verify(@RequestParam(name = "token", required = false) String token) {
        if (subscriptions.activate(token) == ActivationResult.ACTIVATED) {
            return page(VERIFY_DONE).addObject("previewMode", previewMode);
        }
        return page(VERIFY_EXPIRED);
    }

    @GetMapping("/unsubscribe")
    ModelAndView unsubscribePage(@RequestParam(name = "token", required = false) String token) {
        if (subscriptions.hasSubscriberFor(token)) {
            return page(UNSUBSCRIBE).addObject("token", token);
        }
        return page(UNSUBSCRIBE_DONE);
    }

    @PostMapping("/unsubscribe")
    ModelAndView unsubscribe(@RequestParam(name = "token", required = false) String token) {
        unsubscribeQuietly(token);
        return redirect("/unsubscribe/done");
    }

    @GetMapping("/unsubscribe/done")
    ModelAndView unsubscribeDone() {
        return page(UNSUBSCRIBE_DONE);
    }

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

    private ModelAndView page(String template) {
        return new ModelAndView(template).addObject("meta", pages.meta(template));
    }

    private static ModelAndView redirect(String path) {
        RedirectView view = new RedirectView(path, true);
        view.setStatusCode(HttpStatus.SEE_OTHER);
        view.setExposeModelAttributes(false);
        return new ModelAndView(view);
    }

    private static boolean isChecked(String value) {
        return value != null && (value.equalsIgnoreCase("true") || value.equalsIgnoreCase("on"));
    }
}
