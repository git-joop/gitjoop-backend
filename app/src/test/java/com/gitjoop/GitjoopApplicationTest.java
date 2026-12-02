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
        TestGitjoopProperties.RESEND_API_KEY, TestGitjoopProperties.GITHUB_TOKEN,
        TestGitjoopProperties.ANTHROPIC_API_KEY, TestGitjoopProperties.RESEND_WEBHOOK_SECRET,
        TestGitjoopProperties.DISCORD_WEBHOOK_URL,
        "gitjoop.schedule.enabled=false"}) // 스케줄러를 끈다: 실제 시각 tick·외부 요청 없음 (gitjoop-docs#58) // 비밀값은 SECRETS의 각 상수를 넣는다 (05-tickets.md §3.2)
@AutoConfigureMockMvc
@Import(PostgresContainerConfiguration.class)
class GitjoopApplicationTest {

    @Autowired JdbcTemplate jdbc;
    @Autowired MockMvc mvc;
    @Autowired org.springframework.core.env.Environment env;

    @Test
    void Flyway_V1을_적용하고_validate를_통과해_뜬다() {
        assertThat(env.getProperty("spring.jpa.hibernate.ddl-auto")).isEqualTo("validate");
        // 뒤 티켓의 마이그레이션(V{티켓}_{순번}, 05-tickets.md §3.2)이 더해지므로 V1부터 모두 성공했는지만 본다
        assertThat(jdbc.queryForList("select version from flyway_schema_history order by installed_rank",
                String.class)).startsWith("1");
        assertThat(jdbc.queryForObject("select count(*) from flyway_schema_history where not success",
                Integer.class)).isZero();
    }

    @Autowired com.gitjoop.batch.analyze.LlmClient llmClient;

    @Test
    void 기본_프로필에서는_실제_Claude_클라이언트가_쓰인다() {
        assertThat(llmClient).isInstanceOf(com.gitjoop.batch.analyze.AnthropicLlmClient.class);
    }

    @Test
    void 기본_프로필에서는_미리_보기가_없다() throws Exception {
        mvc.perform(get("/_dev/preview/pages/home")).andExpect(status().isNotFound());
    }
}
