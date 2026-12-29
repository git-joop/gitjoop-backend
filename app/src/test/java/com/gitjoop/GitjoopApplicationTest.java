package com.gitjoop;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.gitjoop.batch.llm.AnthropicLlmClient;
import com.gitjoop.batch.llm.LlmClient;
import com.gitjoop.core.testsupport.PostgresContainerConfiguration;
import com.gitjoop.core.testsupport.TestGitjoopProperties;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

/**
 * 앱 전체 조립: application.yml(ddl-auto: validate) 그대로 postgres:18에 Flyway V1을 적용하고 뜬다.
 * 기본 프로필에서는 미리 보기 주소가 열리지 않는다. 실제 외부 연동 빈이 만들어지므로 가짜 비밀값({@code SECRETS})도 넘긴다.
 * 필수 값과 비밀값은 하나하나 적지 않고 {@link TestGitjoopProperties#required()}·{@link TestGitjoopProperties#secrets()} 배열을
 * 통째로 넘긴다. {@code SECRETS}에 값을 더하면 이 테스트는 고치지 않아도 받는다 (05-tickets.md, TE-011).
 */
@SpringBootTest(properties = "gitjoop.schedule.enabled=false") // 스케줄러를 끈다: 실제 시각 tick·외부 요청 없음 (gitjoop-docs#58)
@AutoConfigureMockMvc
@Import(PostgresContainerConfiguration.class)
class GitjoopApplicationTest {

    @DynamicPropertySource
    static void gitjoopProperties(DynamicPropertyRegistry registry) {
        TestGitjoopProperties.asMap(TestGitjoopProperties.requiredAndSecrets())
                .forEach((key, value) -> registry.add(key, () -> value));
    }

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    MockMvc mvc;

    @Autowired
    Environment env;

    @Test
    void Flyway_V1을_적용하고_validate를_통과해_뜬다() {
        assertThat(env.getProperty("spring.jpa.hibernate.ddl-auto")).isEqualTo("validate");
        // 뒤 티켓의 마이그레이션(V{티켓}_{순번}, 05-tickets.md)이 더해지므로 V1부터 모두 성공했는지만 본다
        assertThat(jdbc.queryForList("select version from flyway_schema_history order by installed_rank", String.class))
                .startsWith("1");
        assertThat(jdbc.queryForObject("select count(*) from flyway_schema_history where not success", Integer.class))
                .isZero();
    }

    @Test
    void 필수_값과_가짜_비밀값을_모두_받는다() {
        TestGitjoopProperties.asMap(TestGitjoopProperties.requiredAndSecrets())
                .forEach(
                        (key, value) -> assertThat(env.getProperty(key)).as(key).isEqualTo(value));
    }

    @Autowired
    LlmClient llmClient;

    @Test
    void 기본_프로필에서는_실제_Claude_클라이언트가_쓰인다() {
        assertThat(llmClient).isInstanceOf(AnthropicLlmClient.class);
    }

    /** BE-154: 운영과 같은 기본 프로필에서만 사이트맵과 robots.txt가 나온다. */
    @Test
    void 기본_프로필에서는_사이트맵과_robots_txt가_200이다() throws Exception {
        mvc.perform(get("/sitemap.xml"))
                .andExpect(status().isOk())
                .andExpect(content().contentType("application/xml;charset=UTF-8"));
        mvc.perform(get("/robots.txt"))
                .andExpect(status().isOk())
                .andExpect(content().contentType("text/plain;charset=UTF-8"));
    }

    /** FE-063: 운영과 같은 기본 프로필에서 문의 화면이 열리고 꼬리말에 링크가 있다. 사이트맵의 주소 목록에는 없다(02-architecture.md §6.8). */
    @Test
    void 기본_프로필에서_문의_경로가_열리고_꼬리말에_링크가_있다() throws Exception {
        for (String path : List.of("/contact", "/contact/sent", "/", "/archive", "/subscribe", "/privacy")) {
            mvc.perform(get(path))
                    .andExpect(status().isOk())
                    .andExpect(content().string(containsString("<a href=\"/contact\">문의하기</a>")));
        }
        mvc.perform(post("/contact").param("content", " ")).andExpect(status().isBadRequest());
        assertThat(jdbc.queryForObject("select count(*) from inquiry", Long.class))
                .isZero();
        for (String path : List.of("/sitemap.xml", "/robots.txt")) {
            mvc.perform(get(path))
                    .andExpect(status().isOk())
                    .andExpect(content().string(not(containsString("/contact"))));
        }
    }

    @Test
    void 기본_프로필에서는_미리_보기가_없다() throws Exception {
        mvc.perform(get("/_dev/preview/pages/home")).andExpect(status().isNotFound());
    }
}
