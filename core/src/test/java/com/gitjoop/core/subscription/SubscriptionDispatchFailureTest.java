package com.gitjoop.core.subscription;

import static org.assertj.core.api.Assertions.assertThat;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.gitjoop.core.CoreTestApplication;
import com.gitjoop.core.config.GitjoopProperties;
import com.gitjoop.core.ops.DailyOpsStats;
import com.gitjoop.core.port.MailDeliveryException;
import com.gitjoop.core.port.VerificationMailPort;
import com.gitjoop.core.run.DailyRunRepository;
import com.gitjoop.core.testsupport.DatabaseCleaner;
import com.gitjoop.core.testsupport.MutableClock;
import com.gitjoop.core.testsupport.PostgresContainerConfiguration;
import com.gitjoop.core.testsupport.TestGitjoopProperties;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;

/** BE-053(C-5 ①): 인증 메일을 맡기지 못하거나 보내지 못해도 신청 결과는 같고, 로그에는 구독자 ID만 남는다 (02 §4.3·§4.4). */
@SpringBootTest(
        classes = CoreTestApplication.class,
        properties = {
            TestGitjoopProperties.PUBLIC_BASE_URL,
            TestGitjoopProperties.OPERATOR_ADDRESS,
            TestGitjoopProperties.FROM_ADDRESS
        })
@Import({PostgresContainerConfiguration.class, SubscriptionServiceTest.Fakes.class})
class SubscriptionDispatchFailureTest {

    static final String EMAIL = "someone@example.com";

    @Autowired
    SubscriberRepository subscribers;

    @Autowired
    DailyOpsStats opsStats;

    @Autowired
    PlatformTransactionManager transactionManager;

    @Autowired
    GitjoopProperties properties;

    @Autowired
    MutableClock clock;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    DailyRunRepository runs;

    ListAppender<ILoggingEvent> logs;
    Logger serviceLogger;

    @BeforeEach
    void setUp() {
        new DatabaseCleaner(jdbc).clean();
        clock.set(SubscriptionServiceTest.START);
        serviceLogger = (Logger) LoggerFactory.getLogger(SubscriptionService.class);
        logs = new ListAppender<>();
        logs.start();
        serviceLogger.addAppender(logs);
    }

    @AfterEach
    void tearDown() {
        serviceLogger.detachAppender(logs);
    }

    @Test
    void 실행기가_작업을_받지_않아도_신청은_받아들임이고_로그에는_구독자_ID만_남는다() {
        VerificationMailExecutor rejecting = new VerificationMailExecutor(task -> {
            throw new TaskRejectedException("rejected mail to " + EMAIL);
        });
        VerificationMailPort neverCalled = (email, verifyUrl) -> {
            throw new AssertionError("실행기가 받지 않았으니 부르지 않는다");
        };

        SubscribeResult result = service(neverCalled, rejecting).subscribe(EMAIL, true);

        assertThat(result).isEqualTo(SubscribeResult.accepted());
        Subscriber stored = subscribers.findByEmail(EMAIL).orElseThrow();
        assertThat(stored.getStatus()).isEqualTo(SubscriberStatus.PENDING);
        assertWarnWithIdOnly(stored.getId(), "TaskRejectedException");
    }

    @Test
    void 인증_메일을_보내지_못하면_로그에는_구독자_ID와_예외_이름만_남는다() {
        VerificationMailPort failing = (email, verifyUrl) -> {
            throw new MailDeliveryException("failed to send to " + email);
        };

        SubscribeResult result =
                service(failing, VerificationMailExecutor.sync()).subscribe(EMAIL, true);

        assertThat(result).isEqualTo(SubscribeResult.accepted());
        Subscriber stored = subscribers.findByEmail(EMAIL).orElseThrow();
        assertWarnWithIdOnly(stored.getId(), "MailDeliveryException");
    }

    private SubscriptionService service(VerificationMailPort port, VerificationMailExecutor executor) {
        return new SubscriptionService(
                subscribers,
                port,
                new RecordingWelcomeMail(),
                runs,
                executor,
                opsStats,
                transactionManager,
                clock,
                properties);
    }

    private void assertWarnWithIdOnly(Long subscriberId, String exceptionName) {
        assertThat(logs.list).anySatisfy(event -> {
            assertThat(event.getLevel()).isEqualTo(Level.WARN);
            assertThat(event.getFormattedMessage())
                    .contains("subscriberId=" + subscriberId)
                    .contains(exceptionName);
        });
        assertThat(logs.list).allSatisfy(event -> {
            assertThat(event.getFormattedMessage()).doesNotContain(EMAIL);
            assertThat(event.getThrowableProxy()).isNull();
        });
    }
}
