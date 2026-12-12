package com.gitjoop.mail.alert;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.core.config.CoreConfiguration;
import com.gitjoop.core.port.OperatorAlertPort;
import com.gitjoop.core.testsupport.TestGitjoopProperties;
import com.gitjoop.core.theme.ThemeConfiguration;
import com.gitjoop.core.view.AlertType;
import com.gitjoop.mail.send.MailSendConfiguration;
import java.io.IOException;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.http.client.ClientHttpRequestFactory;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

/**
 * BE-031 수용 기준: local 프로필은 웹훅 주소 없이 뜨고 알림을 {@code {outbox-dir}/{id}.alert.txt}로 저장하며 외부 요청이 없다.
 * local이 아닌 프로필은 주소가 비었거나 {@code http://}이면 시작되지 않는다.
 * BE-035: dev 프로필도 local처럼 주소 없이 뜨고 파일 구현을 쓴다.
 */
class OperatorAlertConfigurationTest {

    @TempDir
    Path outbox;

    private final RestClient.Builder builder = RestClient.builder();
    /** 기대 요청이 없는 가짜 디스코드. 요청이 오면 실패한다. */
    private final MockRestServiceServer discord =
            MockRestServiceServer.bindTo(builder).build();

    private ApplicationContextRunner runner() {
        return new ApplicationContextRunner()
                .withUserConfiguration(
                        CoreConfiguration.class,
                        ThemeConfiguration.class,
                        MailSendConfiguration.class,
                        OperatorAlertConfiguration.class)
                .withBean(RestClient.Builder.class, () -> builder)
                .withPropertyValues(TestGitjoopProperties.REQUIRED)
                .withPropertyValues(
                        "gitjoop.secrets.resend-api-key=test-resend-key", "gitjoop.mail-send.outbox-dir=" + outbox);
    }

    @Test
    void local_프로필은_주소_없이_뜨고_알림을_파일로_저장하며_외부_요청이_없다() {
        runner().withPropertyValues("spring.profiles.active=local").run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context.getBean(OperatorAlertPort.class)).isInstanceOf(FileOperatorAlertSender.class);
            assertThat(context).doesNotHaveBean(DiscordOperatorAlertSender.class);

            context.getBean(OperatorAlertPort.class)
                    .sendAlert(AlertType.COLLECT_FAILED, LocalDate.of(2026, 12, 2), "Trending 수집에 실패했습니다.");

            List<Path> files = files();
            assertThat(files).singleElement().satisfies(file -> {
                assertThat(file.getFileName().toString()).matches("\\d{8}-\\d{6}-\\d{3}-\\d+\\.alert\\.txt");
                assertThat(Files.readString(file, StandardCharsets.UTF_8))
                        .isEqualTo("[깃줍 운영] 수집 실패 12/2\n\nTrending 수집에 실패했습니다.");
            });
            context.getBean(OperatorAlertPort.class).checkConnection(); // BE-061: 파일 구현은 아무것도 하지 않는다
            assertThat(files()).isEqualTo(files);
            discord.verify(); // 외부 요청 없음
        });
    }

    @Test
    void dev_프로필은_주소_없이_뜨고_파일_구현을_쓰며_외부_요청이_없다() {
        runner().withPropertyValues(
                        "spring.profiles.active=dev",
                        "gitjoop.secrets.resend-api-key=", // dev는 Resend 키가 있으면 뜨지 않는다 (BE-035)
                        "gitjoop.secrets.discord-webhook-url=")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context.getBean(OperatorAlertPort.class)).isInstanceOf(FileOperatorAlertSender.class);
                    assertThat(context).doesNotHaveBean(DiscordOperatorAlertSender.class);

                    context.getBean(OperatorAlertPort.class)
                            .sendAlert(AlertType.COLLECT_FAILED, LocalDate.of(2026, 12, 2), "Trending 수집에 실패했습니다.");
                    assertThat(files()).singleElement();
                    discord.verify(); // 외부 요청 없음
                });
    }

    @Test
    void local이_아닌_프로필에서_주소가_비었거나_http면_시작되지_않는다() {
        runner().withPropertyValues("gitjoop.secrets.discord-webhook-url=").run(context -> {
            assertThat(context).hasFailed();
            assertThat(context.getStartupFailure())
                    .rootCause()
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("DISCORD_WEBHOOK_URL");
        });
        runner().run(context -> assertThat(context).hasFailed()); // 값 자체가 없을 때도
        runner().withPropertyValues("gitjoop.secrets.discord-webhook-url=http://discord.test/api/webhooks/1/test")
                .run(context -> {
                    assertThat(context).hasFailed();
                    assertThat(context.getStartupFailure())
                            .rootCause()
                            .hasMessageContaining("https://")
                            .hasMessageNotContaining("discord.test");
                });
    }

    @Test
    void local이_아닌_프로필에서_https_주소면_디스코드_구현을_쓴다() {
        runner().withPropertyValues(TestGitjoopProperties.DISCORD_WEBHOOK_URL).run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context.getBean(OperatorAlertPort.class)).isInstanceOf(DiscordOperatorAlertSender.class);
        });
    }

    private List<Path> files() throws IOException {
        if (!Files.exists(outbox)) {
            return List.of();
        }
        try (Stream<Path> s = Files.list(outbox)) {
            return s.toList();
        }
    }

    @Test
    void 디스코드_구현은_연결_5초_응답_10초_요청_팩토리를_쓰고_받은_빌더는_바꾸지_않는다() {
        runner().withPropertyValues(TestGitjoopProperties.DISCORD_WEBHOOK_URL).run(context -> {
            assertThat(context).hasNotFailed();
            RestClient client =
                    (RestClient) ReflectionTestUtils.getField(context.getBean(OperatorAlertPort.class), "client");
            ClientHttpRequestFactory factory =
                    (ClientHttpRequestFactory) ReflectionTestUtils.getField(client, "clientRequestFactory");
            assertThat(factory).isInstanceOf(JdkClientHttpRequestFactory.class);
            HttpClient httpClient = (HttpClient) ReflectionTestUtils.getField(factory, "httpClient");
            assertThat(httpClient.connectTimeout()).contains(Duration.ofSeconds(5));
            assertThat(ReflectionTestUtils.getField(factory, "readTimeout")).isEqualTo(Duration.ofSeconds(10));
            assertThat(ReflectionTestUtils.getField(builder.build(), "clientRequestFactory"))
                    .isNotSameAs(factory);
        });
    }
}
