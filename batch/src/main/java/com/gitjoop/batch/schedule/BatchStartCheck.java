package com.gitjoop.batch.schedule;

import com.gitjoop.core.log.LogSafe;
import com.gitjoop.mail.check.IntegrationCheckService;
import java.time.LocalDate;
import java.util.concurrent.RejectedExecutionException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

@Component
public class BatchStartCheck {

    private static final Logger log = LoggerFactory.getLogger(BatchStartCheck.class);

    private final ObjectProvider<IntegrationCheckService> integrationCheck;
    private final BatchStartCheckExecutor executor;

    public BatchStartCheck(ObjectProvider<IntegrationCheckService> integrationCheck, BatchStartCheckExecutor executor) {
        this.integrationCheck = integrationCheck;
        this.executor = executor;
    }

    void start(LocalDate runDate) {
        IntegrationCheckService check = integrationCheck.getIfAvailable();
        if (check == null) {
            return;
        }
        try {
            executor.execute(() -> checkIntegrations(check, runDate));
        } catch (RejectedExecutionException e) {
            log.warn("배치 시작 외부 연동 확인을 시작하지 못함 ({}): 앱이 닫히는 중", runDate);
        }
    }

    private static void checkIntegrations(IntegrationCheckService check, LocalDate runDate) {
        try {
            check.checkOnBatchStart(runDate);
        } catch (RuntimeException e) {
            log.error("배치 시작 외부 연동 확인 실패 ({}, {})", runDate, LogSafe.describe(e));
        }
    }
}
