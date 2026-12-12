package com.gitjoop.mail.send;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.gitjoop.core.config.CoreConfiguration;
import com.gitjoop.core.port.VerificationMailPort;
import com.gitjoop.core.sample.DigestSamples;
import com.gitjoop.core.site.SiteViewConfiguration;
import com.gitjoop.core.subscription.SubscriberRepository;
import com.gitjoop.core.testsupport.TestGitjoopProperties;
import com.gitjoop.core.theme.ThemeConfiguration;
import com.gitjoop.mail.render.MailContentRenderer;
import com.gitjoop.mail.render.MailTemplateRenderer;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

/**
 * 수용 기준:
 * - local 프로필에서는 메일이 파일로 저장되고 Resend를 부르지 않는다.
 * - local이 아닌 프로필에서 RESEND_API_KEY가 비어 있으면 앱(컨텍스트)이 시작되지 않는다.
 * - BE-035: dev 프로필은 파일로 저장하고, RESEND_API_KEY에 값이 있으면 시작되지 않는다(메시지에 키 값 없음).
 */
class MailSendConfigurationTest {

    @TempDir
    Path outbox;

    private final RestClient.Builder resendBuilder = RestClient.builder();
    /** 기대 요청이 없는 가짜 Resend. 요청이 오면 실패한다. */
    private final MockRestServiceServer resend =
            MockRestServiceServer.bindTo(resendBuilder).build();

    private ApplicationContextRunner runner() {
        SubscriberRepository subscribers = mock(SubscriberRepository.class);
        when(subscribers.findByUnsubscribeToken(anyString())).thenReturn(Optional.empty());
        return new ApplicationContextRunner()
                .withUserConfiguration(
                        CoreConfiguration.class,
                        SiteViewConfiguration.class,
                        ThemeConfiguration.class,
                        MailSendConfiguration.class,
                        MailTemplateRenderer.class,
                        MailContentRenderer.class,
                        DailyMailService.class,
                        VerificationMailSender.class)
                .withBean(SubscriberRepository.class, () -> subscribers)
                .withBean(RestClient.Builder.class, () -> resendBuilder)
                .withPropertyValues(TestGitjoopProperties.required())
                .withPropertyValues("gitjoop.mail-send.outbox-dir=" + outbox);
    }

    @Test
    void local_프로필은_파일로_저장하고_Resend를_부르지_않는다() {
        runner().withPropertyValues("spring.profiles.active=local").run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context.getBean(MailSender.class)).isInstanceOf(FileMailSender.class);
            assertThat(context).doesNotHaveBean(ResendMailSender.class);

            DigestSamples samples = new DigestSamples("https://gitjoop.test");
            context.getBean(DailyMailService.class).sendPreview(samples.digestPreview());
            context.getBean(DailyMailService.class).sendToSubscriber(samples.digestFull(), "r@example.com", "t");
            context.getBean(VerificationMailPort.class)
                    .sendVerificationMail("n@example.com", "https://gitjoop.test/subscribe/verify?token=v");

            assertThat(files("*.meta.txt")).hasSize(3);
            assertThat(files("*.html")).hasSize(3);
            assertThat(files("*.txt")).hasSize(6); // .txt 3 + .meta.txt 3 (운영자 알림은 메일이 아님, BE-031)
            resend.verify(); // Resend 요청 없음
        });
    }

    @Test
    void local이_아닌_프로필에서_RESEND_API_KEY가_비어_있으면_시작되지_않는다() {
        runner().withPropertyValues("gitjoop.secrets.resend-api-key=").run(context -> {
            assertThat(context).hasFailed();
            assertThat(context.getStartupFailure())
                    .rootCause()
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("RESEND_API_KEY");
        });
        runner().run(context -> assertThat(context).hasFailed()); // 값 자체가 없을 때도
    }

    @Test
    void local이_아닌_프로필에서_키가_있으면_Resend로_보낸다() {
        runner().withPropertyValues("gitjoop.secrets.resend-api-key=re_test").run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context.getBean(MailSender.class)).isInstanceOf(ResendMailSender.class);
        });
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   "})
    void dev_프로필은_키가_비었으면_파일로_저장하고_Resend를_부르지_않는다(String key) {
        runner().withPropertyValues("spring.profiles.active=dev", "gitjoop.secrets.resend-api-key=" + key)
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context.getBean(MailSender.class)).isInstanceOf(FileMailSender.class);
                    assertThat(context).doesNotHaveBean(ResendMailSender.class);

                    context.getBean(DailyMailService.class)
                            .sendPreview(new DigestSamples("https://gitjoop.test").digestPreview());
                    assertThat(files("*.meta.txt")).hasSize(1);
                    resend.verify(); // Resend 요청 없음
                });
        runner().withPropertyValues("spring.profiles.active=dev") // 값 자체가 없을 때도
                .run(context -> assertThat(context.getBean(MailSender.class)).isInstanceOf(FileMailSender.class));
    }

    @Test
    void dev_프로필에서_RESEND_API_KEY에_값이_있으면_시작되지_않고_메시지에_키가_없다() {
        runner().withPropertyValues("spring.profiles.active=dev", "gitjoop.secrets.resend-api-key=re_dev_secret_123")
                .run(context -> {
                    assertThat(context).hasFailed();
                    assertThat(context.getStartupFailure())
                            .rootCause()
                            .isInstanceOf(IllegalStateException.class)
                            .hasMessageContaining("RESEND_API_KEY")
                            .hasMessageNotContaining("re_dev_secret_123");
                });
    }

    @Test
    void local_프로필은_RESEND_API_KEY에_값이_있어도_뜬다() {
        runner().withPropertyValues("spring.profiles.active=local", "gitjoop.secrets.resend-api-key=re_test")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context.getBean(MailSender.class)).isInstanceOf(FileMailSender.class);
                });
    }

    private Stream<Path> files(String glob) throws IOException {
        List<Path> result = new ArrayList<>();
        try (var stream = Files.newDirectoryStream(outbox, glob)) {
            stream.forEach(result::add);
        }
        return result.stream();
    }
}
