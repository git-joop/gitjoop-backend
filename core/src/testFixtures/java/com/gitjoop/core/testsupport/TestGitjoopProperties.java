package com.gitjoop.core.testsupport;

/** 테스트에서 쓰는 필수 설정값. */
public final class TestGitjoopProperties {

    public static final String PUBLIC_BASE_URL = "gitjoop.public-base-url=https://gitjoop.test";
    public static final String OPERATOR_ADDRESS = "gitjoop.mail.operator-address=operator@gitjoop.test";
    public static final String FROM_ADDRESS = "gitjoop.mail.from-address=hello@gitjoop.test";

    /** 필수 값 3개. */
    public static final String[] REQUIRED = {PUBLIC_BASE_URL, OPERATOR_ADDRESS, FROM_ADDRESS};

    private TestGitjoopProperties() {}
}
