package com.gitjoop.web.archexamples;

import org.springframework.transaction.annotation.Transactional;

/** B-5를 일부러 어긴 예시: web의 @Transactional. */
public class WebTransaction {

    @Transactional
    public void handle() {}
}
