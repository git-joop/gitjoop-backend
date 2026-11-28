package com.gitjoop.core.port;

/**
 * 인증 메일 보내기 (F-003). 구독 도메인(core)이 부르고, 구현은 mail 모듈(BE-008)이 한다.
 * 인증 주소 형식: {@code {public-base-url}/subscribe/verify?token={인증 토큰}} (02-architecture.md §5.1).
 */
public interface VerificationMailPort {

    /**
     * @param email     받는 주소
     * @param verifyUrl 인증 주소 (토큰 포함)
     * @throws MailDeliveryException 보내지 못했을 때
     */
    void sendVerificationMail(String email, String verifyUrl);
}
