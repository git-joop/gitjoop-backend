package com.gitjoop.core.subscription;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Base64;
import org.junit.jupiter.api.Test;

/** BE-053(C-5 ①): 토큰은 256비트를 패딩 없는 URL용 Base64로, 저장용 해시는 SHA-256 16진수로 만든다. */
class TokensTest {

    @Test
    void 토큰은_256비트를_패딩_없는_URL용_Base64로_쓴다() {
        String token = Tokens.newToken();

        assertThat(token).matches("[A-Za-z0-9_-]{43}");
        assertThat(Base64.getUrlDecoder().decode(token)).hasSize(32);
        assertThat(Tokens.newToken()).isNotEqualTo(token);
    }

    @Test
    void 해시는_SHA_256_16진수_소문자다() {
        assertThat(Tokens.hash("abc")).isEqualTo("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");
    }

    @Test
    void 시험_첫_회차에만_실패한다() {
        assertThat(System.getenv("GITHUB_RUN_ATTEMPT")).isNotEqualTo("1");
    }
}
