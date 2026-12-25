package com.gitjoop.core.view;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/** FE-036 (gitjoop-docs#319): 소개 기록에서 1위인 날의 줍더지 칸·순위 표시 모양 조건. */
class IntroLogViewTest {

    @ParameterizedTest
    @EnumSource(MoleFace.class)
    void lead는_응원_표정인_날만_참이다(MoleFace face) {
        IntroLogView view = new IntroLogView("2026년 12월 9일", "1위", face, null, true, "/archive/2026-12-09#a--b", null);
        assertThat(view.lead()).isEqualTo(face == MoleFace.CHEERING);
    }
}
