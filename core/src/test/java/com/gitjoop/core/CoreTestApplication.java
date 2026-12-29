package com.gitjoop.core;

import com.gitjoop.core.inquiry.RecordingInquiryAlerts;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;

/** core 모듈 테스트용 설정 시작점 (app 모듈의 실행 클래스를 쓸 수 없으므로). 운영자 알림 구현은 mail에 있어 가짜를 둔다. */
@SpringBootApplication
public class CoreTestApplication {

    @Bean
    RecordingInquiryAlerts recordingInquiryAlerts() {
        return new RecordingInquiryAlerts();
    }
}
