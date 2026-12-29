package com.gitjoop.web.inquiry;

import com.gitjoop.core.inquiry.InquiryService;
import com.gitjoop.core.log.LogSafe;
import com.gitjoop.core.view.InquiryForm;
import com.gitjoop.core.view.PageMeta;
import com.gitjoop.core.view.SiteView;
import com.gitjoop.web.common.CommonModelAttributes;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Optional;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.ModelAndView;
import org.springframework.web.servlet.view.RedirectView;

@Controller
@Profile({"local", "dev"})
class InquiryController {

    private static final Logger log = LoggerFactory.getLogger(InquiryController.class);

    private final InquiryService inquiries;
    private final PageMeta contactMeta;
    private final PageMeta sentMeta;

    InquiryController(InquiryService inquiries, SiteView site) {
        this.inquiries = inquiries;
        String description = CommonModelAttributes.defaultMeta(site).description();
        this.contactMeta = CommonModelAttributes.indexedMeta(site, "문의하기", description, "/contact");
        this.sentMeta = CommonModelAttributes.unlistedMeta(site, "잘 받았어요", description, true);
    }

    @GetMapping("/contact")
    ModelAndView contactPage() {
        return contact(InquiryForm.blank(), HttpStatus.OK);
    }

    @PostMapping("/contact")
    ModelAndView send(HttpServletRequest request) {
        Submission submission = read(request);
        Optional<InquiryForm> rejected;
        try {
            rejected = inquiries.receive(submission.kind(), submission.content(), submission.website());
        } catch (RuntimeException e) {
            log.error("문의를 저장하지 못함: {}", LogSafe.describe(e));
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR);
        }
        return rejected.map(form ->
                        contact(form, form.limitError() ? HttpStatus.TOO_MANY_REQUESTS : HttpStatus.BAD_REQUEST))
                .orElseGet(InquiryController::redirectToSent);
    }

    private static Submission read(HttpServletRequest request) {
        try {
            return new Submission(
                    request.getParameter("kind"), request.getParameter("content"), request.getParameter("website"));
        } catch (RuntimeException e) {
            log.warn("문의 폼을 읽지 못함: {}", LogSafe.describe(e));
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
    }

    private record Submission(
            @Nullable String kind,
            @Nullable String content,
            @Nullable String website) {}

    @GetMapping("/contact/sent")
    ModelAndView sent() {
        return new ModelAndView("pages/contact-sent").addObject("meta", sentMeta);
    }

    private ModelAndView contact(InquiryForm form, HttpStatus status) {
        ModelAndView mav =
                new ModelAndView("pages/contact").addObject("meta", contactMeta).addObject("inquiry", form);
        mav.setStatus(status);
        return mav;
    }

    private static ModelAndView redirectToSent() {
        RedirectView view = new RedirectView("/contact/sent", true);
        view.setStatusCode(HttpStatus.SEE_OTHER);
        view.setExposeModelAttributes(false);
        return new ModelAndView(view);
    }
}
