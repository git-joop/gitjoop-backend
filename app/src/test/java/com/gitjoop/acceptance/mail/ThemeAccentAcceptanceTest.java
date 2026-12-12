package com.gitjoop.acceptance.mail;

import static com.gitjoop.acceptance.mail.ThemeAccentAssertions.assertMailUsesAccent;
import static com.gitjoop.acceptance.mail.ThemeAccentAssertions.assertVerifyMailUsesAccent;
import static com.gitjoop.acceptance.mail.ThemeAccentAssertions.assertWebUsesAccent;
import static com.gitjoop.acceptance.mail.ThemeAccentAssertions.lightAccent;
import static com.gitjoop.acceptance.mail.ThemeAccentAssertions.realThemeYaml;
import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.mail.send.OutgoingMail;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

/**
 * TE-008: {@code theme.yml}의 {@code accent}를 바꾸면 웹과 메일의 {@code accent} 사용 요소 색이 함께 바뀐다 (DEC-19,
 * 03-frontend-stack.md §3 수용 기준).
 *
 * <p>테마는 앱 시작 때 한 번 읽으므로(ThemeConfiguration) "바꾸고 다시 시작"을 두 앱 컨텍스트로 확인한다.
 * <ol>
 *   <li>바꾸기 전: 공용 인수 테스트 컨텍스트(실제 {@code theme.yml}). 웹·메일 모두 원래 accent.</li>
 *   <li>바꾼 뒤({@link ThemeAccentChangedAcceptanceTest}): 실제 {@code theme.yml}에서 {@code colors.light.accent} 값 하나만 바꾼 임시
 *       파일을 {@code gitjoop.theme.location}으로 넘겨 앱을 새로 띄운다. 웹·메일 모두 새 accent이고 원래 값은 없다.</li>
 * </ol>
 * 두 번째는 설정이 달라 앱(과 DB 컨테이너)을 한 번 더 띄운다. 이 클래스만 그렇다.
 */
class ThemeAccentAcceptanceTest extends MailAcceptanceSupport {

    static final String ORIGINAL = lightAccent(realThemeYaml());
    /** 바꿀 값. 실제 테마의 어떤 색과도 겹치지 않는 값. */
    static final String CHANGED = "#0b6e4f";

    @Test
    void DEC19_바꾸기_전_웹과_메일의_accent_요소는_theme_yml의_accent_색이다() throws Exception {
        assertThat(realThemeYaml()).doesNotContainIgnoringCase(CHANGED);
        prepareDay(true);

        OutgoingMail mail = sendDailyMail();

        assertWebUsesAccent(mvc, ORIGINAL, CHANGED);
        assertMailUsesAccent(mail, ORIGINAL, CHANGED);
        assertVerifyMailUsesAccent(sendVerificationMail("accent-verify@example.com"), ORIGINAL, CHANGED);
    }

    private static Path changedThemeFile;

    /** 실제 theme.yml에서 colors.light.accent만 바꾼 임시 파일 (한 번만 만든다). */
    static synchronized Path changedThemeFile() {
        if (changedThemeFile == null) {
            String original = realThemeYaml();
            String changed = ThemeAccentAssertions.withLightAccent(original, CHANGED);
            assertThat(changed).isNotEqualTo(original);
            try {
                Path file = Files.createTempFile("gitjoop-theme-accent-", ".yml");
                file.toFile().deleteOnExit();
                Files.writeString(file, changed, StandardCharsets.UTF_8);
                changedThemeFile = file;
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
        return changedThemeFile;
    }
}
