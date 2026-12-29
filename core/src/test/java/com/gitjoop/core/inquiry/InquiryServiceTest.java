package com.gitjoop.core.inquiry;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.AdditionalAnswers.delegatesTo;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.classic.spi.ThrowableProxyUtil;
import ch.qos.logback.core.read.ListAppender;
import com.gitjoop.core.CoreTestApplication;
import com.gitjoop.core.port.AlertType;
import com.gitjoop.core.port.VerificationMailPort;
import com.gitjoop.core.port.WelcomeMailPort;
import com.gitjoop.core.testsupport.DatabaseCleaner;
import com.gitjoop.core.testsupport.MutableClock;
import com.gitjoop.core.testsupport.PostgresContainerConfiguration;
import com.gitjoop.core.testsupport.TestGitjoopProperties;
import com.gitjoop.core.view.InquiryError;
import com.gitjoop.core.view.InquiryForm;
import com.gitjoop.core.view.InquiryKind;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;

/** BE-148 수용 기준: 문의 받기·개수 제한·알림·지우기·로그 (02-architecture.md §4.7). 실제 postgres:18과 고정 Clock을 쓴다. */
@SpringBootTest(
        classes = CoreTestApplication.class,
        properties = {
            TestGitjoopProperties.PUBLIC_BASE_URL,
            TestGitjoopProperties.OPERATOR_ADDRESS,
            TestGitjoopProperties.FROM_ADDRESS,
            "spring.jpa.hibernate.ddl-auto=validate"
        })
@Import({PostgresContainerConfiguration.class, InquiryServiceTest.Fakes.class})
class InquiryServiceTest {

    /** 2026-12-29 12:00 KST */
    static final Instant NOON = Instant.parse("2026-12-29T03:00:00Z");

    @TestConfiguration(proxyBeanMethods = false)
    static class Fakes {
        @Bean
        VerificationMailPort verificationMail() {
            return mock(VerificationMailPort.class);
        }

        @Bean
        WelcomeMailPort welcomeMail() {
            return mock(WelcomeMailPort.class);
        }
    }

    static final String SECRET = "비밀내용-010-1234-5678";

    @Autowired
    InquiryRepository inquiries;

    @Autowired
    PlatformTransactionManager transactionManager;

    @Autowired
    JdbcTemplate jdbc;

    final MutableClock clock = new MutableClock(NOON);
    final RecordingInquiryAlerts alerts = new RecordingInquiryAlerts();
    InquiryService service;
    ListAppender<ILoggingEvent> logs;
    Logger root;

    @BeforeEach
    void setUp() {
        new DatabaseCleaner(jdbc).clean();
        service = serviceWith(inquiries, InquiryAlertExecutor.sync());
        root = (Logger) LoggerFactory.getLogger(org.slf4j.Logger.ROOT_LOGGER_NAME);
        logs = new ListAppender<>();
        logs.start();
        root.addAppender(logs);
    }

    @AfterEach
    void tearDown() {
        root.detachAppender(logs);
    }

    InquiryService serviceWith(InquiryRepository repository, InquiryAlertExecutor executor) {
        return new InquiryService(repository, alerts, executor, transactionManager, clock);
    }

    Optional<InquiryForm> send(String content) {
        return service.receive("bug", content, "");
    }

    void accept(String content) {
        assertThat(send(content)).as(content).isEmpty();
    }

    InquiryError errorOf(Optional<InquiryForm> rejected) {
        return rejected.orElseThrow().error();
    }

    long rows() {
        return jdbc.queryForObject("select count(*) from inquiry", Long.class);
    }

    void insertAt(Instant receivedAt, int count) {
        for (int i = 0; i < count; i++) {
            inquiries.save(new Inquiry(InquiryKind.OTHER, "먼저 온 글 " + receivedAt + " " + i, receivedAt));
        }
    }

    @Nested
    class 저장 {

        @Test
        void 번호와_종류와_다듬은_내용과_받은_시각이_1행_저장된다() {
            assertThat(service.receive("opinion", "  첫 줄\r\n둘째\r셋째 \n", null)).isEmpty();

            Map<String, Object> row = jdbc.queryForMap("select id, kind, content from inquiry");
            assertThat(row)
                    .containsEntry("id", 1L)
                    .containsEntry("kind", "OPINION")
                    .containsEntry("content", "첫 줄\n둘째\n셋째");
            assertThat(inquiries.findAll()).extracting(Inquiry::getReceivedAt).containsExactly(NOON);
        }

