package com.gitjoop.mail.alert;

/**
 * 운영자 알림을 보내지 못함 (BE-031). 메시지에는 웹훅 주소를 넣지 않고 HTTP 상태나 예외 클래스 이름 사슬만 넣는다.
 * 원래 예외의 메시지에 주소가 들어 있을 수 있어(예: {@code I/O error on POST request for "https://…"}) 원인으로 붙이지 않는다.
 */
public class OperatorAlertException extends RuntimeException {

    public OperatorAlertException(String message) {
        super(message);
    }
}
