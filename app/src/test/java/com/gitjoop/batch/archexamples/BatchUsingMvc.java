package com.gitjoop.batch.archexamples;

import org.springframework.web.servlet.ModelAndView;

/** B-4를 일부러 어긴 예시: batch가 Spring MVC를 쓴다. */
public class BatchUsingMvc {

    public ModelAndView page() {
        return new ModelAndView("pages/home");
    }
}
