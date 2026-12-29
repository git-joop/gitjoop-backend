package com.gitjoop.web.common;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.gitjoop.web.WebSliceTest;
import java.util.Map;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

/** BE-155 (02-architecture.md §6.1·§6.8): 네이버 소유 확인 값은 공통 모델 속성 {@code naverSiteVerification}으로 넘긴다. */
class NaverSiteVerificationTest {

    static Map<String, Object> model(MockMvc mvc) throws Exception {
        return mvc.perform(get("/privacy"))
                .andExpect(status().isOk())
                .andReturn()
                .getModelAndView()
                .getModel();
    }

    @Nested
    @WebSliceTest
    @TestPropertySource(properties = "gitjoop.site.naver-verification=test-Naver_09")
    class 값이_있음 {
        @Autowired
        MockMvc mvc;

        @Test
        void 설정_값이_그대로_들어간다() throws Exception {
            assertThat(model(mvc)).containsEntry("naverSiteVerification", "test-Naver_09");
        }
    }

    @Nested
    @WebSliceTest
    @TestPropertySource(properties = "gitjoop.site.naver-verification=")
    class 값이_비었음 {
        @Autowired
        MockMvc mvc;

        @Test
        void null이다() throws Exception {
            assertThat(model(mvc)).containsEntry("naverSiteVerification", null);
        }
    }
}
