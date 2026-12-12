package com.gitjoop;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.gitjoop.core.testsupport.TestGitjoopProperties;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** TE-011: {@link TestGitjoopProperties}의 {@code key=value} 도우미. */
class TestGitjoopPropertiesHelperTest {

    @Test
    void asMap은_넣은_순서대로_첫_등호에서_나눈다() {
        Map<String, String> map = TestGitjoopProperties.asMap("b.key=1", "a.key=x=y", "c.key=");

        assertThat(map).containsExactly(Map.entry("b.key", "1"), Map.entry("a.key", "x=y"), Map.entry("c.key", ""));
    }

    @Test
    void asMap은_형식이_틀리거나_키가_겹치면_실패한다() {
        assertThatThrownBy(() -> TestGitjoopProperties.asMap("no-equals")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> TestGitjoopProperties.asMap("=value")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> TestGitjoopProperties.asMap("a=1", "a=2"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("a");
    }

    @Test
    void asArgs는_명령줄_인자로_바꾼다() {
        assertThat(TestGitjoopProperties.asArgs("a.key=1", "b.key=x=y")).containsExactly("--a.key=1", "--b.key=x=y");
    }

    @Test
    void requiredAndSecrets는_필수_값_뒤에_비밀값을_잇고_키가_겹치지_않는다() {
        String[] all = TestGitjoopProperties.requiredAndSecrets();

        assertThat(all)
                .hasSize(TestGitjoopProperties.required().length + TestGitjoopProperties.secrets().length)
                .startsWith(TestGitjoopProperties.required())
                .endsWith(TestGitjoopProperties.secrets());
        assertThat(TestGitjoopProperties.asMap(all)).hasSize(all.length);
        assertThat(TestGitjoopProperties.PUBLIC_BASE_URL).endsWith("=" + TestGitjoopProperties.PUBLIC_BASE_URL_VALUE);
    }
}
