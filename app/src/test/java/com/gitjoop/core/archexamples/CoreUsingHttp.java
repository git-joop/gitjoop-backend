package com.gitjoop.core.archexamples;

import org.springframework.http.HttpStatus;

/** B-4를 일부러 어긴 예시: core가 HTTP 코드를 쓴다. */
public class CoreUsingHttp {

    public int notFound() {
        return HttpStatus.NOT_FOUND.value();
    }
}
