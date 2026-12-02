package com.gitjoop.core.port;

import com.gitjoop.core.view.AlertType;
import java.time.LocalDate;

/**
 * 운영자 알림 (02-architecture.md §2.4). 디스코드 웹훅으로 보낸다(DEC-26, 01-backend-setup.md §5.4). 메일로는 보내지 않는다.
 * 첫 줄 {@code [{site.name} 운영] {알림 종류} {M/D}}, 빈 줄, 내용. 구현은 mail 모듈({@code com.gitjoop.mail.alert}, BE-031)이 한다.
 * 하루 1통 제한은 부르는 쪽(배치)이 상태·{@code ai_cost_limit_alerted_at}·{@code run_alert}로 지킨다.
 */
public interface OperatorAlertPort {

    /**
     * 보내지 못하면 {@link RuntimeException}(구현은 {@code OperatorAlertException})을 던진다. 다시 보내지 않으며, 부르는 쪽은 로그만 남긴다.
     */
    void sendAlert(AlertType type, LocalDate date, String message);
}
