package com.gitjoop.core.subscription;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.core.CoreTestApplication;
import com.gitjoop.core.delivery.Delivery;
import com.gitjoop.core.delivery.DeliveryRepository;
import com.gitjoop.core.port.MailDeliveryException;
import com.gitjoop.core.port.VerificationMailPort;
import com.gitjoop.core.run.DailyRun;
import com.gitjoop.core.run.DailyRunRepository;
import com.gitjoop.core.run.DailyRunStatus;
import com.gitjoop.core.testsupport.DatabaseCleaner;
import com.gitjoop.core.testsupport.MutableClock;
import com.gitjoop.core.testsupport.PostgresContainerConfiguration;
import com.gitjoop.core.testsupport.TestGitjoopProperties;
import com.gitjoop.core.view.SubscribeError;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * BE-007·BE-014 수용 기준. 실제 postgres:18(Flyway V1)과 고정 Clock, 기록만 하는 가짜 인증 메일 포트로 확인한다.
 * 인증 메일 실행기는 동기 실행기로 바꿔 신청 직후 발송 결과를 본다 (비동기 기본 실행기는 {@link SubscriptionAsyncMailTest}).
 */
@SpringBootTest(
        classes = CoreTestApplication.class,
        properties = {
            TestGitjoopProperties.PUBLIC_BASE_URL,
            TestGitjoopProperties.OPERATOR_ADDRESS,
            TestGitjoopProperties.FROM_ADDRESS
        })
@Import({PostgresContainerConfiguration.class, SubscriptionServiceTest.Fakes.class})
class SubscriptionServiceTest {

    /** 2026-11-25 09:00 KST */
    static final Instant START = Instant.parse("2026-11-25T00:00:00Z");

    static final String EMAIL = "reader@example.com";

    @TestConfiguration(proxyBeanMethods = false)
    static class Fakes {
        @Bean
        @Primary
        MutableClock testClock() {
            return new MutableClock(START);
        }

        @Bean
        @Primary
        VerificationMailExecutor syncVerificationMailExecutor() {
            return VerificationMailExecutor.sync();
        }

        @Bean
        RecordingVerificationMail recordingVerificationMail() {
            return new RecordingVerificationMail();
        }

        @Bean
        RecordingWelcomeMail recordingWelcomeMail() {
            return new RecordingWelcomeMail();
        }
    }

    static class RecordingVerificationMail implements VerificationMailPort {
        record Sent(String email, String verifyUrl) {
            String token() {
                return verifyUrl.substring(verifyUrl.indexOf("token=") + "token=".length());
            }
        }

        final List<Sent> sent = new ArrayList<>();
        boolean fail;
        RuntimeException failure = new MailDeliveryException("가짜 실패");

        @Override
        public void sendVerificationMail(String email, String verifyUrl) {
            if (fail) {
                throw failure;
            }
            sent.add(new Sent(email, verifyUrl));
        }

        Sent last() {
            return sent.getLast();
        }
    }

    @Autowired
    SubscriptionService service;

    @Autowired
    SubscriberRepository subscribers;

    @Autowired
    DailyRunRepository runs;

    @Autowired
    DeliveryRepository deliveries;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    MutableClock clock;

    @Autowired
    RecordingVerificationMail mail;

    @BeforeEach
    void reset() {
        new DatabaseCleaner(jdbc).clean();
        clock.set(START);
        mail.sent.clear();
        mail.fail = false;
        mail.failure = new MailDeliveryException("가짜 실패");
    }

    private Subscriber stored(String email) {
        return subscribers.findByEmail(email).orElseThrow();
    }

    private String subscribeAndGetToken(String email) {
        assertThat(service.subscribe(email, true).isAccepted()).isTrue();
        return mail.last().token();
    }

    // ── 수용 기준 1: 형식·동의 ────────────────────────────────────────

    @Nested
    class 입력_검사 {

        @Test
        void 형식이_틀린_주소는_INVALID_EMAIL로_거절되고_저장되지_않는다() {
            SubscribeResult result = service.subscribe("not-an-email", true);

            assertThat(result.errors()).containsExactly(SubscribeError.INVALID_EMAIL);
            assertThat(subscribers.count()).isZero();
            assertThat(mail.sent).isEmpty();
        }

        @Test
        void 동의가_없으면_CONSENT_REQUIRED로_거절되고_저장되지_않는다() {
            SubscribeResult result = service.subscribe(EMAIL, false);

            assertThat(result.errors()).containsExactly(SubscribeError.CONSENT_REQUIRED);
            assertThat(subscribers.count()).isZero();
            assertThat(mail.sent).isEmpty();
        }

