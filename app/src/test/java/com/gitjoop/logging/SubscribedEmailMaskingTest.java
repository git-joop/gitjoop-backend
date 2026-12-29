package com.gitjoop.logging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.AdditionalAnswers.delegatesTo;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;

import com.gitjoop.acceptance.support.AcceptanceTest;
import com.gitjoop.core.config.GitjoopProperties;
import com.gitjoop.core.ops.DailyOpsStats;
import com.gitjoop.core.port.VerificationMailPort;
import com.gitjoop.core.port.WelcomeMailPort;
import com.gitjoop.core.run.DailyRunRepository;
import com.gitjoop.core.subscription.SubscriberRepository;
import com.gitjoop.core.subscription.SubscriptionService;
import com.gitjoop.core.subscription.VerificationMailExecutor;
import java.util.List;
import java.util.Optional;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.transaction.PlatformTransactionManager;

/**
 * BE-128 수용 기준: 앱 전체를 띄운 실제 로그 설정에서, 구독 신청이 받아들이는 주소가 콘솔에 남지 않는다
 * (F-030, DEC-15, 02-architecture.md §4.3 안전망).
 */
@ExtendWith(OutputCaptureExtension.class)
class SubscribedEmailMaskingTest extends AcceptanceTest {

    private static final Logger log = LoggerFactory.getLogger(SubscribedEmailMaskingTest.class);

    @Autowired
    SubscriptionService service;

    @Autowired
    SubscriberRepository subscribers;

    @Autowired
    VerificationMailPort verificationMail;

    @Autowired
    WelcomeMailPort welcomeMail;

    @Autowired
    DailyRunRepository runs;

    @Autowired
    VerificationMailExecutor mailExecutor;

    @Autowired
    DailyOpsStats opsStats;

    @Autowired
    PlatformTransactionManager transactionManager;

    @Autowired
    GitjoopProperties properties;

    @ParameterizedTest
    @ValueSource(strings = {"o'brien", "john!", "a%b{c}"})
    void 신청이_겹쳐_유일_제약에_걸려도_콘솔에_주소가_남지_않는다(String local, CapturedOutput output) {
        String email = local + "@example.test";
        assertThat(service.subscribe(email, true).isAccepted()).isTrue();

        assertThat(serviceMissingExistingRow().subscribe(email, true).isAccepted())
                .isTrue();

        assertThat(output.getAll()).as("유일 제약 오류가 실제로 찍힘").contains("Key (email)=(<email>)");
        assertThat(output.getAll()).doesNotContain("@example.test").doesNotContain(local);
        assertThat(jdbc.queryForObject("select count(*) from subscriber where email = ?", Long.class, email))
                .isEqualTo(1);
    }

    /** 이미 있는 행을 조회가 늘 "없음"으로 봐서, 같은 주소의 행을 실제 DB에 다시 넣는 서비스. */
    private SubscriptionService serviceMissingExistingRow() {
        SubscriberRepository repository = mock(SubscriberRepository.class, delegatesTo(subscribers));
        doReturn(Optional.empty()).when(repository).findForUpdateByEmail(anyString());
        return new SubscriptionService(
                repository,
                verificationMail,
                welcomeMail,
                runs,
                mailExecutor,
                opsStats,
                transactionManager,
                clock,
                properties);
    }

    @Test
    void 구독_신청이_받아들이는_ASCII_글자가_든_주소는_모두_전체를_가린다(CapturedOutput output) {
        List<Character> accepted = IntStream.rangeClosed(0x21, 0x7E)
                .mapToObj(c -> (char) c)
                .filter(c -> service.subscribe(addressWith(c), true).isAccepted())
                .toList();
        assertThat(accepted)
                .contains(EmailMaskingLogConfigTest.SPECIAL_CHARACTERS
                        .chars()
                        .mapToObj(c -> (char) c)
                        .toArray(Character[]::new));
        assertThat(EmailMaskingLogConfigTest.SPECIAL_CHARACTERS.chars().distinct())
                .hasSize(19);

        accepted.forEach(c -> log.info("받아들인 주소 {}: ({})", (int) c, addressWith(c)));

        assertThat(accepted)
                .allSatisfy(c -> assertThat(output.getAll()).contains("받아들인 주소 " + (int) c + ": (<email>)"));
        assertThat(output.getAll()).doesNotContain("@example.test");
    }

    private static String addressWith(char c) {
        return "a" + c + "b@example.test";
    }
}
