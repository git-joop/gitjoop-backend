package com.gitjoop.logging;

import static org.assertj.core.api.Assertions.assertThat;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.joran.JoranConfigurator;
import ch.qos.logback.classic.util.LogbackMDCAdapter;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

/**
 * BE-021 수용 기준: {@code app}의 로그 설정({@code logback-spring.xml})이 로그 메시지와 예외 출력(스택 포함)에서
 * 이메일 모양 문자열을 {@code <email>}로 바꿔 찍는다 (02-architecture.md §4.3 안전망).
 *
 * <p>앱 전체 로그 설정을 건드리지 않도록 따로 만든 {@link LoggerContext}에 실제 설정 파일을 읽힌다.
 */
@ExtendWith(OutputCaptureExtension.class)
class EmailMaskingLogConfigTest {

    static final String EMAIL = "someone@example.com";

    /** 구독 폼이 {@code @} 앞에 받는 특수 문자 19개 (점은 빼고). */
    static final String SPECIAL_CHARACTERS = "!#$%&'*+-/=?^_`{|}~";

    LoggerContext context;
    Logger log;

    @BeforeEach
    void configure() throws Exception {
        URL config = getClass().getClassLoader().getResource("logback-spring.xml");
        assertThat(config).as("app의 logback-spring.xml").isNotNull();
        context = configure(config.openStream());
        log = context.getLogger("com.gitjoop.test.EmailMasking");
    }

    private static LoggerContext configure(InputStream config) throws Exception {
        LoggerContext context = new LoggerContext();
        context.setMDCAdapter(new LogbackMDCAdapter());
        JoranConfigurator configurator = new JoranConfigurator();
        configurator.setContext(context);
        try (config) {
            configurator.doConfigure(config);
        }
        return context;
    }

    @AfterEach
    void stop() {
        context.stop();
    }

    @Test
    void 예외_메시지와_스택의_이메일을_가린다(CapturedOutput output) {
        log.error("x", new RuntimeException("Key (email)=(" + EMAIL + ")"));

        assertThat(output.getAll())
                .doesNotContain(EMAIL)
                .contains("Key (email)=(<email>)")
                .contains("java.lang.RuntimeException")
                .contains("\tat com.gitjoop.logging.EmailMaskingLogConfigTest");
    }

    @Test
    void 원인_예외와_로그_메시지의_이메일도_가린다(CapturedOutput output) {
        log.warn(
                "구독자 {} 처리 실패",
                "First.Last+tag@mail.example.co.kr",
                new IllegalStateException(
                        "wrap",
                        new RuntimeException(
                                "ERROR: duplicate key value violates unique constraint. Detail: Key (email)=(" + EMAIL
                                        + ") already exists.")));

        assertThat(output.getAll())
                .doesNotContain(EMAIL)
                .doesNotContain("First.Last+tag@mail.example.co.kr")
                .contains("구독자 <email> 처리 실패")
                .contains("Caused by: java.lang.RuntimeException")
                .contains("Key (email)=(<email>) already exists.");
    }

    @Test
    void 형식은_스프링_부트_기본_콘솔_설정과_같다(CapturedOutput output) throws Exception {
        LoggerContext reference = configure(new ByteArrayInputStream("""
                <configuration>
                  <include resource="org/springframework/boot/logging/logback/defaults.xml"/>
                  <include resource="org/springframework/boot/logging/logback/console-appender.xml"/>
                  <root level="INFO"><appender-ref ref="CONSOLE"/></root>
                </configuration>
                """.getBytes(StandardCharsets.UTF_8)));
        RuntimeException failure = new RuntimeException("boom");
        try {
            log.error("hello", failure);
            reference.getLogger("com.gitjoop.test.EmailMasking").error("hello", failure);
        } finally {
            reference.stop();
        }

        // 시각만 빼면 두 출력(스택 포함)이 같아야 한다.
        String[] halves = output.getOut()
                .replaceAll("\\d{4}-\\d{2}-\\d{2}T\\S+", "<time>")
                .split("(?=<time>)");
        assertThat(halves).hasSize(2);
        assertThat(halves[0])
                .contains(" ERROR ")
                .contains("com.gitjoop.test.EmailMasking")
                .contains(": hello")
                .contains("java.lang.RuntimeException: boom");
        assertThat(halves[0]).isEqualTo(halves[1]);
    }