        @ParameterizedTest
        @NullSource
        @ValueSource(strings = {"", " \r\n\t ", "\0", " \0 "})
        void 비었거나_공백뿐이면_EMPTY이고_저장하지_않는다(String content) {
            InquiryForm form = service.receive("opinion", content, "").orElseThrow();

            assertThat(form)
                    .isEqualTo(InquiryForm.of(InquiryKind.OPINION, content == null ? "" : content, InquiryError.EMPTY));
            assertThat(rows()).isZero();
            assertThat(alerts.sent).isEmpty();
        }

        @Test
        void 다듬은_뒤_1000자는_저장하고_1001자는_TOO_LONG이며_다듬기_전_글이_남는다() {
            accept("  " + "가".repeat(1_000) + "\r\n");
            assertThat(rows()).isEqualTo(1);

            String tooLong = "  " + "나".repeat(1_001) + "\r\n";
            assertThat(service.receive("other", tooLong, ""))
                    .contains(InquiryForm.of(InquiryKind.OTHER, tooLong, InquiryError.TOO_LONG));
            assertThat(rows()).isEqualTo(1);
        }

        @Test
        void 줄바꿈은_CRLF로_와도_1자로_센다() {
            accept("가\r\n".repeat(499) + "나나");
            assertThat(inquiries.findAll().getFirst().getContent()).hasSize(1_000);
            assertThat(errorOf(send("가\r\n".repeat(499) + "나나나"))).isEqualTo(InquiryError.TOO_LONG);
        }

        @ParameterizedTest
        @NullSource
        @ValueSource(strings = {"", "BUG", "spam"})
        void 종류가_없거나_모르는_값이면_오류_신고다(String kind) {
            assertThat(service.receive(kind, "글", "")).isEmpty();
            assertThat(inquiries.findAll()).extracting(Inquiry::getKind).containsExactly(InquiryKind.BUG);
        }

        @Test
        void NUL만_빼고_저장한다() {
            accept("\0앞\0뒤\0");
            assertThat(inquiries.findAll()).extracting(Inquiry::getContent).containsExactly("앞뒤");
        }

        @ParameterizedTest
        @CsvSource({"http://spam.test, 글", "' ', 글", "x, ''"})
        void 숨은_칸이_채워져_있으면_받은_것처럼_하고_저장도_알림도_없다(String website, String content) {
            assertThat(service.receive("bug", content, website)).isEmpty();
            assertThat(rows()).isZero();
            assertThat(alerts.sent).isEmpty();
        }
    }

    @Nested
    class 같은_문의 {

        @Test
        void 종류와_다듬은_내용이_같으면_10분_안에는_1행뿐이다() {
            accept("같은 글\n둘째 줄");
            clock.advance(Duration.ofMinutes(10).minusMillis(1));
            accept(" 같은 글\r\n둘째 줄 ");

            assertThat(rows()).isEqualTo(1);
            assertThat(alerts.sent).hasSize(1);
        }

        @Test
        void 종류가_다르거나_정확히_10분이_지나면_저장한다() {
            accept("같은 글");
            assertThat(service.receive("other", "같은 글", "")).isEmpty();
            assertThat(rows()).isEqualTo(2);

            clock.advance(Duration.ofMinutes(10));
            accept("같은 글");
            assertThat(rows()).isEqualTo(3);
        }

        @Test
        void 개수_제한에_걸린_때에도_받은_것처럼_한다() {
            accept("같은 글");
            insertAt(NOON, 9);

            assertThat(errorOf(send("새 글"))).isEqualTo(InquiryError.LIMIT);
            accept("같은 글");
            assertThat(rows()).isEqualTo(10);
        }
    }

    @Nested
    class 개수_제한 {

        @Test
        void 열_건_뒤_11번째는_LIMIT이고_첫_건에서_10분이_지나면_다시_저장한다() {
            accept("0번");
            clock.advance(Duration.ofMinutes(1));
            for (int i = 1; i < 10; i++) {
                accept(i + "번");
            }

            assertThat(service.receive("opinion", " 열한 번째 ", ""))
                    .contains(InquiryForm.of(InquiryKind.OPINION, " 열한 번째 ", InquiryError.LIMIT));
            assertThat(rows()).isEqualTo(10);
            assertThat(alerts.sent).hasSize(10);

            clock.set(NOON.plus(Duration.ofMinutes(10)).minusMillis(1));
            assertThat(errorOf(send("열한 번째"))).isEqualTo(InquiryError.LIMIT);
            clock.set(NOON.plus(Duration.ofMinutes(10)));
            accept("열한 번째");
        }

