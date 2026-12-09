package com.gitjoop.acceptance.support;

import org.springframework.test.web.servlet.MvcResult;

/** 인수 테스트의 {@code MockMvc} 결과 도우미 (TE-011). */
public final class MvcHelpers {

    private MvcHelpers() {}

    /** 컨트롤러가 고른 뷰 이름. 뷰 없이 끝난 응답(이동·본문 직접 쓰기)이면 {@code null}. */
    public static String viewName(MvcResult result) {
        return result.getModelAndView() == null
                ? null
                : result.getModelAndView().getViewName();
    }
}
