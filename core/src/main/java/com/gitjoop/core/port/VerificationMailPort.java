package com.gitjoop.core.port;

public interface VerificationMailPort {

    /** @throws MailDeliveryException 보내지 못했을 때 */
    void sendVerificationMail(String email, String verifyUrl);
}
