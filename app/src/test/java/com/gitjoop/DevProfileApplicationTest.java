package com.gitjoop;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.gitjoop.batch.collect.JsoupTrendingClient;
import com.gitjoop.batch.collect.TrendingClient;
import com.gitjoop.batch.detail.GitHubClient;
import com.gitjoop.batch.llm.AnthropicLlmClient;
import com.gitjoop.batch.llm.LlmClient;
import com.gitjoop.batch.schedule.DailyBatchScheduler;
import com.gitjoop.batch.schedule.LocalBatchCommand;
import com.gitjoop.core.config.RunEnvironment;
import com.gitjoop.core.port.OperatorAlertPort;
import com.gitjoop.core.testsupport.PostgresContainerConfiguration;
import com.gitjoop.core.testsupport.TestGitjoopProperties;
import com.gitjoop.mail.alert.FileOperatorAlertSender;
import com.gitjoop.mail.bounce.ResendWebhookVerifier;
import com.gitjoop.mail.send.FileMailSender;
import com.gitjoop.mail.send.MailSender;
import com.gitjoop.web.devpreview.DevPreviewController;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Import;
import org.springframework.core.env.Environment;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * BE-035 수용 기준: {@code dev} 프로필(개발 컨테이너, DEC-28)은 필수 설정 + {@code GITHUB_TOKEN}·{@code ANTHROPIC_API_KEY}만으로
 * 뜨고, 수집·GitHub·Claude는 실제 구현, 메일·운영자 알림은 파일 구현을 쓴다. 스케줄러·관리용 명령·미리 보기는 없고
 * 07:50 마감은 꺼져 있다. {@code RESEND_API_KEY}에 값이 있거나 {@code GITHUB_TOKEN}이 비면 뜨지 않는다
 * (01-backend-setup.md §11.1).
 *
 * <p>{@code gitjoop.schedule.enabled}는 일부러 넘기지 않는다: {@code application-dev.yml}이 끄는지를 확인한다.
 * Resend·웹훅·디스코드 비밀값은 개발자 셸에 export돼 있어도 "비어 있음"을 확인하도록 명시적으로 비운다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("dev")
@Import(PostgresContainerConfiguration.class)
class DevProfileApplicationTest {

    /** dev 앱에 넘기는 값: 필수 값 3개 + GitHub·Anthropic 가짜 키. Resend·웹훅·디스코드는 비운다. */
    private static Map<String, String> devProperties() {
        Map<String, String> properties = TestGitjoopProperties.asMap(TestGitjoopProperties.required());
        properties.putAll(TestGitjoopProperties.asMap(
                TestGitjoopProperties.GITHUB_TOKEN, TestGitjoopProperties.ANTHROPIC_API_KEY));
        properties.put("gitjoop.secrets.resend-api-key", "");
        properties.put("gitjoop.secrets.resend-webhook-secret", "");
        properties.put("gitjoop.secrets.discord-webhook-url", "");
        return properties;
    }

    @DynamicPropertySource
    static void gitjoopProperties(DynamicPropertyRegistry registry) {
        devProperties().forEach((key, value) -> registry.add(key, () -> value));
    }

    @Autowired
    ApplicationContext context;

    @Autowired
    Environment env;

    @Autowired
    PostgreSQLContainer postgres;

    @Autowired
    MockMvc mvc;

    /** BE-154: 개발 앱은 검색 로봇에게 사이트맵을 주지 않는다. */
    @ParameterizedTest
    @ValueSource(strings = {"/sitemap.xml", "/robots.txt"})
    void 사이트맵과_robots_txt는_404다(String path) throws Exception {
        mvc.perform(get(path)).andExpect(status().isNotFound());
        mvc.perform(get("/archive")).andExpect(status().isOk());
    }

    /** BE-148: 운영에서 닫힌 문의 화면이 개발 앱에서는 열린다. */
    @ParameterizedTest
    @ValueSource(strings = {"/contact", "/contact/sent"})
    void 문의_화면이_열린다(String path) throws Exception {
        mvc.perform(get(path)).andExpect(status().isOk());
    }

    @Test
    void 필수_값과_GitHub_Anthropic_키만으로_뜬다() {
        assertThat(env.getActiveProfiles()).containsExactly("dev");
        for (String key : List.of(
                "gitjoop.secrets.resend-api-key",
                "gitjoop.secrets.resend-webhook-secret",
                "gitjoop.secrets.discord-webhook-url")) {
            assertThat(env.getProperty(key, "")).as(key).isBlank();
        }
    }

