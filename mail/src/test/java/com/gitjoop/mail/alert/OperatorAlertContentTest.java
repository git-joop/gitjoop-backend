package com.gitjoop.mail.alert;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** BE-055 (C-5 ①): 2,000자로 자를 때 서로게이트 쌍(이모지 등)을 반으로 자르지 않는다. */
class OperatorAlertContentTest {

    @Test
    void 자르는_자리가_서로게이트_쌍_가운데면_그_글자를_통째로_뺀다() {
        String content = "가".repeat(OperatorAlertContent.MAX_LENGTH - 2) + "😀".repeat(10);

        String truncated = OperatorAlertContent.truncate(content);

        assertThat(truncated).isEqualTo("가".repeat(OperatorAlertContent.MAX_LENGTH - 2) + "…");
        assertThat(truncated.chars().noneMatch(c -> Character.isSurrogate((char) c)))
                .isTrue();
    }

    @Test
    void 자르는_자리가_서로게이트_쌍_뒤면_그_글자를_남긴다() {
        String content = "가".repeat(OperatorAlertContent.MAX_LENGTH - 3) + "😀".repeat(10);

        assertThat(OperatorAlertContent.truncate(content))
                .isEqualTo("가".repeat(OperatorAlertContent.MAX_LENGTH - 3) + "😀" + "…")
                .hasSize(OperatorAlertContent.MAX_LENGTH);
    }
}
