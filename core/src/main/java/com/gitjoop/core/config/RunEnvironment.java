package com.gitjoop.core.config;

import org.springframework.core.env.Environment;

public enum RunEnvironment {
    PRODUCTION("운영"),
    DEVELOPMENT("개발"),
    LOCAL("로컬");

    private final String label;

    RunEnvironment(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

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