    @Test
    void 이메일이_아닌_골뱅이는_그대로_둔다(CapturedOutput output) {
        log.info("객체 java.lang.Object@1a2b3c, 레포 @owner/name");

        assertThat(output.getAll()).contains("java.lang.Object@1a2b3c").contains("@owner/name");
    }

    // ── BE-128: 구독 폼이 받는 주소 전체 ─────────────────────────────────

    static Stream<String> 특수_문자가_앞_가운데_뒤에_든_주소() {
        return SPECIAL_CHARACTERS
                .chars()
                .mapToObj(c -> String.valueOf((char) c))
                .flatMap(c -> Stream.of(c + "john", "jo" + c + "hn", "john" + c))
                .map(local -> local + "@example.test");
    }

    @ParameterizedTest
    @MethodSource("특수_문자가_앞_가운데_뒤에_든_주소")
    void 특수_문자가_든_주소도_로그_메시지와_원인_예외에서_전체를_가린다(String email, CapturedOutput output) {
        logDuplicateKey(email);

        assertDuplicateKeyMasked(output);
    }

    @Test
    void 골뱅이_앞이_64자이고_특수_문자가_든_주소도_전체를_가린다(CapturedOutput output) {
        String local = SPECIAL_CHARACTERS + "a".repeat(64 - 2 * SPECIAL_CHARACTERS.length()) + SPECIAL_CHARACTERS;
        assertThat(local).hasSize(64);

        logDuplicateKey(local + "@example.test");

        assertDuplicateKeyMasked(output);
    }

    @Test
    void 주소만_가리고_붙어_있는_한글과_이메일이_아닌_골뱅이는_그대로_둔다(CapturedOutput output) {
        log.info("구독자someone@example.com에게 보냄, 객체 java.lang.Object@1a2b3c, 레포 @owner/name");

        assertThat(output.getAll()).contains(": 구독자<email>에게 보냄, 객체 java.lang.Object@1a2b3c, 레포 @owner/name");
    }

    // ── BE-156: Tomcat이 인코딩을 풀지 않고 찍는 주소 ─────────────────────

    @ParameterizedTest
    @ValueSource(
            strings = {
                "Invalid chunk starting at byte [0] and ending at byte [24] with a value of [=someone%40example.test] ignored",
                "Parameter [%zz] with value [someone%40example.test] has been ignored",
                "Invalid character found in the request target [/subscribe?email=someone%40example.test&q={]"
            })
    void 골뱅이가_인코딩된_주소도_로그_메시지와_원인_예외에서_가린다(String message, CapturedOutput output) {
        log.error(message, new IllegalStateException("wrap", new RuntimeException(message)));

        assertThat(output.getAll()).doesNotContain("someone").doesNotContain("example.test");
        assertThat(output.getAll().lines().filter(line -> line.contains("<email>")))
                .hasSize(2)
                .satisfiesExactly(
                        line -> assertThat(line).contains(" ERROR "),
                        line -> assertThat(line).startsWith("Caused by: java.lang.RuntimeException: "));
    }

    @Test
    void 이메일이_아닌_인코딩된_골뱅이는_그대로_둔다(CapturedOutput output) {
        log.info("주소 /@scope%40x, /%40owner/name, 100%40");

        assertThat(output.getAll()).contains(" : 주소 /@scope%40x, /%40owner/name, 100%40");
    }

    private void logDuplicateKey(String email) {
        log.error(
                "Key (email)=({}) already exists.",
                email,
                new IllegalStateException("wrap", new RuntimeException("Key (email)=(" + email + ") already exists.")));
    }

    private static void assertDuplicateKeyMasked(CapturedOutput output) {
        assertThat(output.getAll())
                .contains(" : Key (email)=(<email>) already exists.")
                .contains("Caused by: java.lang.RuntimeException: Key (email)=(<email>) already exists.")
                .doesNotContain("@example.test");
    }
}