        @Test
        void KST_하루_100건_뒤에는_LIMIT이고_0시가_지나면_저장한다() {
            Instant midnight = Instant.parse("2026-12-28T15:00:00Z"); // 12/29 00:00 KST
            insertAt(midnight.minusMillis(1), 50); // 어제 것은 세지 않는다
            insertAt(midnight, 99);
            accept("100번째");

            clock.set(Instant.parse("2026-12-29T14:59:59.999Z"));
            assertThat(errorOf(send("101번째"))).isEqualTo(InquiryError.LIMIT);
            clock.set(Instant.parse("2026-12-29T15:00:00Z"));
            accept("101번째");
        }

        @Test
        void 서로_다른_20건을_동시에_보내도_10건만_저장된다() throws Exception {
            CountDownLatch start = new CountDownLatch(1);
            List<Future<Optional<InquiryForm>>> results = new ArrayList<>();
            try (ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
                for (int i = 0; i < 20; i++) {
                    String content = "동시 " + i;
                    results.add(pool.submit(() -> {
                        start.await();
                        return send(content);
                    }));
                }
                start.countDown();
                int limited = 0;
                for (Future<Optional<InquiryForm>> result : results) {
                    limited += result.get(30, TimeUnit.SECONDS).isPresent() ? 1 : 0;
                }
                assertThat(limited).isEqualTo(10);
            }
            assertThat(rows()).isEqualTo(10);
            assertThat(alerts.sent).hasSize(10);
        }
    }

    @Nested
    class 알림 {

        @Test
        void 저장_1건에_1통이고_번호와_종류_이름만_있다() {
            clock.set(Instant.parse("2026-12-29T15:30:00Z")); // 12/30 00:30 KST
            accept(SECRET);

            assertThat(alerts.sent)
                    .containsExactly(new RecordingInquiryAlerts.Alert(
                            AlertType.INQUIRY_RECEIVED, LocalDate.of(2026, 12, 30), "문의 1번, 오류 신고"));
            assertThat(AlertType.INQUIRY_RECEIVED.label()).isEqualTo("새 문의");
        }

