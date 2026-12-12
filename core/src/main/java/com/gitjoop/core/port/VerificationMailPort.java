package com.gitjoop.core.port;

public interface VerificationMailPort {

    void sendVerificationMail(String email, String verifyUrl) throws MailDeliveryException;
}
