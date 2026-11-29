package com.gitjoop.web.archive;

import org.springframework.http.HttpStatus;
import org.springframework.web.servlet.ModelAndView;

/** 오류 화면 {@code error/404}(W12)·{@code error/500}과 {@code meta}. 컨트롤러와 오류 경로가 같이 쓴다. */
class ErrorPages {

    private final ArchivePages pages;

    ErrorPages(ArchivePages pages) {
        this.pages = pages;
    }

    ModelAndView notFound() {
        return notFound(HttpStatus.NOT_FOUND);
    }

    /** W12 화면을 주어진 상태 코드로. */
    ModelAndView notFound(HttpStatus status) {
        ModelAndView mav = new ModelAndView(ArchivePages.NOT_FOUND).addObject("meta", pages.notFound());
        mav.setStatus(status);
        return mav;
    }

    ModelAndView serverError(HttpStatus status) {
        ModelAndView mav = new ModelAndView(ArchivePages.SERVER_ERROR).addObject("meta", pages.serverError());
        mav.setStatus(status);
        return mav;
    }
}
