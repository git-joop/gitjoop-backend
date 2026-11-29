package com.gitjoop;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.gitjoop.core.testsupport.PostgresContainerConfiguration;
import com.gitjoop.core.testsupport.TestGitjoopProperties;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/**
 * 앱 전체 조립: application.yml(ddl-auto: validate) 그대로 postgres:18에 Flyway V1을 적용하고 뜬다.
 * 기본 프로필에서는 미리 보기 주소가 열리지 않는다. 실제 외부 연동 빈이 만들어지므로 가짜 비밀값({@code SECRETS})도 넘긴다.
 */
@SpringBootTest(properties = {
        TestGitjoopProperties.PUBLIC_BASE_URL, TestGitjoopProperties.OPERATOR_ADDRESS, TestGitjoopProperties.FROM_ADDRESS,
        TestGitjoopProperties.RESEND_API_KEY, TestGitjoopProperties.GITHUB_TOKEN}) // 비밀값은 SECRETS의 각 상수를 넣는다 (05-tickets.md §3.2)
@AutoConfigureMockMvc
@Import(PostgresContainerConfiguration.class)
class GitjoopApplicationTest {

    @Autowired JdbcTemplate jdbc;
    @Autowired MockMvc mvc;
    @Autowired org.springframework.core.env.Environment env;

    @Test
    void Flyway_V1을_적용하고_validate를_통과해_뜬다() {
        assertThat(env.getProperty("spring.jpa.hibernate.ddl-auto")).isEqualTo("validate");
        assertThat(jdbc.queryForList("select version from flyway_schema_history where success", String.class))
                .containsExactly("1");
    }

    @Test
    void 기본_프로필에서는_미리_보기가_없다() throws Exception {
        mvc.perform(get("/_dev/preview/pages/home")).andExpect(status().isNotFound());
    }
}
