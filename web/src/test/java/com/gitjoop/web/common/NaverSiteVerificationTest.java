package com.gitjoop.web.common;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.gitjoop.web.WebSliceTest;
import java.util.Map;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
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

    static final String TAG = "meta[name=naver-site-verification]";

    static Document document(MockMvc mvc) throws Exception {
        return Jsoup.parse(mvc.perform(get("/privacy"))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString());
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

        @Test
        void 링크_미리_보기_태그_다음에_확인_태그가_하나_있다() throws Exception {
            Document doc = document(mvc);
            assertThat(doc.select(TAG).eachAttr("content")).containsExactly("test-Naver_09");
            assertThat(doc.select("head > meta[name=twitter:card] + " + TAG)).hasSize(1);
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

        @Test
        void 확인_태그가_없다() throws Exception {
            Document doc = document(mvc);
            assertThat(doc.select("head > meta[name=twitter:card]")).hasSize(1);
            assertThat(doc.select(TAG)).isEmpty();
        }
    }
}