        @Test
        void 커밋한_뒤에_보낸다() {
            List<Long> visible = new ArrayList<>();
            InquiryAlertExecutor counting = new InquiryAlertExecutor(task -> {
                try (var other = Executors.newSingleThreadExecutor()) {
                    visible.add(other.submit(InquiryServiceTest.this::rows).get());
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
                task.run();
            });

            assertThat(serviceWith(inquiries, counting).receive("bug", "글", "")).isEmpty();

            assertThat(visible).containsExactly(1L);
        }

        @Test
        void 보내기에_실패하거나_실행기가_거절해도_받고_행이_남는다() {
            alerts.failure = new IllegalStateException(SECRET);
            accept(SECRET);

            InquiryAlertExecutor rejecting = new InquiryAlertExecutor(task -> {
                throw new TaskRejectedException("거절 " + SECRET);
            });
            assertThat(serviceWith(inquiries, rejecting).receive("other", SECRET, ""))
                    .isEmpty();

            assertThat(rows()).isEqualTo(2);
            assertThat(messages(Level.WARN))
                    .containsExactly(
                            "새 문의 알림 실패: inquiryId=1, error=IllegalStateException",
                            "새 문의 알림을 맡기지 못함: inquiryId=2, error=TaskRejectedException");
            assertNoContentInLogs();
        }

        @Test
        void 응답은_알림을_기다리지_않는다() throws Exception {
            CountDownLatch release = new CountDownLatch(1);
            CountDownLatch finished = new CountDownLatch(1);
            RecordingInquiryAlerts slow = new RecordingInquiryAlerts() {
                @Override
                public void sendAlert(AlertType type, LocalDate date, String message) {
                    try {
                        release.await(30, TimeUnit.SECONDS);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                    super.sendAlert(type, date, message);
                    finished.countDown();
                }
            };
            try (InquiryAlertExecutor executor = InquiryAlertExecutor.virtualThreads()) {
                InquiryService async = new InquiryService(inquiries, slow, executor, transactionManager, clock);
                assertThat(async.receive("bug", "글", "")).isEmpty();
                assertThat(slow.sent).isEmpty();
                assertThat(rows()).isEqualTo(1);
                release.countDown();
                assertThat(finished.await(10, TimeUnit.SECONDS)).isTrue();
            }
            assertThat(slow.sent).hasSize(1);
        }
    }

    @Nested
    class 지우기 {

        @Test
        void 일_년이_지난_것만_지운다() {
            Instant yearAgo = Instant.parse("2025-12-29T03:00:00Z");
            insertAt(yearAgo.minusMillis(1), 1);
            insertAt(yearAgo, 1);
            insertAt(yearAgo.plus(Duration.ofDays(1)), 1);

            assertThat(service.deleteExpired()).isEqualTo(1);

            assertThat(inquiries.findAll())
                    .extracting(Inquiry::getReceivedAt)
                    .containsExactlyInAnyOrder(yearAgo, yearAgo.plus(Duration.ofDays(1)));
            assertThat(messages(Level.INFO)).contains("1년 지난 문의 1건 삭제");
            assertThat(service.deleteExpired()).isZero();
        }

        @Test
        void 윤년은_KST_달력으로_센다() {
            clock.set(Instant.parse("2028-02-29T03:00:00Z"));
            Instant boundary = Instant.parse("2027-02-28T03:00:00Z");
            insertAt(boundary.minusMillis(1), 1);
            insertAt(boundary, 1);

            assertThat(service.deleteExpired()).isEqualTo(1);
            assertThat(inquiries.findAll()).extracting(Inquiry::getReceivedAt).containsExactly(boundary);
        }
    }

    @Nested
    class 로그 {

        /** 다음 번호가 이미 쓰여 DB가 실제로 거절한다. 오류의 DETAIL에는 번호만 실린다. */
        @Test
        void 실제_DB_오류로_저장에_실패해도_내용이_로그에_없고_알림이_없다() {
            jdbc.update("insert into inquiry (id, kind, content, received_at) values (1, 'BUG', '앞선 글', now())");

            assertThatThrownBy(() -> send(SECRET)).isInstanceOf(DataIntegrityViolationException.class);

            assertThat(rows()).isEqualTo(1);
            assertThat(alerts.sent).isEmpty();
            assertThat(messages(Level.WARN)).as("DB 오류가 실제로 찍힘").isNotEmpty();
            assertNoContentInLogs();
        }

        @Test
        void 저장에_실패한_뒤에도_잠금이_풀려_다음_문의를_받는다() {
            InquiryRepository broken = mock(InquiryRepository.class, delegatesTo(inquiries));
            doThrow(new IllegalStateException("끊김")).when(broken).saveAndFlush(any());
            InquiryService failing = serviceWith(broken, InquiryAlertExecutor.sync());

            assertThatThrownBy(() -> failing.receive("bug", SECRET, "")).isInstanceOf(IllegalStateException.class);
            doThrow(new IllegalStateException("또 끊김")).when(broken).saveAndFlush(any());
            try (ExecutorService other = Executors.newSingleThreadExecutor()) {
                Future<?> next = other.submit(() -> failing.receive("bug", SECRET, ""));
                assertThatThrownBy(() -> next.get(10, TimeUnit.SECONDS)).hasRootCauseMessage("또 끊김");
            }
            assertNoContentInLogs();
        }

        @Test
        void 받고_거절하고_지우는_동안_내용이_로그에_없다() {
            accept(SECRET);
            accept(SECRET);
            send(SECRET + "가".repeat(1_000));
            insertAt(NOON, 9);
            send(SECRET + " 하나 더");
            clock.advance(Duration.ofDays(366));
            assertThat(service.deleteExpired()).isEqualTo(10);

            assertNoContentInLogs();
        }
    }

    @Test
    void 표에는_다섯_칸과_받은_시각_색인뿐이고_내용에_길이와_check_제약이_없다() {
        assertThat(jdbc.queryForList(
                        "select column_name || ' ' || data_type from information_schema.columns"
                                + " where table_name = 'inquiry' order by ordinal_position",
                        String.class))
                .containsExactly(
                        "id bigint",
                        "kind character varying",
                        "content text",
                        "received_at timestamp with time zone",
                        "checked_at timestamp with time zone");
        assertThat(jdbc.queryForList(
                        "select contype::text from pg_constraint where conrelid = 'inquiry'::regclass"
                                + " and contype <> 'n'",
                        String.class))
                .as("기본 키 말고는 제약이 없다")
                .containsExactly("p");
        assertThat(jdbc.queryForList("select indexdef from pg_indexes where tablename = 'inquiry'", String.class))
                .anySatisfy(index -> assertThat(index).endsWith("(received_at)"));
    }

    List<String> messages(Level level) {
        return logs.list.stream()
                .filter(event -> event.getLevel() == level)
                .map(ILoggingEvent::getFormattedMessage)
                .toList();
    }

    void assertNoContentInLogs() {
        assertThat(logs.list).allSatisfy(event -> {
            assertThat(event.getFormattedMessage()).doesNotContain(SECRET);
            if (event.getThrowableProxy() != null) {
                assertThat(ThrowableProxyUtil.asString(event.getThrowableProxy()))
                        .doesNotContain(SECRET);
            }
        });
    }
}
