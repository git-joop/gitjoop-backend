package com.gitjoop.core.port;

import java.time.LocalDate;

public interface WelcomeMailPort {

    /** @throws MailDeliveryException 보내지 못했을 때 */
    void sendWelcomeMail(String email, String unsubscribeToken, LocalDate digestDate);
}
