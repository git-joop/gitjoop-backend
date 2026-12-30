package com.gitjoop.core.config;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.core.site.SiteViewConfiguration;
import com.gitjoop.core.testsupport.TestGitjoopProperties;
import com.gitjoop.core.view.SiteView;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.Locale;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.context.ConfigurationPropertiesAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.validation.autoconfigure.ValidationAutoConfiguration;

/** 수용 기준: 필수 설정값(public-base-url, 운영자 주소, 보내는 주소)이 빠지면 앱이 시작되지 않는다. */
class GitjoopPropertiesTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(
                    ConfigurationPropertiesAutoConfiguration.class, ValidationAutoConfiguration.class))
            .withUserConfiguration(CoreConfiguration.class, SiteViewConfiguration.class);

    @Test
    void 필수_값이_모두_있으면_시작되고_기본값이_채워진다() {
        runner.withPropertyValues(TestGitjoopProperties.required()).run(context -> {
            assertThat(context).hasNotFailed();
            GitjoopProperties p = context.getBean(GitjoopProperties.class);
            assertThat(p.publicBaseUrl()).isEqualTo("https://gitjoop.test");
            assertThat(p.mail().previewMode()).isTrue();
            assertThat(p.schedule().collectAt()).isEqualTo(LocalTime.of(5, 0));
            assertThat(p.schedule().analyzeDeadline()).isEqualTo(LocalTime.of(7, 50));
            assertThat(p.schedule().sendAt()).isEqualTo(LocalTime.of(8, 0));
            assertThat(p.llm().model()).isEqualTo("claude-opus-5-6");
            assertThat(p.llm().effort()).isEqualTo("high");
            assertThat(p.llm().dailyCostLimitUsd()).isEqualByComparingTo(BigDecimal.valueOf(5));
            assertThat(p.subscription().verificationTtl()).isEqualTo(Duration.ofHours(24));
            assertThat(p.subscription().dailyVerificationMailLimit()).isEqualTo(3);
            assertThat(p.bounce().softBounceDeleteThreshold()).isEqualTo(3);
            assertThat(p.site().name()).isEqualTo("깃줍");

            assertThat(context.getBean(SiteView.class))
                    .isEqualTo(new SiteView("깃줍", "https://gitjoop.test", null, "Resend(Plus Five Five, Inc.)"));
            assertThat(context.getBean(Clock.class).getZone()).isEqualTo(ZoneId.of("Asia/Seoul"));
        });
    }

    static Stream<Arguments> 빠진_필수_값() {
        return Stream.of(
                Arguments.of("publicBaseUrl", TestGitjoopProperties.PUBLIC_BASE_URL),
                Arguments.of("operatorAddress", TestGitjoopProperties.OPERATOR_ADDRESS),
                Arguments.of("fromAddress", TestGitjoopProperties.FROM_ADDRESS));
    }

    @ParameterizedTest(name = "{0} 없음")
    @MethodSource("빠진_필수_값")
    void 필수_값이_빠지면_시작되지_않는다(String field, String missing) {
        String[] others = Arrays.stream(TestGitjoopProperties.required())
                .filter(v -> !v.equals(missing))
                .toArray(String[]::new);
        runner.withPropertyValues(others).run(context -> {
            assertThat(context).hasFailed();
            assertThat(context.getStartupFailure())
                    .rootCause()
                    .hasMessageContaining(field + "': rejected value [null]");
        });
    }

    @Test
    void 빈_문자열도_빠진_것으로_본다() {
        // application.yml은 환경 변수가 없으면 빈 문자열을 넣는다: ${GITJOOP_PUBLIC_BASE_URL:}
        runner.withPropertyValues(
                        TestGitjoopProperties.OPERATOR_ADDRESS,
                        TestGitjoopProperties.FROM_ADDRESS,
                        "gitjoop.public-base-url=")
                .run(context -> assertThat(context).hasFailed());
    }

    @Test
    void 운영자_주소가_이메일_형식이_아니면_시작되지_않는다() {
        runner.withPropertyValues(
                        TestGitjoopProperties.PUBLIC_BASE_URL,
                        TestGitjoopProperties.FROM_ADDRESS,
                        "gitjoop.mail.operator-address=not-an-email")
                .run(context -> assertThat(context).hasFailed());
    }

    @Test
    void 기준_주소_끝의_슬래시는_뗀다() {
        runner.withPropertyValues(
                        TestGitjoopProperties.OPERATOR_ADDRESS,
                        TestGitjoopProperties.FROM_ADDRESS,
                        "gitjoop.public-base-url=https://gitjoop.test/")
                .run(context -> assertThat(
                                context.getBean(GitjoopProperties.class).publicBaseUrl())
                        .isEqualTo("https://gitjoop.test"));
    }

    // ── BE-088: @Value에서 옮긴 칸 (키·기본값은 옮기기 전과 같음) ─────────────

    @Test
    void 분석_발송_레포_정보_설정은_적지_않으면_옮기기_전_기본값이다() {
        runner.withPropertyValues(TestGitjoopProperties.required()).run(context -> {
            GitjoopProperties p = context.getBean(GitjoopProperties.class);
            assertThat(p.analyze().concurrency()).isEqualTo(4);
            assertThat(p.analyze().deadlineEnabled()).isTrue();
            assertThat(p.analyze().cancelGrace()).isEqualTo(Duration.ofSeconds(10));
            assertThat(p.send().maxPerSecond()).isEqualTo(5);
            assertThat(p.send().rateLimitRetries()).isEqualTo(3);
            assertThat(p.repoInfo().batchSize()).isEqualTo(50);
        });
    }

    @Test
    void 분석_발송_레포_정보_설정은_옮기기_전과_같은_키로_읽는다() {
        runner.withPropertyValues(TestGitjoopProperties.required())
                .withPropertyValues(
                        "gitjoop.analyze.concurrency=2",
                        "gitjoop.analyze.deadline-enabled=false",
                        "gitjoop.analyze.cancel-grace=100ms",
                        "gitjoop.send.max-per-second=2",
                        "gitjoop.send.rate-limit-retries=0",
                        "gitjoop.repo-info.batch-size=7")
                .run(context -> {
                    GitjoopProperties p = context.getBean(GitjoopProperties.class);
                    assertThat(p.analyze()).isEqualTo(new GitjoopProperties.Analyze(2, false, Duration.ofMillis(100)));
                    assertThat(p.send()).isEqualTo(new GitjoopProperties.Send(2, 0));
                    assertThat(p.repoInfo()).isEqualTo(new GitjoopProperties.RepoInfo(7));
                });
    }

    @ParameterizedTest(name = "concurrency={0}")
    @ValueSource(ints = {0, -1})
    void 분석_동시_호출_수는_0이나_음수여도_시작된다(int concurrency) {
        시작된다("gitjoop.analyze.concurrency=" + concurrency);
    }

    @Test
    void 초당_발송_수가_1보다_작으면_시작되지_않는다() {
        시작되지_않는다("gitjoop.send.max-per-second", "gitjoop.send.max-per-second=0");
    }

    @Test
    void 레이트_리밋_재시도_수가_음수면_시작되지_않는다() {
        시작되지_않는다("gitjoop.send.rate-limit-retries", "gitjoop.send.rate-limit-retries=-1");
    }

    @Test
    void 레포_정보_묶음_크기가_1보다_작으면_시작되지_않는다() {
        시작되지_않는다("gitjoop.repo-info.batch-size", "gitjoop.repo-info.batch-size=0");
    }

    // ── BE-022: 형식 검사 (01-backend-setup.md §6.1) ─────────────────────────

    private void 시작된다(String... values) {
        runner.withPropertyValues(TestGitjoopProperties.required())
                .withPropertyValues(values)
                .run(context -> assertThat(context).hasNotFailed());
    }

    /** {@code key}는 설정 키(예: {@code gitjoop.mail.from-address}). 실패 메시지가 그 칸을 가리키는지도 본다. */
    private void 시작되지_않는다(String key, String... values) {
        String field = Pattern.compile("-([a-z])")
                .matcher(key.substring("gitjoop.".length()))
                .replaceAll(m -> m.group(1).toUpperCase(Locale.ROOT));
        runner.withPropertyValues(TestGitjoopProperties.required())
                .withPropertyValues(values)
                .run(context -> {
                    assertThat(context).hasFailed();
                    assertThat(context.getStartupFailure()).rootCause().hasMessageContaining("field '" + field + "'");
                });
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(
            strings = {
                "https://gitjoop.example.com",
                "http://localhost:8080",
                "http://127.0.0.1:8080",
                "http://localhost",
                "https://gitjoop.example.com/sub"
            })
    void 기준_주소가_https이거나_localhost의_http면_시작된다(String url) {
        시작된다("gitjoop.public-base-url=" + url);
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(
            strings = {
                "gitjoop.example.com",
                "http://gitjoop.example.com",
                "http://localhost.example.com",
                "ftp://gitjoop.example.com",
                "https://"
            })
    void 기준_주소가_https가_아니면_시작되지_않는다(String url) {
        시작되지_않는다("gitjoop.public-base-url", "gitjoop.public-base-url=" + url);
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(
            strings = {
                "깃줍 <noreply@gitjoop.example.com>",
                "noreply@gitjoop.example.com",
                "\"줍더지 (깃줍)\" <noreply@gitjoop.com>"
            })
    void 보내는_주소가_주소_또는_이름과_주소면_시작된다(String from) {
        시작된다("gitjoop.mail.from-address=" + from);
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(
            strings = {
                "noreply",
                "깃줍",
                "<noreply@gitjoop.example.com>",
                "깃줍 noreply@gitjoop.example.com",
                "깃줍 <noreply>"
            })
    void 보내는_주소_형식이_아니면_시작되지_않는다(String from) {
        시작되지_않는다("gitjoop.mail.from-address", "gitjoop.mail.from-address=" + from);
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"low", "medium", "high", "xhigh", "max"})
    void effort가_허용된_값이면_시작된다(String effort) {
        시작된다("gitjoop.llm.effort=" + effort);
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"hgih", "HIGH", "minimal", ""})
    void effort가_허용된_값이_아니면_시작되지_않는다(String effort) {
        시작되지_않는다("gitjoop.llm.effort", "gitjoop.llm.effort=" + effort);
    }

    @Test
    void 인증_만료가_0이거나_음수면_시작되지_않는다() {
        시작되지_않는다("gitjoop.subscription.verification-ttl", "gitjoop.subscription.verification-ttl=0s");
        시작되지_않는다("gitjoop.subscription.verification-ttl", "gitjoop.subscription.verification-ttl=-1h");
        시작된다("gitjoop.subscription.verification-ttl=1s");
    }

    @Test
    void 하루_인증_메일_수와_일시_반송_기준은_1_이상이어야_한다() {
        시작되지_않는다(
                "gitjoop.subscription.daily-verification-mail-limit",
                "gitjoop.subscription.daily-verification-mail-limit=0");
        시작되지_않는다("gitjoop.bounce.soft-bounce-delete-threshold", "gitjoop.bounce.soft-bounce-delete-threshold=0");
        시작된다("gitjoop.subscription.daily-verification-mail-limit=1", "gitjoop.bounce.soft-bounce-delete-threshold=1");
    }

    @Test
    void 단가와_비용_한도는_0_이상이어야_한다() {
        시작되지_않는다("gitjoop.llm.input-price-per-mtok", "gitjoop.llm.input-price-per-mtok=-0.01");
        시작되지_않는다("gitjoop.llm.output-price-per-mtok", "gitjoop.llm.output-price-per-mtok=-1");
        시작되지_않는다("gitjoop.llm.daily-cost-limit-usd", "gitjoop.llm.daily-cost-limit-usd=-1");
        시작된다(
                "gitjoop.llm.input-price-per-mtok=0",
                "gitjoop.llm.output-price-per-mtok=0",
                "gitjoop.llm.daily-cost-limit-usd=0");
    }

    // ── BE-155: 네이버 소유 확인 값 (01-backend-setup.md §6.1, DEC-64) ──────────

    @ParameterizedTest(name = "[{0}]")
    @ValueSource(strings = {"", "   "})
    void 네이버_확인_값이_비었거나_공백이면_시작되고_null이다(String value) {
        runner.withPropertyValues(TestGitjoopProperties.required())
                .withPropertyValues("gitjoop.site.naver-verification=" + value)
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context.getBean(GitjoopProperties.class).site().naverVerification())
                            .isNull();
                });
        assertThat(new GitjoopProperties.Site("깃줍", null, "수탁자", value).naverVerification())
                .isNull();
    }

    @Test
    void 네이버_확인_값은_영문_숫자_붙임표_밑줄이면_그대로_읽는다() {
        runner.withPropertyValues(TestGitjoopProperties.required())
                .withPropertyValues("gitjoop.site.naver-verification=test-Naver_09")
                .run(context -> assertThat(
                                context.getBean(GitjoopProperties.class).site().naverVerification())
                        .isEqualTo("test-Naver_09"));
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"test\"value", "<meta>", "test value", "test.value", "네이버", "test/value"})
    void 네이버_확인_값에_다른_글자가_있으면_시작되지_않는다(String value) {
        시작되지_않는다("gitjoop.site.naver-verification", "gitjoop.site.naver-verification=" + value);
    }

    // ── BE-106: 거절 시 다시 요청할 모델 (01-backend-setup.md §6.1, DEC-45) ──────

    @Test
    void 다시_요청_모델과_단가의_기본값은_Opus_4_8과_5_25다() {
        runner.withPropertyValues(TestGitjoopProperties.required()).run(context -> {
            assertThat(context).hasNotFailed();
            GitjoopProperties.Llm llm = context.getBean(GitjoopProperties.class).llm();
            assertThat(llm.fallbackModel()).isEqualTo("claude-opus-4-8");
            assertThat(llm.fallbackInputPricePerMtok()).isEqualByComparingTo(BigDecimal.valueOf(5));
            assertThat(llm.fallbackOutputPricePerMtok()).isEqualByComparingTo(BigDecimal.valueOf(25));
        });
    }

    @Test
    void 다시_요청_모델이_비었으면_시작되지_않는다() {
        시작되지_않는다("gitjoop.llm.fallback-model", "gitjoop.llm.fallback-model=");
        시작되지_않는다("gitjoop.llm.fallback-model", "gitjoop.llm.fallback-model=  ");
    }

    @Test
    void 다시_요청_모델이_주_모델과_같으면_시작되지_않는다() {
        runner.withPropertyValues(TestGitjoopProperties.required())
                .withPropertyValues("gitjoop.llm.model=claude-opus-4-8", "gitjoop.llm.fallback-model=claude-opus-4-8")
                .run(context -> {
                    assertThat(context).hasFailed();
                    assertThat(context.getStartupFailure())
                            .rootCause()
                            .hasMessageContaining("fallbackModelDifferent")
                            .hasMessageContaining("주 모델(model)과 달라야 합니다");
                });
        시작된다("gitjoop.llm.model=claude-opus-4-8", "gitjoop.llm.fallback-model=claude-opus-4-7");
    }

    @Test
    void 다시_요청_모델의_단가도_0_이상이어야_한다() {
        시작되지_않는다("gitjoop.llm.fallback-input-price-per-mtok", "gitjoop.llm.fallback-input-price-per-mtok=-0.01");
        시작되지_않는다("gitjoop.llm.fallback-output-price-per-mtok", "gitjoop.llm.fallback-output-price-per-mtok=-1");
        시작된다("gitjoop.llm.fallback-input-price-per-mtok=0", "gitjoop.llm.fallback-output-price-per-mtok=0");
    }

    // ── BE-022: 비밀값 toString (01-backend-setup.md §6.1) ───────────────────

    @Test
    void 비밀값_toString은_값_대신_설정_여부만_보여_준다() {
        var secrets = new GitjoopProperties.Secrets(
                "ghp_FAKE_TOKEN_123", "sk-ant-FAKE-456", "", null, "https://discord.test/api/webhooks/1/FAKE");

        String text = secrets.toString();

        assertThat(text).doesNotContain("ghp_FAKE_TOKEN_123", "sk-ant-FAKE-456", "discord.test");
        assertThat(text)
                .isEqualTo("Secrets[githubToken=***, anthropicApiKey=***, resendApiKey=(없음),"
                        + " resendWebhookSecret=(없음), discordWebhookUrl=***]");
    }

    /** BE-053(C-5 ①): "비밀값을 더하면 toString()에도 더한다"를 테스트로 옮김. 칸을 더하고 toString을 고치지 않으면 실패한다. */
    @Test
    void 비밀값_toString은_모든_칸을_가린다() throws Exception {
        var components = GitjoopProperties.Secrets.class.getRecordComponents();
        Object[] values = new Object[components.length];
        Class<?>[] types = new Class<?>[components.length];
        for (int n = 0; n < components.length; n++) {
            values[n] = "secret-value-" + n;
            types[n] = components[n].getType();
        }
        var secrets =
                GitjoopProperties.Secrets.class.getDeclaredConstructor(types).newInstance(values);

        String text = secrets.toString();

        for (int n = 0; n < components.length; n++) {
            assertThat(text).contains(components[n].getName() + "=***").doesNotContain("secret-value-" + n);
        }
    }

    @Test
    void 설정_객체_전체의_toString에도_비밀값이_찍히지_않는다() {
        runner.withPropertyValues(TestGitjoopProperties.required())
                .withPropertyValues(TestGitjoopProperties.secrets())
                .run(context -> {
                    String text = context.getBean(GitjoopProperties.class).toString();
                    assertThat(text)
                            .doesNotContain(
                                    "test-resend-key",
                                    "test-github-token",
                                    "test-anthropic-key",
                                    TestGitjoopProperties.RESEND_WEBHOOK_SECRET_VALUE,
                                    TestGitjoopProperties.DISCORD_WEBHOOK_URL_VALUE);
                    assertThat(text).contains("githubToken=***");
                });
    }
}
