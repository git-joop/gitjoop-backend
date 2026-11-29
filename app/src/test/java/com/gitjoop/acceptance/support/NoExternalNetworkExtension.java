package com.gitjoop.acceptance.support;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.extension.AfterEachCallback;
import org.junit.jupiter.api.extension.BeforeAllCallback;
import org.junit.jupiter.api.extension.BeforeEachCallback;
import org.junit.jupiter.api.extension.ExtensionContext;

/**
 * 인수 테스트마다 외부 네트워크 요청이 0건인지 확인한다 (TE-001 수용 기준).
 * 앱이 뜨기 전에 {@link NetworkGuard}를 설치하고, 테스트가 끝나면 막은 요청이 있었는지 검사한다.
 */
public class NoExternalNetworkExtension implements BeforeAllCallback, BeforeEachCallback, AfterEachCallback {

    @Override
    public void beforeAll(ExtensionContext context) {
        NetworkGuard.install();
    }

    @Override
    public void beforeEach(ExtensionContext context) {
        NetworkGuard.install().clear();
    }

    @Override
    public void afterEach(ExtensionContext context) {
        assertThat(NetworkGuard.install().externalRequests())
                .as("인수 테스트 중 외부 네트워크 요청")
                .isEmpty();
    }
}
