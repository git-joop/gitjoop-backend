package com.gitjoop.web.archive;

import org.springframework.http.HttpStatus;
import org.springframework.web.servlet.ModelAndView;

class ErrorPages {

    private final ArchivePages pages;

    ErrorPages(ArchivePages pages) {
        this.pages = pages;
    }

    ModelAndView notFound() {
        return notFound(HttpStatus.NOT_FOUND);
    }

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
