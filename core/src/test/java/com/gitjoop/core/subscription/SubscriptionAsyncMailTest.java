package com.gitjoop.core.subscription;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import com.gitjoop.core.CoreTestApplication;
import com.gitjoop.core.port.VerificationMailPort;
import com.gitjoop.core.testsupport.DatabaseCleaner;
import com.gitjoop.core.testsupport.PostgresContainerConfiguration;
import com.gitjoop.core.testsupport.TestGitjoopProperties;
import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * BE-014: 기본(비동기) 실행기에서 구독 신청은 인증 메일 발송을 기다리지 않는다.
 * 가짜 포트는 래치가 풀릴 때까지 막혀 있다.
 */
@SpringBootTest(
        classes = CoreTestApplication.class,
        properties = {
            TestGitjoopProperties.PUBLIC_BASE_URL,
            TestGitjoopProperties.OPERATOR_ADDRESS,
            TestGitjoopProperties.FROM_ADDRESS
        })
@Import({PostgresContainerConfiguration.class, SubscriptionAsyncMailTest.Fakes.class})
class SubscriptionAsyncMailTest {

    @TestConfiguration(proxyBeanMethods = false)
    static class Fakes {
        @Bean
        BlockingVerificationMail blockingVerificationMail() {
            return new BlockingVerificationMail();
        }

        @Bean
        RecordingWelcomeMail recordingWelcomeMail() {
            return new RecordingWelcomeMail();
        }
    }

    static class BlockingVerificationMail implements VerificationMailPort {
        final CountDownLatch entered = new CountDownLatch(1);
        final CountDownLatch release = new CountDownLatch(1);
        final AtomicReference<String> email = new AtomicReference<>();
        final AtomicReference<Thread> thread = new AtomicReference<>();
        final CountDownLatch finished = new CountDownLatch(1);

        @Override
        public void sendVerificationMail(String email, String verifyUrl) {
            this.email.set(email);
            this.thread.set(Thread.currentThread());
            entered.countDown();
            try {
                release.await(); // 풀어 줄 때까지 끝나지 않음
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } finally {
                finished.countDown();
            }
        }
    }

    @Autowired
    SubscriptionService service;

    @Autowired
    SubscriberRepository subscribers;

    @Autowired
    BlockingVerificationMail mail;

    @Autowired
    JdbcTemplate jdbc;

    @BeforeEach
    void reset() {
        new DatabaseCleaner(jdbc).clean();
    }

    @AfterEach
    void releaseMail() throws InterruptedException {
        mail.release.countDown();
        mail.finished.await(5, TimeUnit.SECONDS);
    }

    @Test
    void 포트가_막혀_있어도_신청은_돌아오고_발송은_다른_스레드에서_커밋_뒤에_시작된다() throws InterruptedException {
        SubscribeResult result =
                assertTimeoutPreemptively(Duration.ofSeconds(10), () -> service.subscribe("Reader@Example.com", true));

        assertThat(result).isEqualTo(SubscribeResult.accepted());
        assertThat(subscribers.findByEmail("reader@example.com")).isPresent(); // 이미 커밋됨

        assertThat(mail.entered.await(5, TimeUnit.SECONDS)).isTrue();
        assertThat(mail.finished.getCount()).isEqualTo(1); // 신청이 돌아온 뒤에도 발송은 아직 막혀 있음
        assertThat(mail.email.get()).isEqualTo("reader@example.com");
        assertThat(mail.thread.get()).isNotSameAs(Thread.currentThread());
    }
}
