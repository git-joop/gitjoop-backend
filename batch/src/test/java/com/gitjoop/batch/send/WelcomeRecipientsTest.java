package com.gitjoop.batch.send;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import com.gitjoop.core.config.GitjoopProperties;
import com.gitjoop.core.ops.DailyOpsStats;
import com.gitjoop.core.port.WelcomeMailPort;
import com.gitjoop.core.run.DailyRun;
import com.gitjoop.core.run.DailyRunRepository;
import com.gitjoop.core.run.DailyRunStatus;
import com.gitjoop.core.subscription.Subscriber;
import com.gitjoop.core.subscription.SubscriberRepository;
import com.gitjoop.core.subscription.SubscriberStatus;
import com.gitjoop.core.subscription.SubscriptionService;
import com.gitjoop.core.subscription.VerificationMailExecutor;
import com.gitjoop.core.testsupport.DatabaseCleaner;
import com.gitjoop.core.testsupport.PostgresContainerConfiguration;
import com.gitjoop.core.testsupport.TestGitjoopProperties;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * BE-047 수용 기준 "발송 대상 고정" (F-006, F-042, 02-architecture.md §2.4·§4.4): {@code welcome_run_id = R}인 활성 구독자에게는 R의 발송 행이
 * 만들어지지 않고 다른 run에는 만들어진다. 실제 {@link SubscriptionService}로 확정해 같은 DB의 발송 단계와 맞춰 본다.
 */
@SpringBootTest(
        classes = SendTestApplication.class,
        properties = {
            TestGitjoopProperties.PUBLIC_BASE_URL,
            TestGitjoopProperties.OPERATOR_ADDRESS,
            TestGitjoopProperties.FROM_ADDRESS,
            "gitjoop.mail.preview-mode=false",
            "spring.jpa.hibernate.ddl-auto=validate"
        })
@Import(PostgresContainerConfiguration.class)
class WelcomeRecipientsTest {

    static final String NEWCOMER = "newcomer@example.com";
    static final String REGULAR = "regular@example.com";

    record Welcome(String email, LocalDate digestDate) {}

    @Autowired
    SendStep sendStep;

    @Autowired
    FakeDailyMailService mail;

    @Autowired
    FakePauser pauser;

    @Autowired
    DailyRunRepository runs;

    @Autowired
    SubscriberRepository subscribers;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    PlatformTransactionManager transactionManager;

    @Autowired
    GitjoopProperties properties;

    @Autowired
    Clock clock;

    final List<String> verifyUrls = new ArrayList<>();
    final List<Welcome> welcomes = new ArrayList<>();
    SubscriptionService service;

    @BeforeEach
    void setUp() {
        new DatabaseCleaner(jdbc).clean();
        mail.reset();
        pauser.reset();
        WelcomeMailPort welcome = (email, token, date) -> welcomes.add(new Welcome(email, date));
        service = new SubscriptionService(
                subscribers,
                (email, url) -> verifyUrls.add(url),
                welcome,
                runs,
                VerificationMailExecutor.sync(),
                mock(DailyOpsStats.class),
                transactionManager,
                clock,
                properties);
    }

    private DailyRun run(LocalDate date, DailyRunStatus status) {
        DailyRun run = new DailyRun(date, status, clock.instant());
        run.setPreview(false);
        return runs.save(run);
    }

    private String pendingToken(String email) {
        service.subscribe(email, true);
        String url = verifyUrls.getLast();
        return url.substring(url.indexOf("token=") + "token=".length());
    }

    private void active(String email) {
        Subscriber s = new Subscriber(email, "unsub-" + email, clock.instant());
        s.setStatus(SubscriberStatus.ACTIVE);
        subscribers.save(s);
    }

    private List<String> recipientsOf(DailyRun run) {
        return jdbc.queryForList(
                "select s.email from delivery d join subscriber s on s.id = d.subscriber_id where d.run_id = ?"
                        + " order by s.email",
                String.class,
                run.getId());
    }

    @Test
    void 환영_메일에_담긴_날의_발송_대상에서는_빠지고_다른_날에는_들어간다() {
        DailyRun published = run(LocalDate.of(2026, 11, 29), DailyRunStatus.SENT);
        active(REGULAR);
        service.activate(pendingToken(NEWCOMER));
        assertThat(subscribers.findByEmail(NEWCOMER).orElseThrow().getWelcomeRunId())
                .isEqualTo(published.getId());

        sendStep.run(published.getId());
        DailyRun next = run(LocalDate.of(2026, 11, 30), DailyRunStatus.READY);
        sendStep.run(next.getId());

        assertThat(recipientsOf(published)).containsExactly(REGULAR);
        assertThat(recipientsOf(next)).containsExactly(NEWCOMER, REGULAR);
        assertThat(mail.sent()).containsExactly(REGULAR, REGULAR, NEWCOMER);
        assertThat(welcomes).containsExactly(new Welcome(NEWCOMER, LocalDate.of(2026, 11, 29)));
    }

    @Test
    void 공개된_날이_없을_때_확정한_구독자는_다음_발송에_들어간다() {
        service.activate(pendingToken(NEWCOMER));
        assertThat(subscribers.findByEmail(NEWCOMER).orElseThrow().getWelcomeRunId())
                .isNull();

        DailyRun first = run(LocalDate.of(2026, 11, 30), DailyRunStatus.READY);
        sendStep.run(first.getId());

        assertThat(recipientsOf(first)).containsExactly(NEWCOMER);
        assertThat(welcomes).containsExactly(new Welcome(NEWCOMER, null));
    }

    @Test
    void 확정이_커밋되기_전에_발송_대상이_고정되면_그날은_빠지고_환영_메일에는_직전_공개된_날이_담긴다() {
        DailyRun published = run(LocalDate.of(2026, 11, 29), DailyRunStatus.SENT);
        DailyRun today = run(LocalDate.of(2026, 11, 30), DailyRunStatus.READY);
        active(REGULAR);
        String token = pendingToken(NEWCOMER);

        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            service.activate(token);
            sendStep.run(today.getId());
            assertThat(welcomes).isEmpty();
        });

        assertThat(recipientsOf(today)).containsExactly(REGULAR);
        assertThat(welcomes).containsExactly(new Welcome(NEWCOMER, LocalDate.of(2026, 11, 29)));
        assertThat(subscribers.findByEmail(NEWCOMER).orElseThrow().getWelcomeRunId())
                .isEqualTo(published.getId());
    }

    @Test
    void 환영_메일은_발송_행을_만들지_않는다() {
        run(LocalDate.of(2026, 11, 29), DailyRunStatus.SENT);

        service.activate(pendingToken(NEWCOMER));

        assertThat(welcomes).hasSize(1);
        assertThat(jdbc.queryForObject("select count(*) from delivery", Integer.class))
                .isZero();
    }
}
