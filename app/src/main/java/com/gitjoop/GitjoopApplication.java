package com.gitjoop;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/** 실행 조립 전용 (01-backend-setup.md §9). 로직을 두지 않는다. 모든 모듈의 com.gitjoop 아래를 읽는다. */
@SpringBootApplication
public class GitjoopApplication {

    public static void main(String[] args) {
        SpringApplication.run(GitjoopApplication.class, args);
    }
}
