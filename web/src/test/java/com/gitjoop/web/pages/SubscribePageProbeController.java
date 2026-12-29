package com.gitjoop.web.pages;

import com.gitjoop.core.sample.FormSamples;
import com.gitjoop.core.view.PageMeta;
import com.gitjoop.core.view.SiteView;
import com.gitjoop.core.view.SubscribeForm;
import java.util.Set;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * 테스트 전용: FE-003의 실제 화면 템플릿(pages/subscribe·subscribe-sent·verify·verify-done·verify-expired·
 * unsubscribe·unsubscribe-done·privacy, error/404·500)을 05-tickets.md §3.1 가짜 데이터와 테스트용 {@code meta}로
 * 렌더링한다. 실제 컨트롤러(BE-010·BE-011)와 상관없이 템플릿만 본다. 경로는 {@code /_test/…} (gitjoop-docs#63).
 *
 * <p>FormSamples에 없는 시나리오: subscribe {@code no-errors}(GET처럼 errors 없음 = null),
 * privacy {@code no-contact}(site.contact 빈 값, OPEN-10), {@code with-contact}.
 */
@Controller
class SubscribePageProbeController {

    static final String PATH = "/_test/fe003/";
    static final String TOKEN = "tok-<&\">'_1";
    static final String TYPED_EMAIL = "typed@example.com";
    static final String CONTACT = "help@gitjoop.test";
    /** meta.noindex = true인 화면 (W3~W7, 02-architecture.md §6.1). */
    static final Set<String> NOINDEX = Set.of(
            "pages/subscribe-sent",
            "pages/verify",
            "pages/verify-done",
            "pages/verify-expired",
            "pages/unsubscribe",
            "pages/unsubscribe-done");

    private final SiteView site;
    private final FormSamples samples;

    SubscribePageProbeController(SiteView site) {
        this.site = site;
        this.samples = new FormSamples();
    }

    @GetMapping(PATH + "{dir}/{page}")
    String page(@PathVariable String dir, @PathVariable String page, @RequestParam String scenario, Model model) {
        String template = dir + "/" + page;
        model.addAttribute("meta", meta(template));
        switch (template) {
            case "pages/subscribe" -> {
                if (scenario.equals("no-errors")) {
                    model.addAttribute("form", SubscribeForm.blank());
                } else {
                    model.addAttribute("form", samples.form(scenario));
                    model.addAttribute("errors", samples.formErrors(scenario));
                }
            }
            case "pages/subscribe-sent" -> {
                // 화면이 입력한 주소를 보여주지 않는지 보려고, 모델에 주소가 있어도 출력하지 않는지 확인한다.
                model.addAttribute("email", TYPED_EMAIL);
                model.addAttribute("form", new SubscribeForm(TYPED_EMAIL, true));
            }
            case "pages/verify", "pages/unsubscribe" -> model.addAttribute("token", TOKEN);
            case "pages/verify-done" -> model.addAttribute("previewMode", scenario.equals("preview-mode"));
            case "pages/privacy" ->
                model.addAttribute(
                        "site",
                        new SiteView(
                                site.name(),
                                site.baseUrl(),
                                scenario.equals("no-contact") ? "" : CONTACT,
                                site.mailProcessor()));
            case "pages/verify-expired", "pages/unsubscribe-done", "error/404", "error/500" -> {}
            default -> throw new IllegalArgumentException(template);
        }
        return template;
    }

    /** 화면마다 다른 meta: 템플릿이 기본값이 아니라 모델 값을 출력하는지 본다. */
    static PageMeta meta(String template) {
        return new PageMeta(
                "제목 " + template + " · 깃줍", "제목 " + template, "설명 " + template, NOINDEX.contains(template), null);
    }
}
