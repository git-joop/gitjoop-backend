package com.gitjoop.mail.send;

public interface MailSender {

    MailSendResult send(OutgoingMail mail);
}
