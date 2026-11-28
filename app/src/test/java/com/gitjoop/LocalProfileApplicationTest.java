package com.gitjoop;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.gitjoop.core.testsupport.PostgresContainerConfiguration;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

/**
 * local 프로필 그대로(application-local.yml의 필수 값 포함) 앱이 뜨고 미리 보기 주소가 열린다.
 * 테스트에서는 Boot가 Docker Compose를 건너뛰므로 DB는 Testcontainers가 대신한다.
 * 시나리오 전체는 web 모듈의 DevPreviewControllerTest가 확인한다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("local")
@Import(PostgresContainerConfiguration.class)
class LocalProfileApplicationTest {

    @Autowired MockMvc mvc;

    @ParameterizedTest
    @CsvSource({
            "pages/home, latest",
            "pages/archive-detail, full",
            "mail/daily.html, preview",
            "mail/daily.txt, full",
            "mail/operator-alert.txt, ai-cost-limit"})
    void 미리_보기_주소가_200이다(String template, String scenario) throws Exception {
        mvc.perform(get("/_dev/preview/" + template).param("scenario", scenario)).andExpect(status().isOk());
    }
}
