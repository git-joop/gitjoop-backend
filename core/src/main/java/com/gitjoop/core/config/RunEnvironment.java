package com.gitjoop.core.config;

import org.springframework.core.env.Environment;

/**
 * 지금 앱이 도는 실행 환경 (01-backend-setup.md §11.1, F-034). 설정값을 따로 두지 않고 켜진 프로필로 정한다:
 * {@code dev}가 있으면 개발, 아니고 {@code local}이 있으면 로컬, 둘 다 없으면 운영. 테스트처럼 프로필 없이 뜬 앱도 운영이다.
 */
public enum RunEnvironment {
    PRODUCTION("운영"),
    DEVELOPMENT("개발"),
    LOCAL("로컬");

    private final String label;

    RunEnvironment(String label) {
        this.label = label;
    }

    /** 관리 화면에 보이는 이름: "운영" / "개발" / "로컬". */
    public String label() {
        return label;
    }

    /** 켜진 프로필로 실행 환경을 정한다. {@code dev}가 {@code local}보다 앞선다. */
    public static RunEnvironment of(Environment environment) {
        if (environment.matchesProfiles("dev")) {
            return DEVELOPMENT;
        }
        if (environment.matchesProfiles("local")) {
            return LOCAL;
        }
        return PRODUCTION;
    }
}
