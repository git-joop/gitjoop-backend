package com.gitjoop.mail.bounce;

/** 서명은 맞지만 본문을 웹훅 이벤트로 읽을 수 없다. 메시지에 본문(이메일 주소가 담길 수 있음)을 넣지 않는다. */
public class InvalidWebhookPayloadException extends RuntimeException {

    public InvalidWebhookPayloadException(String message, Throwable cause) {
        super(message, cause);
    }
}
