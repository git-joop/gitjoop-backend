package com.gitjoop.web.admin;

import com.gitjoop.core.admin.AdminQueryService;
import com.gitjoop.core.view.admin.AdminHeaderView;
import com.gitjoop.core.view.admin.AdminNotice;
import org.jspecify.annotations.Nullable;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.RequestParam;

@ControllerAdvice(assignableTypes = {AdminController.class, AdminRepoController.class, AdminInquiryController.class})
class AdminModelAttributes {

    private final AdminQueryService admin;

    AdminModelAttributes(AdminQueryService admin) {
        this.admin = admin;
    }

    @ModelAttribute("admin")
    AdminHeaderView admin() {
        return admin.header();
    }

    @ModelAttribute("notice")
    @Nullable AdminNotice notice(@RequestParam(name = "notice", required = false) @Nullable String notice) {
        return AdminNotice.fromParam(notice);
    }
}
