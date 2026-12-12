package com.gitjoop.batch.schedule;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;

/** BE-062: 배치 시작 외부 연동 확인 실행기는 스레드 1개이고, 앱이 닫히면 진행 중인 확인을 인터럽트한다. 테스트용 동기 실행기. */
class BatchStartCheckExecutorTest {

    @Test
    void 기본_실행기는_batch_start_check_이름의_플랫폼_스레드에서_돈다() throws Exception {
        BatchStartCheckExecutor executor = BatchStartCheckExecutor.platformThread(Duration.ofSeconds(5));
        try {
            CompletableFuture<Thread> ran = new CompletableFuture<>();
            executor.execute(() -> ran.complete(Thread.currentThread()));

            Thread thread = ran.get(5, TimeUnit.SECONDS);
            assertThat(thread.getName()).isEqualTo(BatchStartCheckExecutor.THREAD_NAME);
            assertThat(thread.isVirtual()).isFalse();
        } finally {
            executor.close();
        }
    }

    @Test
    void 앱이_닫히면_진행_중인_확인을_인터럽트하고_새_작업을_받지_않는다() throws Exception {
        AnnotationConfigApplicationContext context =
                new AnnotationConfigApplicationContext(BatchStartCheckExecutorConfiguration.class);
        BatchStartCheckExecutor executor = context.getBean(BatchStartCheckExecutor.class);
        CountDownLatch started = new CountDownLatch(1);
        CompletableFuture<Boolean> interrupted = new CompletableFuture<>();
        executor.execute(() -> {
            started.countDown();
            try {
                Thread.sleep(Duration.ofSeconds(30));
                interrupted.complete(false);
            } catch (InterruptedException e) {
                interrupted.complete(true);
            }
        });
        assertThat(started.await(5, TimeUnit.SECONDS)).isTrue();

        long begin = System.nanoTime();
        context.close();
        Duration waited = Duration.ofNanos(System.nanoTime() - begin);

        assertThat(interrupted.get(5, TimeUnit.SECONDS)).isTrue();
        assertThat(waited).isLessThan(Duration.ofSeconds(5));
        assertThatThrownBy(() -> executor.execute(() -> {})).isInstanceOf(RejectedExecutionException.class);
    }

    @Test
    void 동기_실행기는_부른_스레드에서_바로_실행하고_닫아도_아무_일도_없다() {
        BatchStartCheckExecutor executor = BatchStartCheckExecutor.sync();
        executor.close();
        Thread[] ran = new Thread[1];
        executor.execute(() -> ran[0] = Thread.currentThread());

        assertThat(ran[0]).isSameAs(Thread.currentThread());
    }
}
