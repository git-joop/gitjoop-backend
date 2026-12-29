package com.gitjoop;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.gitjoop.batch.analyze.AnalyzeStep;
import com.gitjoop.batch.analyze.LlmAnalyzeStep;
import com.gitjoop.batch.llm.LlmClient;
import com.gitjoop.batch.llm.LocalLlmClient;
import com.gitjoop.core.port.OperatorAlertPort;
import com.gitjoop.core.testsupport.PostgresContainerConfiguration;
import com.gitjoop.mail.alert.FileOperatorAlertSender;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.core.env.Environment;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

/**
 * local 프로필 그대로(application-local.yml의 필수 값 포함) 앱이 뜨고 미리 보기 주소가 열린다.
 * 테스트에서는 Boot가 Docker Compose를 건너뛰므로 DB는 Testcontainers가 대신한다.
 * 시나리오 전체는 web 모듈의 DevPreviewControllerTest가 확인한다.
 */
@SpringBootTest(
        properties = {
            "gitjoop.schedule.enabled=false", // local은 원래 꺼져 있지만 앱 전체 테스트 규칙대로 명시 (gitjoop-docs#58)
            // 개발자 셸에 RESEND_WEBHOOK_SECRET이 export돼 있어도 "비밀값 없음"을 확인하도록 명시적으로 비운다 (BE-009)
            "gitjoop.secrets.resend-webhook-secret=",
            "gitjoop.secrets.discord-webhook-url="
        }) // BE-031: local은 웹훅 주소 없이 뜬다
@AutoConfigureMockMvc
@ActiveProfiles("local")
@Import(PostgresContainerConfiguration.class)
class LocalProfileApplicationTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    LlmClient llmClient;

    @Autowired
    AnalyzeStep analyzeStep;

    @Autowired
    Environment env;

    @Autowired
    OperatorAlertPort operatorAlerts;

    /** BE-031: local은 DISCORD_WEBHOOK_URL 없이 뜨고 운영자 알림을 파일로 저장한다(디스코드 요청 0건). */
    @Test
    void local에서는_DISCORD_WEBHOOK_URL_없이_파일_운영자_알림이_쓰인다() {
        assertThat(env.getProperty("gitjoop.secrets.discord-webhook-url", "")).isBlank();
        assertThat(operatorAlerts).isInstanceOf(FileOperatorAlertSender.class);
    }

    /** BE-005: local은 ANTHROPIC_API_KEY 없이 뜨고 가짜 LlmClient를 쓴다 (Claude API 요청 0건). */
    @Test
    void local에서는_ANTHROPIC_API_KEY_없이_가짜_LlmClient가_쓰인다() {
        assertThat(llmClient).isInstanceOf(LocalLlmClient.class);
        assertThat(analyzeStep).isInstanceOf(LlmAnalyzeStep.class);
    }

    /**
     * BE-009: local은 웹훅 비밀값 없이 뜨고(application-local.yml에 비밀값 없음), 이때 웹훅 요청은 서명과 상관없이 401이다
     * (01-backend-setup.md §6.2).
     */
    @Test
    void local에서_웹훅_비밀값이_없으면_웹훅_요청은_401이다() throws Exception {
        assertThat(env.getProperty("gitjoop.secrets.resend-webhook-secret", "")).isBlank();
        mvc.perform(post("/webhooks/resend")
                        .header("svix-id", "msg_local")
                        .header("svix-timestamp", String.valueOf(Instant.now().getEpochSecond()))
                        .header("svix-signature", "v1,AAAA")
                        .contentType("application/json")
                        .content("{\"type\":\"email.complained\",\"data\":{}}"))
                .andExpect(status().isUnauthorized());
    }

    /** BE-154: local은 검색 로봇에게 사이트맵을 주지 않는다. */
    @ParameterizedTest
    @ValueSource(strings = {"/sitemap.xml", "/robots.txt"})
    void 사이트맵과_robots_txt는_404다(String path) throws Exception {
        mvc.perform(get(path)).andExpect(status().isNotFound());
        mvc.perform(get("/archive")).andExpect(status().isOk());
    }

    /** BE-148: 운영에서 닫힌 문의 화면이 local에서는 열린다. */
    @ParameterizedTest
    @ValueSource(strings = {"/contact", "/contact/sent"})
    void 문의_화면이_열린다(String path) throws Exception {
        mvc.perform(get(path)).andExpect(status().isOk());
    }

    @ParameterizedTest
    @CsvSource({"pages/home, latest", "pages/archive-detail, full", "mail/daily.html, preview", "mail/daily.txt, full"})
    void 미리_보기_주소가_200이다(String template, String scenario) throws Exception {
        mvc.perform(get("/_dev/preview/" + template).param("scenario", scenario))
                .andExpect(status().isOk());
    }
}
