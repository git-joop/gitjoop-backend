package com.gitjoop.core.port;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import org.junit.jupiter.api.Test;

/** 포트 메서드가 예외 계약을 throws로 선언한다 (design/06-code-rules.md C-1, gitjoop-docs#167, BE-056). */
class PortContractTest {

    @Test
    void 운영자_알림은_RuntimeException을_선언한다() throws NoSuchMethodException {
        assertThat(OperatorAlertPort.class
                        .getMethod("sendAlert", AlertType.class, LocalDate.class, String.class)
                        .getExceptionTypes())
                .contains(RuntimeException.class);
    }

    @Test
    void 운영자_알림_연결_확인은_RuntimeException을_선언한다() throws NoSuchMethodException {
        assertThat(OperatorAlertPort.class.getMethod("checkConnection").getExceptionTypes())
                .contains(RuntimeException.class);
    }

    @Test
    void 확인_메일은_MailDeliveryException을_선언한다() throws NoSuchMethodException {
        assertThat(VerificationMailPort.class
                        .getMethod("sendVerificationMail", String.class, String.class)
                        .getExceptionTypes())
                .contains(MailDeliveryException.class);
    }

    @Test
    void 환영_메일은_MailDeliveryException을_선언한다() throws NoSuchMethodException {
        assertThat(WelcomeMailPort.class
                        .getMethod("sendWelcomeMail", String.class, String.class, LocalDate.class)
                        .getExceptionTypes())
                .contains(MailDeliveryException.class);
    }
}
