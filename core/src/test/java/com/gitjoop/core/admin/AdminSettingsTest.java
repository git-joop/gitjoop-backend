package com.gitjoop.core.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import com.gitjoop.core.config.CoreConfiguration;
import com.gitjoop.core.config.GitjoopProperties;
import com.gitjoop.core.config.RunEnvironment;
import com.gitjoop.core.inquiry.InquiryAdminService;
import com.gitjoop.core.testsupport.TestGitjoopProperties;
import com.gitjoop.core.view.admin.AdminHeaderView;
import com.gitjoop.core.view.admin.AdminSecretView;
import com.gitjoop.core.view.admin.AdminSettingsView;
import java.lang.reflect.RecordComponent;
import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;
import org.springframework.mock.env.MockEnvironment;

/**
 * BE-039 수용 기준: A5 설정 확인의 비밀값은 들어 있는지만 담고, 배치 실행 확인은 운영·미리보기 모드 꺼짐일 때만이다.
 * DB를 읽지 않는 메서드라 리포지토리 없이 만든다.
 */
class AdminSettingsTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-03T00:00:00Z"), CoreConfiguration.ZONE);

    private static GitjoopProperties properties(Map<String, String> extra) {
        Map<String, String> values = TestGitjoopProperties.asMap(TestGitjoopProperties.required());
        values.putAll(extra);
        return new Binder(new MapConfigurationPropertySource(values))
                .bind("gitjoop", GitjoopProperties.class)
                .get();
    }

    private static AdminQueryService service(GitjoopProperties properties, RunEnvironment env, MockEnvironment spring) {
        return new AdminQueryService(
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                mock(InquiryAdminService.class),
                properties,
                env,
                spring,
                CLOCK);
    }

    @Test
    void 비밀값은_있으면_present이고_DTO_어디에도_값이_없다() {
        GitjoopProperties props = properties(TestGitjoopProperties.asMap(TestGitjoopProperties.secrets()));
        AdminSettingsView settings =
                service(props, RunEnvironment.PRODUCTION, new MockEnvironment()).settings();

        assertThat(settings.secrets())
                .extracting(AdminSecretView::name)
                .containsExactly(
                        "GITHUB_TOKEN",
                        "ANTHROPIC_API_KEY",
                        "RESEND_API_KEY",
                        "RESEND_WEBHOOK_SECRET",
                        "DISCORD_WEBHOOK_URL");
        assertThat(settings.secrets()).allSatisfy(s -> assertThat(s.present()).isTrue());

        GitjoopProperties.Secrets s = props.secrets();
        String text = settings.toString() + settings.secrets();
        for (String secret : new String[] {
            s.githubToken(), s.anthropicApiKey(), s.resendApiKey(), s.resendWebhookSecret(), s.discordWebhookUrl()
        }) {
            assertThat(secret).isNotBlank();
            assertThat(text).doesNotContain(secret);
            for (var component : AdminSettingsView.class.getRecordComponents()) {
                assertThat(String.valueOf(invoke(component, settings))).doesNotContain(secret);
            }
        }
    }

    private static Object invoke(RecordComponent component, Object target) {
        try {
            return component.getAccessor().invoke(target);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    @Test
    void 비밀값이_없거나_비었으면_present가_아니다() {
        GitjoopProperties props =
                properties(Map.of("gitjoop.secrets.github-token", "  ", "gitjoop.secrets.anthropic-api-key", "x"));
        AdminSettingsView settings = service(props, RunEnvironment.DEVELOPMENT, new MockEnvironment())
                .settings();

        assertThat(settings.secrets())
                .extracting(AdminSecretView::present)
                .containsExactly(false, true, false, false, false);
    }

    @Test
    void 설정값을_보여_주고_스케줄러와_마감은_기본_켜짐이다() {
        AdminSettingsView settings = service(properties(Map.of()), RunEnvironment.DEVELOPMENT, new MockEnvironment())
                .settings();

        assertThat(settings.environmentLabel()).isEqualTo("개발");
        assertThat(settings.previewMode()).isTrue();
        assertThat(settings.llmModel()).isEqualTo("claude-opus-5-6");
        assertThat(settings.llmEffort()).isEqualTo("high");
        assertThat(settings.dailyCostLimit()).isEqualTo("$5.00");
        assertThat(settings.scheduleEnabled()).isTrue();
        assertThat(settings.deadlineEnabled()).isTrue();
        assertThat(settings.publicBaseUrl()).isEqualTo(TestGitjoopProperties.PUBLIC_BASE_URL_VALUE);
        assertThat(settings.operatorAddress()).isEqualTo(TestGitjoopProperties.OPERATOR_ADDRESS_VALUE);
    }

    /** BE-107 수용 기준: A5 모델에 다시 요청 모델(기본 설정 claude-opus-4-8)이 들어간다 (DEC-45). */
    @Test
    void 다시_요청_모델은_기본_설정값이다() {
        AdminSettingsView settings = service(properties(Map.of()), RunEnvironment.DEVELOPMENT, new MockEnvironment())
                .settings();

        assertThat(settings.llmFallbackModel()).isEqualTo("claude-opus-4-8");
    }

    @Test
    void 다시_요청_모델은_설정을_따른다() {
        AdminSettingsView settings = service(
                        properties(Map.of("gitjoop.llm.fallback-model", "claude-test-fallback")),
                        RunEnvironment.DEVELOPMENT,
                        new MockEnvironment())
                .settings();

        assertThat(settings.llmFallbackModel()).isEqualTo("claude-test-fallback");
    }

    @Test
    void 스케줄러와_마감_설정을_읽는다() {
        MockEnvironment spring = new MockEnvironment()
                .withProperty("gitjoop.schedule.enabled", "false")
                .withProperty("gitjoop.analyze.deadline-enabled", "false");
        AdminSettingsView settings = service(
                        properties(Map.of(
                                "gitjoop.llm.daily-cost-limit-usd", "1.5", "gitjoop.mail.preview-mode", "false")),
                        RunEnvironment.LOCAL,
                        spring)
                .settings();

        assertThat(settings.scheduleEnabled()).isFalse();
        assertThat(settings.deadlineEnabled()).isFalse();
        assertThat(settings.dailyCostLimit()).isEqualTo("$1.50");
        assertThat(settings.previewMode()).isFalse();
    }

    @ParameterizedTest(name = "{0}, previewMode={1} → {2}")
    @CsvSource({
        "PRODUCTION, false, true",
        "PRODUCTION, true, false",
        "DEVELOPMENT, false, false",
        "DEVELOPMENT, true, false",
        "LOCAL, false, false",
        "LOCAL, true, false"
    })
    void 배치_실행_확인은_운영이고_미리보기_모드가_꺼졌을_때만이다(RunEnvironment env, boolean previewMode, boolean expected) {
        GitjoopProperties props = properties(Map.of("gitjoop.mail.preview-mode", String.valueOf(previewMode)));

        assertThat(service(props, env, new MockEnvironment()).batchNeedsConfirmation())
                .isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource({"PRODUCTION, 운영, true", "DEVELOPMENT, 개발, false", "LOCAL, 로컬, false"})
    void 공통_머리는_실행_환경을_보여_준다(RunEnvironment env, String label, boolean production) {
        AdminHeaderView header =
                service(properties(Map.of()), env, new MockEnvironment()).header();

        assertThat(header).isEqualTo(new AdminHeaderView(env, label, production, null));
    }
}
