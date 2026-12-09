package com.gitjoop.acceptance.support;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.core.testsupport.TestGitjoopProperties;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;

/**
 * TE-011: 인수 테스트 기본 클래스는 필수 값과 가짜 비밀값 배열을 통째로 넘긴다. {@code SECRETS}에 값을 더하면 고치지 않아도
 * 인수 테스트 앱이 그 값을 받는다(이 테스트가 배열 전체를 돌며 확인).
 */
class AcceptancePropertiesTest extends AcceptanceTest {

    @Autowired
    Environment env;

    @Test
    void 필수_값과_가짜_비밀값을_모두_받는다() {
        TestGitjoopProperties.asMap(TestGitjoopProperties.requiredAndSecrets())
                .forEach(
                        (key, value) -> assertThat(env.getProperty(key)).as(key).isEqualTo(value));
    }
}
