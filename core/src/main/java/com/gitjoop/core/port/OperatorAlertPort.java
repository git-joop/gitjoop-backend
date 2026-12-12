package com.gitjoop.core.port;

import com.gitjoop.core.view.AlertType;
import java.time.LocalDate;

public interface OperatorAlertPort {

    /** @throws RuntimeException 보내지 못했을 때. 다시 보내지 않으니 부르는 쪽은 로그만 남긴다 */
    void sendAlert(AlertType type, LocalDate date, String message);

    void checkConnection();
}
