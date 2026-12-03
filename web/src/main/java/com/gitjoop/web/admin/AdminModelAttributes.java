package com.gitjoop.web.admin;

import com.gitjoop.core.admin.AdminQueryService;
import com.gitjoop.core.view.admin.AdminHeaderView;
import com.gitjoop.core.view.admin.AdminNotice;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * 관리 컨트롤러에만 붙는 공통 모델 속성 (02-architecture.md §6.5 "화면과 경로"): {@code admin}(실행 환경 표시, F-034)과
 * {@code notice}(리다이렉트 주소의 {@code ?notice=} 값, 없거나 모르는 이름이면 null). {@code site}·{@code theme}·기본
 * {@code meta}는 {@code CommonModelAttributes}가 넣고, 관리 화면의 {@code meta}는 {@link AdminController}가 화면마다 덮어쓴다.
 */
@ControllerAdvice(assignableTypes = AdminController.class)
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
    AdminNotice notice(@RequestParam(name = "notice", required = false) String notice) {
        return AdminNotice.fromParam(notice);
    }
}
