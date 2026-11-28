package com.gitjoop.mail.send;

/**
 * 메일 1통 보내기. 구현은 BE-008: Resend(HTTP API), local 프로필은 파일로 저장 (01-backend-setup.md §5.2, §8).
 * 다시 보내기는 하지 않는다. 실패하면 {@link MailSendException}을 던지고, 부르는 쪽이 그 행을 실패로 둔다 (F-006).
 */
public interface MailSender {

    MailSendResult send(OutgoingMail mail);
}
