package com.gitjoop.core.view;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * FE-009: 탑10 표정의 대체 글 (DESIGN.md §5.2·§8.1, gitjoop-docs#166). FE-029: 그림은 확장자·크기 없는 자리 이름 하나로 웹
 * SVG·메일 PNG를 함께 가리킨다(DEC-33, DESIGN.md §5.1·§5.2).
 */
class MoleFaceTest {

    @ParameterizedTest
    @CsvSource({"HAPPY, mole-09-cheering, 1위", "SURPRISED, mole-03-surprised, 새로 들어온 레포", "BASIC, mole-01-basic, 두더지"})
    void 표정마다_그림_자리와_대체_글이_있다(MoleFace face, String file, String alt) {
        assertThat(face.file()).isEqualTo(file);
        assertThat(face.alt()).isEqualTo(alt);
    }

    @ParameterizedTest
    @CsvSource({"HAPPY", "SURPRISED", "BASIC"})
    void 자리_이름에는_확장자와_크기가_없다(MoleFace face) {
        assertThat(face.file()).matches("mole-\\d{2}-[a-z]+");
    }
}