        @Test
        void 둘_다_틀리면_오류를_둘_다_돌려준다() {
            assertThat(service.subscribe(null, false).errors())
                    .containsExactlyInAnyOrder(SubscribeError.INVALID_EMAIL, SubscribeError.CONSENT_REQUIRED);
            assertThat(subscribers.count()).isZero();
        }

        @ParameterizedTest
        @ValueSource(strings = {"\u212Aim@example.com", "리더@example.com", "reader@예시.kr"})
        void 켈빈_기호나_한글이_들어간_주소는_INVALID_EMAIL로_거절되고_저장되지_않는다(String email) {
            SubscribeResult result = service.subscribe(email, true);

            assertThat(result.errors()).containsExactly(SubscribeError.INVALID_EMAIL);
            assertThat(subscribers.count()).isZero();
            assertThat(subscribers.findByEmail("kim@example.com")).isEmpty();
            assertThat(mail.sent).isEmpty();
        }
    }

    // ── 수용 기준 2: 같은 결과, 이미 구독이면 메일 없음 ─────────────────

    @Nested
    class 신청_결과 {

        @Test
        void 새_주소는_인증_대기로_저장되고_동의_일시와_해시된_토큰이_남고_인증_메일이_간다() {
            SubscribeResult result = service.subscribe("  Reader@Example.com ", true);

            assertThat(result).isEqualTo(SubscribeResult.accepted());
            Subscriber s = stored(EMAIL);
            assertThat(s.getStatus()).isEqualTo(SubscriberStatus.PENDING);
            assertThat(s.getConsentedAt()).isEqualTo(START);
            assertThat(s.getVerificationExpiresAt()).isEqualTo(START.plus(Duration.ofHours(24)));
            assertThat(s.getUnsubscribeToken()).isNotBlank();

            assertThat(mail.sent).hasSize(1);
            assertThat(mail.last().email()).isEqualTo(EMAIL);
            assertThat(mail.last().verifyUrl()).startsWith("https://gitjoop.test/subscribe/verify?token=");
            String token = mail.last().token();
            assertThat(s.getVerificationTokenHash())
                    .isEqualTo(Tokens.hash(token))
                    .isNotEqualTo(token);
        }

        @Test
        void 새_주소_인증_대기_이미_구독_제한_초과_모두_같은_결과다() {
            SubscribeResult fresh = service.subscribe(EMAIL, true);
            SubscribeResult pending = service.subscribe(EMAIL, true);
            SubscribeResult third = service.subscribe(EMAIL, true);
            SubscribeResult limited = service.subscribe(EMAIL, true);
            assertThat(mail.sent).hasSize(3);

            service.activate(mail.last().token());
            SubscribeResult active = service.subscribe(EMAIL, true);

            assertThat(List.of(fresh, pending, third, limited, active))
                    .allSatisfy(r -> assertThat(r).isEqualTo(SubscribeResult.accepted()));
        }

        @Test
        void 이미_구독_중이면_인증_메일을_보내지_않고_아무것도_바꾸지_않는다() {
            service.activate(subscribeAndGetToken(EMAIL));
            Subscriber before = stored(EMAIL);
            clock.advance(Duration.ofDays(2));
            mail.sent.clear();

            assertThat(service.subscribe(EMAIL, true).isAccepted()).isTrue();

            assertThat(mail.sent).isEmpty();
            Subscriber after = stored(EMAIL);
            assertThat(after.getStatus()).isEqualTo(SubscriberStatus.ACTIVE);
            assertThat(after.getConsentedAt()).isEqualTo(before.getConsentedAt());
            assertThat(after.getVerificationTokenHash()).isEqualTo(before.getVerificationTokenHash());
        }

        @Test
        void 대소문자와_앞뒤_공백만_다른_주소는_같은_주소로_처리된다() {
            assertThat(service.subscribe("User@Example.COM", true).isAccepted()).isTrue();
            assertThat(mail.last().email()).isEqualTo("user@example.com");
            service.activate(mail.last().token());
            mail.sent.clear();

            SubscribeResult again = service.subscribe(" user@example.com ", true);

            assertThat(again).isEqualTo(SubscribeResult.accepted());
            assertThat(subscribers.count()).isEqualTo(1);
            assertThat(mail.sent).isEmpty(); // "이미 구독"과 같음
            assertThat(jdbc.queryForList("select email from subscriber", String.class))
                    .containsExactly("user@example.com");
        }

