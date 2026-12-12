package com.gitjoop.core.port;

import java.time.LocalDate;

public interface WelcomeMailPort {

    void sendWelcomeMail(String email, String unsubscribeToken, LocalDate digestDate) throws MailDeliveryException;
}
