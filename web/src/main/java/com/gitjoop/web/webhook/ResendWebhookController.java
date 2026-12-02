package com.gitjoop.web.webhook;

import com.gitjoop.core.log.LogSafe;
import com.gitjoop.mail.bounce.BounceService;
import com.gitjoop.mail.bounce.InvalidWebhookPayloadException;
import com.gitjoop.mail.bounce.ResendWebhookVerifier;
import com.gitjoop.mail.bounce.WebhookResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

/**
 * Resend 반송 웹훅 수신 {@code POST /webhooks/resend} (02-architecture.md §6.2, F-028).
 *
 * <ul>
 *   <li>서명({@code svix-id}·{@code svix-timestamp}·{@code svix-signature})이 틀리거나 없으면 401이고 아무것도 바꾸지 않는다.
 *       local에서 비밀값이 비어 있으면 모든 요청이 401이다 (01-backend-setup.md §6.2).</li>
 *   <li>서명이 맞으면 처리 결과와 상관없이 200·본문 없음이다(이미 처리한 이벤트, 기록만 하는 이벤트 포함).</li>
 *   <li>서명은 맞지만 본문을 읽을 수 없으면 400이다. 처리 중 예기치 못한 오류는 500이고, Resend가 다시 보내면
 *       이벤트 ID가 저장되지 않았으므로 다시 처리된다.</li>
 *   <li>본문 원문은 서명 검증에 그대로 써야 하므로 문자열로 받는다. 로그에 본문·주소를 쓰지 않고, 예외는 클래스 이름
 *       사슬({@link LogSafe#describe})만 남긴다 (02-architecture.md §4.3).</li>
 * </ul>
 */
@RestController
class ResendWebhookController {

    static final String ID = "svix-id";
    static final String TIMESTAMP = "svix-timestamp";
    static final String SIGNATURE = "svix-signature";
    /** {@code processed_webhook_event.event_id} 열 길이. */
    static final int MAX_EVENT_ID_LENGTH = 200;

    private static final Logger log = LoggerFactory.getLogger(ResendWebhookController.class);

    private final ResendWebhookVerifier verifier;
    private final BounceService bounces;

    ResendWebhookController(ResendWebhookVerifier verifier, BounceService bounces) {
        this.verifier = verifier;
        this.bounces = bounces;
    }

    @PostMapping("/webhooks/resend")
    ResponseEntity<Void> receive(@RequestHeader(name = ID, required = false) String id,
                                 @RequestHeader(name = TIMESTAMP, required = false) String timestamp,
                                 @RequestHeader(name = SIGNATURE, required = false) String signature,
                                 @RequestBody(required = false) String body) {
        if (!verifier.verify(id, timestamp, signature, body)) {
            log.warn("Resend 웹훅 서명 검증 실패{}", verifier.enabled() ? "" : " (웹훅 비밀값 없음: 모든 요청 거절)");
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        if (id.length() > MAX_EVENT_ID_LENGTH) {
            log.warn("Resend 웹훅 이벤트 ID가 {}자를 넘습니다.", MAX_EVENT_ID_LENGTH);
            return ResponseEntity.badRequest().build();
        }
        try {
            WebhookResult result = bounces.handle(id, body);
            log.debug("Resend 웹훅 {} → {}", id, result);
        } catch (InvalidWebhookPayloadException e) {
            log.warn("Resend 웹훅 본문을 읽을 수 없습니다: {} ({})", id, LogSafe.describe(e));
            return ResponseEntity.badRequest().build();
        }
        return ResponseEntity.ok().build();
    }
}
