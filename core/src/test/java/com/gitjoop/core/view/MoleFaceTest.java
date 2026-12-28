package com.gitjoop.core.view;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * FE-009·BE-081: 표정의 대체 글 (DESIGN.md §5.2·§8.1, gitjoop-docs#166). FE-029: 그림은 확장자·크기 없는 자리 이름 하나로 웹
 * SVG·메일 PNG를 함께 가리킨다(DEC-33, DESIGN.md §5.1·§5.2).
 */
class MoleFaceTest {

    @ParameterizedTest
    @CsvSource({
        "CHEERING, mole-09-cheering, 오늘의 1위",
        "SURPRISED, mole-03-surprised, 처음 들어온 저장소",
        "RELIEVED, mole-08-relieved, 다시 돌아온 저장소",
        "EMPTY_HANDED, mole-12-empty, 오늘은 빈손이에요"
    })
    void 표정마다_그림_자리와_대체_글이_있다(MoleFace face, String file, String alt) {
        assertThat(face.file()).isEqualTo(file);
        assertThat(face.alt()).isEqualTo(alt);
    }

    @ParameterizedTest
    @CsvSource({"CHEERING", "SURPRISED", "RELIEVED", "EMPTY_HANDED"})
    void 자리_이름에는_확장자와_크기가_없다(MoleFace face) {
        assertThat(face.file()).matches("mole-\\d{2}-[a-z]+");
    }

    /** BE-081: 값은 4개이고 THINKING은 없다(DESIGN.md §5.2, gitjoop-docs#232). */
    @Test
    void 표정_값은_4개다() {
        assertThat(MoleFace.values())
                .containsExactly(MoleFace.CHEERING, MoleFace.SURPRISED, MoleFace.RELIEVED, MoleFace.EMPTY_HANDED);
    }
}
