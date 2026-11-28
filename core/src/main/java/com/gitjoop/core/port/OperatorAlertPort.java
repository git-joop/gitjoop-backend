package com.gitjoop.core.port;

import com.gitjoop.core.view.AlertType;
import java.time.LocalDate;

/**
 * 운영자 알림 메일 (02-architecture.md §2.4). 운영자 주소는 설정값 1개.
 * 제목: {@code [{site.name} 운영] {알림 종류} {M/D}}. 구현은 mail 모듈(BE-008)이 한다.
 * 하루 1통 제한은 부르는 쪽(배치 단계)이 상태로 지킨다.
 */
public interface OperatorAlertPort {

    /**
     * @throws MailDeliveryException 보내지 못했을 때
     */
    void sendAlert(AlertType type, LocalDate date, String message);
}
