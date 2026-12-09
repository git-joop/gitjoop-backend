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

@RestController
class ResendWebhookController {

    static final String ID = "svix-id";
    static final String TIMESTAMP = "svix-timestamp";
    static final String SIGNATURE = "svix-signature";
    static final int MAX_EVENT_ID_LENGTH = 200;

    private static final Logger log = LoggerFactory.getLogger(ResendWebhookController.class);

    private final ResendWebhookVerifier verifier;
    private final BounceService bounces;

    ResendWebhookController(ResendWebhookVerifier verifier, BounceService bounces) {
        this.verifier = verifier;
        this.bounces = bounces;
    }

    @PostMapping("/webhooks/resend")
    ResponseEntity<Void> receive(
            @RequestHeader(name = ID, required = false) String id,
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
