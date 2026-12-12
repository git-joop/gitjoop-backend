package com.gitjoop.core.subscription;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Locale;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class EmailAddressTest {

    @ParameterizedTest
    @CsvSource({
        "reader@example.com, reader@example.com",
        "'  Reader@Example.COM ', reader@example.com",
        "first.last+tag@mail.example.co.kr, first.last+tag@mail.example.co.kr",
        "a_b-c@sub-domain.example.io, a_b-c@sub-domain.example.io"
    })
    void 형식이_맞으면_소문자로_정규화한다(String raw, String expected) {
        assertThat(EmailAddress.normalize(raw)).contains(expected);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(
            strings = {
                " ",
                "reader",
                "reader@",
                "@example.com",
                "reader@example",
                "reader@@example.com",
                "re ader@example.com",
                "reader@exa mple.com",
                ".reader@example.com",
                "reader.@example.com",
                "rea..der@example.com",
                "reader@-example.com",
                "reader@example-.com",
                "reader@example..com",
                "reader@example.com.",
                "리더@example.com",
                "reader@예시.kr",
                "\u212Aim@example.com",
                "reader@exampl\u212A.com",
                "r\u00e9sum\u00e9@example.com"
            })
    void 형식이_틀리면_빈_값이다(String raw) {
        assertThat(EmailAddress.normalize(raw)).isEmpty();
    }

    @Test
    void 켈빈_기호는_소문자로_바꾸기_전에_걸러진다() {
        // 소문자로 먼저 바꾸면 "kim@example.com"이 되어 통과하던 문제 (BE-014)
        assertThat("\u212Aim@example.com".toLowerCase(Locale.ROOT)).isEqualTo("kim@example.com");
        assertThat(EmailAddress.normalize("\u212Aim@example.com")).isEmpty();
        assertThat(EmailAddress.normalize("Kim@example.com")).contains("kim@example.com");
    }

    @Test
    void 너무_긴_주소는_틀린_형식이다() {
        String local65 = "a".repeat(65);
        assertThat(EmailAddress.normalize(local65 + "@example.com")).isEmpty();
        assertThat(EmailAddress.normalize("a".repeat(64) + "@example.com")).isPresent();

        String longDomain = ("b".repeat(60) + ".").repeat(4) + "com"; // 247자 도메인
        assertThat(EmailAddress.normalize("abcdefg@" + longDomain)).isEmpty();
    }
}
