package com.gitjoop.core.format;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.core.view.PageLinkView;
import com.gitjoop.core.view.PagerView;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** 02-architecture.md §6.7: 목록 화면이 함께 쓰는 쪽 규칙 (W13, A9). */
class PagingTest {

    @ParameterizedTest
    @CsvSource(
            nullValues = "null",
            value = {
                "null, 1",
                "'', 1",
                "abc, 1",
                "-1, 1",
                "+2, 1",
                "1.5, 1",
                "0, 1",
                "3, 3",
                "' 2 ', 2",
                "99999999999999, 2147483647"
            })
    void 틀린_값은_1이고_너무_큰_수는_가장_큰_쪽이다(String value, int expected) {
        assertThat(Paging.requestedPage(value)).isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource({"0, 1", "1, 1", "20, 1", "21, 2", "40, 2", "41, 3"})
    void 마지막_쪽은_올림이고_없어도_1쪽이다(long total, int expected) {
        assertThat(Paging.lastPage(total, 20)).isEqualTo(expected);
    }

    @Test
    void 쪽_링크는_앞과_번호와_뒤이고_1쪽뿐이면_없다() {
        assertThat(Paging.pager(1, 1, n -> "/p" + n)).isNull();
        assertThat(Paging.pager(1, 2, n -> "/p" + n))
                .isEqualTo(new PagerView(
                        null, "/p2", List.of(new PageLinkView("1", "/p1", true), new PageLinkView("2", "/p2", false))));
        assertThat(Paging.pager(2, 2, n -> "/p" + n))
                .isEqualTo(new PagerView(
                        "/p1", null, List.of(new PageLinkView("1", "/p1", false), new PageLinkView("2", "/p2", true))));
    }
}
