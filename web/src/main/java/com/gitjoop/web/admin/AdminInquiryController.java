package com.gitjoop.web.admin;

import com.gitjoop.core.inquiry.InquiryAdminService;
import com.gitjoop.core.log.LogSafe;
import com.gitjoop.core.view.SiteView;
import com.gitjoop.core.view.admin.AdminInquiryListView;
import com.gitjoop.core.view.admin.AdminNotice;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.ModelAndView;
import org.springframework.web.servlet.view.RedirectView;
import org.springframework.web.util.UriComponentsBuilder;

@Controller
class AdminInquiryController {

    private static final Logger log = LoggerFactory.getLogger(AdminInquiryController.class);

    private final InquiryAdminService inquiries;
    private final AdminPages pages;

    AdminInquiryController(InquiryAdminService inquiries, SiteView site) {
        this.inquiries = inquiries;
        this.pages = new AdminPages(site);
    }

    @GetMapping("/admin/inquiries")
    ModelAndView list(
            @RequestParam(name = "filter", required = false) @Nullable String filter,
            @RequestParam(name = "page", required = false) @Nullable String page) {
        return new ModelAndView(AdminPages.INQUIRIES)
                .addObject("inquiries", read(filter, page))
                .addObject("meta", pages.inquiries());
    }

    @PostMapping("/admin/inquiries/{id}/checked")
    ModelAndView setChecked(
            @PathVariable("id") String id,
            @RequestParam(name = "checked", required = false) @Nullable String checked,
            @RequestParam(name = "filter", required = false) @Nullable String filter,
            @RequestParam(name = "page", required = false) @Nullable String page) {
        boolean check = parseChecked(checked);
        long inquiryId = parseId(id);
        if (!save(inquiryId, check)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        AdminNotice notice = check ? AdminNotice.INQUIRY_CHECKED : AdminNotice.INQUIRY_UNCHECKED;
        String url = UriComponentsBuilder.fromUriString(InquiryAdminService.listUrl(filter, page))
                .queryParam("notice", notice.name())
                .fragment(InquiryAdminService.anchorId(inquiryId))
                .toUriString();
        RedirectView view = new RedirectView(url, true);
        view.setStatusCode(HttpStatus.SEE_OTHER);
        view.setExposeModelAttributes(false);
        return new ModelAndView(view);
    }

    private AdminInquiryListView read(@Nullable String filter, @Nullable String page) {
        try {
            return inquiries.list(filter, page);
        } catch (RuntimeException e) {
            log.error("문의 목록을 읽지 못함: {}", LogSafe.describe(e));
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR);
        }
    }

    private boolean save(long id, boolean checked) {
        try {
            return inquiries.setChecked(id, checked);
        } catch (RuntimeException e) {
            log.error("문의 확인 표시를 저장하지 못함: inquiryId={}, error={}", id, LogSafe.describe(e));
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR);
        }
    }

    private static boolean parseChecked(@Nullable String value) {
        if ("true".equals(value)) {
            return true;
        }
        if ("false".equals(value)) {
            return false;
        }
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
    }

    private static long parseId(String value) {
        try {
            return Long.parseLong(value);
        } catch (NumberFormatException e) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
    }
}