        @Test
        void 인증_메일을_보내지_못해도_같은_결과이고_다시_신청하면_새_메일이_간다() {
            mail.fail = true;
            assertThat(service.subscribe(EMAIL, true)).isEqualTo(SubscribeResult.accepted());
            assertThat(stored(EMAIL).getStatus()).isEqualTo(SubscriberStatus.PENDING);

            mail.fail = false;
            service.subscribe(EMAIL, true);
            assertThat(mail.sent).hasSize(1);
        }

        @Test
        void 포트가_MailDeliveryException이_아닌_예외를_던져도_예외_없이_새_주소와_같은_결과다() {
            mail.fail = true;
            mail.failure = new IllegalStateException("예상하지 못한 실패");

            SubscribeResult result = service.subscribe(EMAIL, true);

            assertThat(result).isEqualTo(SubscribeResult.accepted());
            assertThat(result.errors()).isEmpty();
            assertThat(stored(EMAIL).getStatus()).isEqualTo(SubscriberStatus.PENDING);
            assertThat(stored(EMAIL).getVerificationMailCount()).isEqualTo(1);
        }

        @Test
        void 동기_실행기에서는_신청_직후_정규화된_주소와_인증_주소가_포트에_전달된다() {
            service.subscribe("  Reader@Example.COM ", true);

            assertThat(mail.sent).hasSize(1);
            assertThat(mail.last().email()).isEqualTo("reader@example.com");
            assertThat(mail.last().verifyUrl())
                    .matches("https://gitjoop\\.test/subscribe/verify\\?token=[A-Za-z0-9_-]+");
            assertThat(service.checkVerification(mail.last().token())).isEqualTo(VerificationCheck.VALID);
        }
    }

    // ── 수용 기준 3: 재신청은 새 토큰, 하루 4번째는 메일 없음 ──────────────

    @Nested
    class 재신청과_하루_제한 {

        @Test
        void 인증_대기_주소로_다시_신청하면_새_토큰이_발급되고_이전_토큰은_무효다() {
            String first = subscribeAndGetToken(EMAIL);
            clock.advance(Duration.ofHours(1));
            String second = subscribeAndGetToken(EMAIL);

            assertThat(second).isNotEqualTo(first);
            assertThat(service.checkVerification(first)).isEqualTo(VerificationCheck.INVALID);
            assertThat(service.activate(first)).isEqualTo(ActivationResult.INVALID);
            assertThat(service.checkVerification(second)).isEqualTo(VerificationCheck.VALID);
            assertThat(stored(EMAIL).getConsentedAt()).isEqualTo(START.plus(Duration.ofHours(1)));
            assertThat(stored(EMAIL).getVerificationExpiresAt()).isEqualTo(START.plus(Duration.ofHours(25)));
        }

        @Test
        void 같은_주소로_하루_4번째_신청에는_인증_메일을_보내지_않고_세_번째_토큰이_계속_유효하다() {
            for (int i = 0; i < 3; i++) {
                service.subscribe(EMAIL, true);
            }
            String third = mail.last().token();

            SubscribeResult fourth = service.subscribe(EMAIL, true);

            assertThat(fourth).isEqualTo(SubscribeResult.accepted());
            assertThat(mail.sent).hasSize(3);
            assertThat(service.checkVerification(third)).isEqualTo(VerificationCheck.VALID);
            assertThat(stored(EMAIL).getVerificationMailCount()).isEqualTo(3);
        }

        @Test
        void 하루는_KST_날짜로_세고_다음_날_0시부터_다시_보낼_수_있다() {
            clock.set(Instant.parse("2026-11-25T14:00:00Z")); // 11/25 23:00 KST
            for (int i = 0; i < 4; i++) {
                service.subscribe(EMAIL, true);
            }
            assertThat(mail.sent).hasSize(3);

            clock.set(Instant.parse("2026-11-25T15:00:00Z")); // 11/26 00:00 KST
            service.subscribe(EMAIL, true);

            assertThat(mail.sent).hasSize(4);
            Subscriber s = stored(EMAIL);
            assertThat(s.getVerificationMailDate()).isEqualTo(LocalDate.of(2026, 11, 26));
            assertThat(s.getVerificationMailCount()).isEqualTo(1);
        }

        @Test
        void 제한은_주소마다_따로_센다() {
            for (int i = 0; i < 4; i++) {
                service.subscribe(EMAIL, true);
            }
            service.subscribe("other@example.com", true);

            assertThat(mail.sent).hasSize(4);
            assertThat(mail.last().email()).isEqualTo("other@example.com");
        }
    }