    @Test
    void 메일과_운영자_알림은_파일_구현_수집_GitHub_Claude는_실제_구현이다() {
        assertThat(context.getBean(MailSender.class)).isInstanceOf(FileMailSender.class);
        assertThat(context.getBean(OperatorAlertPort.class)).isInstanceOf(FileOperatorAlertSender.class);
        assertThat(context.getBean(TrendingClient.class)).isInstanceOf(JsoupTrendingClient.class);
        // RestGitHubClient는 패키지 안 클래스라 이름으로 본다
        assertThat(context.getBean(GitHubClient.class).getClass().getSimpleName())
                .isEqualTo("RestGitHubClient");
        assertThat(context.getBean(LlmClient.class)).isInstanceOf(AnthropicLlmClient.class);
        // 웹훅 서명 검증도 local과 같다: 비밀값이 비어 모든 요청을 거절한다
        assertThat(context.getBean(ResendWebhookVerifier.class).enabled()).isFalse();
    }

    /** 시작 중 외부 요청을 낼 수 있는 것은 스케줄러 tick과 시작 때 도는 명령뿐이다. dev에는 둘 다 없다. */
    @Test
    void 스케줄러_관리용_명령_미리_보기가_없고_마감이_꺼져_있다() {
        assertThat(context.getBeansOfType(DailyBatchScheduler.class)).isEmpty();
        assertThat(context.getBeansOfType(LocalBatchCommand.class)).isEmpty();
        assertThat(context.getBeansOfType(DevPreviewController.class)).isEmpty();
        assertThat(context.getBeansOfType(ApplicationRunner.class)).isEmpty();
        assertThat(context.getBeansOfType(CommandLineRunner.class)).isEmpty();
        assertThat(env.getProperty("gitjoop.schedule.enabled", Boolean.class)).isFalse();
        assertThat(env.getProperty("gitjoop.analyze.deadline-enabled", Boolean.class))
                .isFalse();
    }

    @Test
    void 실행_환경은_개발이다() {
        RunEnvironment environment = context.getBean(RunEnvironment.class);
        assertThat(environment).isEqualTo(RunEnvironment.DEVELOPMENT);
        assertThat(environment.label()).isEqualTo("개발");
    }

    @Test
    void RESEND_API_KEY에_값이_있으면_뜨지_않고_오류에_그_값이_없다() {
        String key = "re_dev_must_not_leak_42";
        Throwable thrown = catchThrowable(() -> startDev(with("gitjoop.secrets.resend-api-key", key)));

        assertThat(thrown).isNotNull();
        assertThat(thrown).rootCause().isInstanceOf(IllegalStateException.class).hasMessageContaining("RESEND_API_KEY");
        assertThat(stackTrace(thrown)).doesNotContain(key);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   "})
    void RESEND_API_KEY가_공백뿐이면_빈_값으로_보고_뜬다(String key) {
        startDev(with("gitjoop.secrets.resend-api-key", key));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   "})
    void GITHUB_TOKEN이_비면_뜨지_않는다(String token) {
        Throwable thrown = catchThrowable(() -> startDev(with("gitjoop.secrets.github-token", token)));

        assertThat(thrown).rootCause().isInstanceOf(IllegalStateException.class).hasMessageContaining("GITHUB_TOKEN");
    }

    private static Map<String, String> with(String key, String value) {
        Map<String, String> properties = new LinkedHashMap<>(devProperties());
        assertThat(properties).containsKey(key);
        properties.put(key, value);
        return properties;
    }

    /** 같은 DB로 dev 프로필 앱을 하나 더 띄웠다가 닫는다(웹 서버 없이). */
    private void startDev(Map<String, String> properties) {
        List<String> args = new ArrayList<>(List.of(
                "--spring.profiles.active=dev",
                "--spring.datasource.url=" + postgres.getJdbcUrl(),
                "--spring.datasource.username=" + postgres.getUsername(),
                "--spring.datasource.password=" + postgres.getPassword()));
        args.addAll(List.of(TestGitjoopProperties.asArgs(properties)));
        new SpringApplicationBuilder(GitjoopApplication.class)
                .web(WebApplicationType.NONE)
                .run(args.toArray(String[]::new))
                .close();
    }

    private static String stackTrace(Throwable thrown) {
        StringWriter out = new StringWriter();
        thrown.printStackTrace(new PrintWriter(out));
        return out.toString();
    }
}
