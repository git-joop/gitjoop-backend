package com.gitjoop.batch.archexamples;

import org.springframework.stereotype.Controller;

/** B-4를 일부러 어긴 예시: web 밖의 컨트롤러. */
@Controller
public class BatchController {

    public String page() {
        return "pages/home";
    }
}