    // ── 수용 기준 4: 24시간 만료, 확인만으로는 활성화되지 않음 ─────────────

    @Nested
    class 인증 {

        @Test
        void 확인만으로는_활성화되지_않고_활성화_메서드를_불러야_활성이_된다() {
            String token = subscribeAndGetToken(EMAIL);

            assertThat(service.checkVerification(token)).isEqualTo(VerificationCheck.VALID);
            assertThat(service.checkVerification(token)).isEqualTo(VerificationCheck.VALID);
            assertThat(stored(EMAIL).getStatus()).isEqualTo(SubscriberStatus.PENDING);
            assertThat(stored(EMAIL).getActivatedAt()).isNull();

            clock.advance(Duration.ofMinutes(5));
            assertThat(service.activate(token)).isEqualTo(ActivationResult.ACTIVATED);

            Subscriber s = stored(EMAIL);
            assertThat(s.getStatus()).isEqualTo(SubscriberStatus.ACTIVE);
            assertThat(s.getActivatedAt()).isEqualTo(START.plus(Duration.ofMinutes(5)));
        }

        @Test
        void 발급_24시간까지는_유효하고_24시간이_지나면_만료다() {
            String token = subscribeAndGetToken(EMAIL);

            clock.set(START.plus(Duration.ofHours(24)));
            assertThat(service.checkVerification(token)).isEqualTo(VerificationCheck.VALID);

            clock.set(START.plus(Duration.ofHours(24)).plusSeconds(1));
            assertThat(service.checkVerification(token)).isEqualTo(VerificationCheck.INVALID);
            assertThat(service.activate(token)).isEqualTo(ActivationResult.INVALID);
            assertThat(stored(EMAIL).getStatus()).isEqualTo(SubscriberStatus.PENDING);
        }

        @Test
        void 모르는_토큰과_빈_토큰은_무효다() {
            subscribeAndGetToken(EMAIL);

            assertThat(service.checkVerification("unknown-token")).isEqualTo(VerificationCheck.INVALID);
            assertThat(service.checkVerification("")).isEqualTo(VerificationCheck.INVALID);
            assertThat(service.checkVerification(null)).isEqualTo(VerificationCheck.INVALID);
            assertThat(service.activate("unknown-token")).isEqualTo(ActivationResult.INVALID);
            assertThat(service.activate(null)).isEqualTo(ActivationResult.INVALID);
        }

        @Test
        void 이미_활성화한_링크를_만료_전에_다시_누르면_그대로_활성이고_활성_일시는_바뀌지_않는다() {
            String token = subscribeAndGetToken(EMAIL);
            service.activate(token);
            clock.advance(Duration.ofHours(1));

            assertThat(service.checkVerification(token)).isEqualTo(VerificationCheck.VALID);
            assertThat(service.activate(token)).isEqualTo(ActivationResult.ACTIVATED);
            assertThat(stored(EMAIL).getActivatedAt()).isEqualTo(START);
        }
    }

    // ── 수용 기준 5: 수신 거부 ──────────────────────────────────────────

    @Nested
    class 수신_거부 {

        @Test
        void 수신_거부하면_구독자_행과_그_발송_행이_삭제된다() {
            service.activate(subscribeAndGetToken(EMAIL));
            service.activate(subscribeAndGetToken("other@example.com"));
            Subscriber reader = stored(EMAIL);
            Subscriber other = stored("other@example.com");
            DailyRun run = runs.saveAndFlush(new DailyRun(LocalDate.of(2026, 11, 25), DailyRunStatus.SENT, START));
            DailyRun run2 = runs.saveAndFlush(new DailyRun(LocalDate.of(2026, 11, 26), DailyRunStatus.SENT, START));
            deliveries.saveAndFlush(Delivery.forSubscriber(run, reader, START));
            deliveries.saveAndFlush(Delivery.forSubscriber(run2, reader, START));
            deliveries.saveAndFlush(Delivery.forSubscriber(run, other, START));
            deliveries.saveAndFlush(Delivery.forOperator(run, START));

            assertThat(service.hasSubscriberFor(reader.getUnsubscribeToken())).isTrue();
            service.unsubscribe(reader.getUnsubscribeToken());

            assertThat(subscribers.findByEmail(EMAIL)).isEmpty();
            assertThat(service.hasSubscriberFor(reader.getUnsubscribeToken())).isFalse();
            assertThat(jdbc.queryForObject(
                            "select count(*) from delivery where subscriber_id = ?", Integer.class, reader.getId()))
                    .isZero();
            // 다른 구독자와 운영자 발송 행은 그대로
            assertThat(subscribers.findByEmail("other@example.com")).isPresent();
            assertThat(jdbc.queryForObject("select count(*) from delivery", Integer.class))
                    .isEqualTo(2);
        }

