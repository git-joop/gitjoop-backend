package com.gitjoop.web.admin.access;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.web.WebSliceTest;
import jakarta.servlet.Filter;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.Ordered;
import org.springframework.web.filter.CharacterEncodingFilter;

/** BE-055 (C-5 ①): 관리 접속 필터는 문자 인코딩 필터 바로 뒤, 다른 모든 필터보다 먼저 거른다. */
@WebSliceTest
class AdminAccessFilterOrderTest {

    @Autowired
    List<Filter> filters;

    @Autowired
    AdminAccessFilter adminAccess;

    private static int order(Filter filter) {
        return filter instanceof Ordered ordered ? ordered.getOrder() : Ordered.LOWEST_PRECEDENCE;
    }

    @Test
    void 관리_접속_필터는_문자_인코딩_필터_뒤_다른_필터보다_먼저다() {
        assertThat(filters).hasSizeGreaterThan(2);
        for (Filter filter : filters) {
            if (filter.equals(adminAccess)) {
                continue;
            }
            if (filter instanceof CharacterEncodingFilter) {
                assertThat(order(filter)).as(filter.getClass().getName()).isLessThan(order(adminAccess));
            } else {
                assertThat(order(filter)).as(filter.getClass().getName()).isGreaterThan(order(adminAccess));
            }
        }
    }
}
