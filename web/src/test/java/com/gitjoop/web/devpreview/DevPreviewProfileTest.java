package com.gitjoop.web.devpreview;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.gitjoop.web.WebSliceTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;

/** local 프로필이 아니면 미리 보기 주소가 열리지 않는다. */
@WebSliceTest
class DevPreviewProfileTest {

    @Autowired
    MockMvc mvc;

    @Test
    void local이_아니면_404다() throws Exception {
        mvc.perform(get("/_dev/preview/pages/home")).andExpect(status().isNotFound());
        mvc.perform(get("/_dev/preview")).andExpect(status().isNotFound());
    }
}
