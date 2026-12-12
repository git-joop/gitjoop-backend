package com.gitjoop.core.port;

import java.time.LocalDate;
import org.jspecify.annotations.Nullable;

public interface WelcomeMailPort {

    void sendWelcomeMail(String email, String unsubscribeToken, @Nullable LocalDate digestDate)
            throws MailDeliveryException;
}
