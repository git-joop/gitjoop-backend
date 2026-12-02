package com.gitjoop.core.subscription;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.core.task.TaskRejectedException;

/**
 * BE-021 수용 기준: 앱 종료(컨텍스트 닫기) 때 진행 중인 인증 메일 발송 작업이 끝날 때까지(최대 10초) 기다린다.
 * 닫힌 뒤에는 새 작업을 받지 않는다.
 */
class VerificationMailExecutorShutdownTest {

    @Test
    void 컨텍스트를_닫으면_진행_중인_발송이_끝날_때까지_기다린다() throws Exception {
        AnnotationConfigApplicationContext context =
                new AnnotationConfigApplicationContext(VerificationMailExecutorConfiguration.class);
        VerificationMailExecutor executor = context.getBean(VerificationMailExecutor.class);
        CountDownLatch started = new CountDownLatch(1);
        AtomicBoolean finished = new AtomicBoolean();
        executor.execute(() -> {
            started.countDown();
            sleep(Duration.ofMillis(800));
            finished.set(true);
        });
        assertThat(started.await(5, TimeUnit.SECONDS)).isTrue();

        long begin = System.nanoTime();
        context.close();
        Duration waited = Duration.ofNanos(System.nanoTime() - begin);

        assertThat(finished).as("닫기가 진행 중인 발송을 기다림").isTrue();
        assertThat(waited).isGreaterThanOrEqualTo(Duration.ofMillis(300));
        assertThatThrownBy(() -> executor.execute(() -> { }))
                .as("닫힌 뒤에는 새 작업을 받지 않음")
                .isInstanceOf(TaskRejectedException.class);
    }

    @Test
    void 기본_종료_대기_시간은_10초() {
        assertThat(VerificationMailExecutor.TERMINATION_TIMEOUT).isEqualTo(Duration.ofSeconds(10));
    }

    @Test
    void 종료_대기_시간이_지나면_끝나지_않은_발송을_더_기다리지_않는다() throws Exception {
        VerificationMailExecutor executor = VerificationMailExecutor.virtualThreads(Duration.ofMillis(200));
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        executor.execute(() -> {
            started.countDown();
            try {
                release.await(30, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });
        assertThat(started.await(5, TimeUnit.SECONDS)).isTrue();

        long begin = System.nanoTime();
        executor.close();
        Duration waited = Duration.ofNanos(System.nanoTime() - begin);
        release.countDown();

        assertThat(waited).isGreaterThanOrEqualTo(Duration.ofMillis(150)).isLessThan(Duration.ofSeconds(5));
    }

    @Test
    void 동기_실행기는_닫아도_아무_일도_없다() throws Exception {
        VerificationMailExecutor executor = VerificationMailExecutor.sync();
        executor.close();
        AtomicBoolean ran = new AtomicBoolean();
        executor.execute(() -> ran.set(true));
        assertThat(ran).isTrue();
    }

    private static void sleep(Duration duration) {
        try {
            Thread.sleep(duration);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
