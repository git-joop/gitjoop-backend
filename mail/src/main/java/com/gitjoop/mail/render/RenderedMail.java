package com.gitjoop.mail.render;

/**
 * 렌더링한 메일 내용.
 *
 * @param html HTML 본문. 텍스트만 보내는 메일(운영자 알림)은 {@code null}
 * @param text 텍스트 본문 (text/plain, 03-frontend-stack.md §4)
 */
public record RenderedMail(String subject, String html, String text) {}