        @Test
        void 모르는_토큰으로_수신_거부해도_예외_없이_같은_결과이고_아무것도_지우지_않는다() {
            subscribeAndGetToken(EMAIL);

            service.unsubscribe("unknown-token");
            service.unsubscribe("");
            service.unsubscribe(null);

            assertThat(service.hasSubscriberFor("unknown-token")).isFalse();
            assertThat(service.hasSubscriberFor(null)).isFalse();
            assertThat(subscribers.count()).isEqualTo(1);
        }

        @Test
        void NUL이_든_토큰은_모르는_토큰으로_보고_아무것도_지우지_않는다() {
            subscribeAndGetToken(EMAIL);
            String token = stored(EMAIL).getUnsubscribeToken();

            for (String withNul : List.of("\0", token + "\0", "\0" + token)) {
                assertThat(service.hasSubscriberFor(withNul)).isFalse();
                service.unsubscribe(withNul);
            }

            assertThat(subscribers.count()).isEqualTo(1);
            assertThat(service.hasSubscriberFor(token)).isTrue();
        }

        @Test
        void 삭제된_주소로_다시_신청하면_처음과_같은_과정을_거친다() {
            String firstToken = subscribeAndGetToken(EMAIL);
            service.activate(firstToken);
            Subscriber first = stored(EMAIL);
            service.unsubscribe(first.getUnsubscribeToken());
            clock.advance(Duration.ofHours(2));
            mail.sent.clear();

            SubscribeResult result = service.subscribe(EMAIL, true);

            assertThat(result).isEqualTo(SubscribeResult.accepted());
            Subscriber again = stored(EMAIL);
            assertThat(again.getId()).isNotEqualTo(first.getId());
            assertThat(again.getStatus()).isEqualTo(SubscriberStatus.PENDING);
            assertThat(again.getConsentedAt()).isEqualTo(START.plus(Duration.ofHours(2)));
            assertThat(again.getActivatedAt()).isNull();
            assertThat(again.getUnsubscribeToken()).isNotEqualTo(first.getUnsubscribeToken());
            assertThat(mail.sent).hasSize(1);
            assertThat(service.checkVerification(firstToken)).isEqualTo(VerificationCheck.INVALID);

            assertThat(service.activate(mail.last().token())).isEqualTo(ActivationResult.ACTIVATED);
            assertThat(stored(EMAIL).getStatus()).isEqualTo(SubscriberStatus.ACTIVE);
        }
    }

    // ── 수용 기준 6: 정리 ───────────────────────────────────────────────

    @Nested
    class 정리 {

        @Test
        void 정리_메서드는_24시간_지난_미인증_행만_지운다() {
            subscribeAndGetToken("old-pending@example.com"); // 발급 START
            service.activate(subscribeAndGetToken("old-active@example.com")); // 발급 START, 활성
            clock.advance(Duration.ofHours(12));
            subscribeAndGetToken("young-pending@example.com"); // 발급 START+12h

            clock.set(START.plus(Duration.ofHours(24)));
            assertThat(service.deleteExpiredPending()).isZero();

            clock.set(START.plus(Duration.ofHours(24)).plusSeconds(1));
            assertThat(service.deleteExpiredPending()).isEqualTo(1);

            assertThat(subscribers.findByEmail("old-pending@example.com")).isEmpty();
            assertThat(subscribers.findByEmail("old-active@example.com")).isPresent();
            assertThat(subscribers.findByEmail("young-pending@example.com")).isPresent();
        }

        @Test
        void 다시_신청해_새_토큰을_받은_인증_대기_행은_새_토큰_기준으로_24시간을_센다() {
            subscribeAndGetToken(EMAIL);
            clock.advance(Duration.ofHours(20));
            subscribeAndGetToken(EMAIL);

            clock.set(START.plus(Duration.ofHours(30)));
            assertThat(service.deleteExpiredPending()).isZero();

            clock.set(START.plus(Duration.ofHours(44)).plusSeconds(1));
            assertThat(service.deleteExpiredPending()).isEqualTo(1);
            assertThat(subscribers.count()).isZero();
        }
    }
}
