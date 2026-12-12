package com.gitjoop.batch.schedule;

import com.gitjoop.batch.analyze.AnalyzeStep;
import com.gitjoop.batch.collect.CollectStep;
import com.gitjoop.batch.detail.DetailStep;
import com.gitjoop.batch.select.SelectStep;
import com.gitjoop.batch.send.PrepareStep;
import com.gitjoop.batch.send.SendStep;
import com.gitjoop.core.port.AlertType;
import com.gitjoop.core.port.OperatorAlertPort;
import com.gitjoop.core.run.DailyRunRepository;
import java.time.LocalDate;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 가짜 단계 6개와 가짜 운영자 알림. 단계는 상태를 바꾸지 않고, 불릴 때 {@code "단계@그때 상태"}를 기록한다.
 * 단계마다 다음 호출에서 할 일(예외 던지기, 시계 바꾸기 등)을 {@link StepLog#onNext}로 정할 수 있다.
 */
@Configuration(proxyBeanMethods = false)
class FakeSteps {

    /** 단계 호출 기록과 다음 호출 때 할 일. */
    static class StepLog {
        private final DailyRunRepository runs;
        final List<String> calls = new CopyOnWriteArrayList<>();
        final List<String> alerts = new CopyOnWriteArrayList<>();
        final List<AlertType> alertTypes = new CopyOnWriteArrayList<>();
        /** AI 분석 단계가 받은 07:50 마감 인자({@link AnalyzeStep#run(long, boolean)}), 불린 순서대로. */
        final List<Boolean> analyzeDeadlines = new CopyOnWriteArrayList<>();

        private final Map<String, Deque<Runnable>> next = new HashMap<>();
        volatile CollectStep.Result collectResult = CollectStep.Result.SUCCESS;
        volatile RuntimeException alertFailure;

        StepLog(DailyRunRepository runs) {
            this.runs = runs;
        }

        void reset() {
            calls.clear();
            alerts.clear();
            alertTypes.clear();
            analyzeDeadlines.clear();
            synchronized (next) {
                next.clear();
            }
            collectResult = CollectStep.Result.SUCCESS;
            alertFailure = null;
        }

        /** {@code step}의 다음 호출에서 기록한 뒤 {@code action}을 한다(차례로 쌓임). */
        void onNext(String step, Runnable action) {
            synchronized (next) {
                next.computeIfAbsent(step, k -> new ArrayDeque<>()).add(action);
            }
        }

        List<String> steps() {
            List<String> names = new ArrayList<>();
            calls.forEach(c -> names.add(c.substring(0, c.indexOf('@'))));
            return names;
        }

        void called(String step, long runId) {
            calls.add(step + "@" + runs.findById(runId).orElseThrow().getStatus());
            Runnable action;
            synchronized (next) {
                Deque<Runnable> queue = next.get(step);
                action = queue == null ? null : queue.poll();
            }
            if (action != null) {
                action.run();
            }
        }
    }

    @Bean
    StepLog stepLog(DailyRunRepository runs) {
        return new StepLog(runs);
    }

    @Bean
    CollectStep collectStep(StepLog log) {
        return runId -> {
            log.called("collect", runId);
            return log.collectResult;
        };
    }

    @Bean
    SelectStep selectStep(StepLog log) {
        return runId -> {
            log.called("select", runId);
            return SelectStep.Result.SELECTED;
        };
    }

    @Bean
    DetailStep detailStep(StepLog log) {
        return runId -> log.called("detail", runId);
    }

    @Bean
    AnalyzeStep analyzeStep(StepLog log) {
        return new AnalyzeStep() {
            @Override
            public void run(long runId) {
                run(runId, true);
            }

            @Override
            public void run(long runId, boolean deadline) {
                log.analyzeDeadlines.add(deadline);
                log.called("analyze", runId);
            }
        };
    }

    @Bean
    PrepareStep prepareStep(StepLog log) {
        return runId -> log.called("prepare", runId);
    }

    @Bean
    SendStep sendStep(StepLog log) {
        return runId -> {
            log.called("send", runId);
            return new SendStep.Result(1, 0, 0);
        };
    }

    @Bean
    OperatorAlertPort operatorAlertPort(StepLog log) {
        return new OperatorAlertPort() {
            @Override
            public void sendAlert(AlertType type, LocalDate date, String message) {
                log.alertTypes.add(type);
                log.alerts.add(type + " " + date + " " + message);
                if (log.alertFailure != null) {
                    throw log.alertFailure;
                }
            }

            @Override
            public void checkConnection() {}
        };
    }
}
