package com.gitjoop.mail.send;

/** @param messageId 메일 서비스가 돌려준 메시지 ID (반송 웹훅 연결용). 파일 저장이면 파일 이름 등 */
public record MailSendResult(String messageId) {}
