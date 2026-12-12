package com.gitjoop.core.view;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** FE-009: 메일 탑10 표정의 그림 파일과 대체 글 (DESIGN.md §5.2·§8.1, gitjoop-docs#166). FE-011: 웹 SVG 파일(gitjoop-docs#171). */
class MoleFaceTest {

    @ParameterizedTest
    @CsvSource({
        "HAPPY, mole-face-happy-240.png, 1위",
        "SURPRISED, mole-face-surprised-240.png, 새로 들어온 레포",
        "BASIC, mole-face-basic-240.png, 두더지"
    })
    void 표정마다_메일_그림_파일과_대체_글이_있다(MoleFace face, String mailFile, String mailAlt) {
        assertThat(face.mailFile()).isEqualTo(mailFile);
        assertThat(face.mailAlt()).isEqualTo(mailAlt);
    }

    @ParameterizedTest
    @CsvSource({"HAPPY, mole-face-happy.svg", "SURPRISED, mole-face-surprised.svg", "BASIC, mole-face-basic.svg"})
    void 표정마다_웹_SVG_파일이_있다(MoleFace face, String webFile) {
        assertThat(face.webFile()).isEqualTo(webFile);
    }
}
