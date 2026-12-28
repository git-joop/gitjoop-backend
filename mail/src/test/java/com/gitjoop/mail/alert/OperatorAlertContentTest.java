package com.gitjoop.mail.alert;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.core.port.AlertType;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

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

    @ParameterizedTest
    @EnumSource(AlertType.class)
    void 모든_알림_종류의_첫_줄은_AlertType_label과_날짜다(AlertType type) {
        String content = OperatorAlertContent.of("깃줍", type, LocalDate.of(2026, 11, 5), "내용");

        assertThat(content).isEqualTo("[깃줍 운영] " + type.label() + " 11/5\n\n내용");
    }

    /** BE-067: 레포 정보 갱신 실패 알림의 첫 줄은 "레포 정보 갱신 실패"다 (02-architecture.md §2.4 표). */
    @Test
    void 레포_정보_갱신_실패_알림의_첫_줄() {
        String content = OperatorAlertContent.of(
                "깃줍", AlertType.REPO_INFO_FAILED, LocalDate.of(2026, 12, 12), "대상 3개. 첫 실패 이유: 묶음 요청 실패");

        assertThat(content).isEqualTo("[깃줍 운영] 저장소 정보 갱신 실패 12/12\n\n대상 3개. 첫 실패 이유: 묶음 요청 실패");
    }
}
