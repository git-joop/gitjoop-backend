package com.gitjoop.acceptance.mail;

import static com.gitjoop.acceptance.mail.ThemeAccentAcceptanceTest.CHANGED;
import static com.gitjoop.acceptance.mail.ThemeAccentAcceptanceTest.ORIGINAL;
import static com.gitjoop.acceptance.mail.ThemeAccentAssertions.assertMailUsesAccent;
import static com.gitjoop.acceptance.mail.ThemeAccentAssertions.assertVerifyMailUsesAccent;
import static com.gitjoop.acceptance.mail.ThemeAccentAssertions.assertWebUsesAccent;

import com.gitjoop.mail.send.OutgoingMail;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * TE-008 DEC-19 (바꾼 뒤): 실제 {@code theme.yml}에서 {@code colors.light.accent} 값 하나만 바꾼 파일로 앱을 새로 띄우면,
 * 웹과 메일의 {@code accent} 사용 요소가 함께 새 색이 되고 원래 색은 남지 않는다. 바꾸기 전은
 * {@link ThemeAccentAcceptanceTest}.
 *
 * <p>설정({@code gitjoop.theme.location})이 달라 공용 인수 테스트 컨텍스트와 별도로 앱(과 DB 컨테이너)을 한 번 더 띄운다.
 * 테마는 앱 시작 때 한 번 읽으므로(ThemeConfiguration) "바꾸고 다시 시작"을 이렇게 확인한다.
 */
class ThemeAccentChangedAcceptanceTest extends MailAcceptanceSupport {

    @DynamicPropertySource
    static void changedTheme(DynamicPropertyRegistry registry) {
        registry.add(
                "gitjoop.theme.location",
                () -> ThemeAccentAcceptanceTest.changedThemeFile().toUri().toString());
    }

    @Test
    void DEC19_accent_하나를_바꾸고_다시_시작하면_웹과_메일의_accent_요소_색이_함께_바뀐다() throws Exception {
        prepareDay(true);

        OutgoingMail mail = sendDailyMail();

        assertWebUsesAccent(mvc, CHANGED, ORIGINAL);
        assertMailUsesAccent(mail, CHANGED, ORIGINAL);
        assertVerifyMailUsesAccent(sendVerificationMail("accent-verify@example.com"), CHANGED, ORIGINAL);
    }
}
