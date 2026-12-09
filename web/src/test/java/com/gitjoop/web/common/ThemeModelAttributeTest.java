package com.gitjoop.web.common;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.gitjoop.core.theme.ThemeLoader;
import com.gitjoop.core.view.ThemeView;
import com.gitjoop.web.WebSliceTest;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ClassPathResource;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

/**
 * 수용 기준: theme.yml의 accent 값을 바꾸고 다시 시작하면 theme 모델 속성의 accent 값이 바뀐다.
 * accent만 다른 테마 파일 두 개로 각각 컨텍스트를 띄워(= 다시 시작) 모델 속성을 비교한다.
 */
class ThemeModelAttributeTest {

    static String accentOf(MockMvc mvc) throws Exception {
        ThemeView theme = (ThemeView) mvc.perform(get("/_dev/preview/pages/privacy"))
                .andExpect(status().isOk())
                .andReturn()
                .getModelAndView()
                .getModel()
                .get("theme");
        return theme.light().get("accent");
    }

    @Nested
    @WebSliceTest
    @ActiveProfiles("local")
    class 기본_theme_yml {
        @Autowired
        MockMvc mvc;

        @Test
        void core의_theme_yml_값이_들어간다() throws Exception {
            String fileAccent = ThemeLoader.load(new ClassPathResource("theme/theme.yml"))
                    .light()
                    .get("accent");
            assertThat(accentOf(mvc)).isEqualTo(fileAccent);
        }
    }

    @Nested
    @WebSliceTest
    @ActiveProfiles("local")
    @TestPropertySource(properties = "gitjoop.theme.location=classpath:theme/theme-a.yml")
    class accent_A로_시작 {
        @Autowired
        MockMvc mvc;

        @Test
        void accent가_A다() throws Exception {
            assertThat(accentOf(mvc)).isEqualTo("#111111");
        }
    }

    @Nested
    @WebSliceTest
    @ActiveProfiles("local")
    @TestPropertySource(properties = "gitjoop.theme.location=classpath:theme/theme-b.yml")
    class accent를_B로_바꾸고_다시_시작 {
        @Autowired
        MockMvc mvc;

        @Test
        void accent가_B로_바뀐다() throws Exception {
            assertThat(accentOf(mvc)).isEqualTo("#ee5500");
        }
    }
}
