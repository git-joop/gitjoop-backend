package com.gitjoop.batch.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

class AdminBatchExecutorTest {

    @Test
    void 기본_실행기는_admin_batch_이름의_플랫폼_스레드에서_돈다() throws Exception {
        AdminBatchExecutor executor = AdminBatchExecutor.platformThread(Duration.ofSeconds(5));
        try {
            CompletableFuture<Thread> ran = new CompletableFuture<>();
            executor.execute(() -> ran.complete(Thread.currentThread()));

            Thread thread = ran.get(5, TimeUnit.SECONDS);
            assertThat(thread.getName()).isEqualTo(AdminBatchExecutor.THREAD_NAME);
            assertThat(thread.isVirtual()).isFalse();
        } finally {
            executor.close();
        }
    }

    @Test
    void 닫은_뒤에는_작업을_받지_않고_여러_번_닫아도_된다() {
        AdminBatchExecutor executor = AdminBatchExecutor.platformThread(Duration.ofSeconds(5));
        executor.close();
        executor.close();

        assertThatThrownBy(() -> executor.execute(() -> {})).isInstanceOf(RejectedExecutionException.class);
    }

    @Test
    void 동기_실행기는_부른_스레드에서_바로_실행한다() {
        Thread[] ran = new Thread[1];
        AdminBatchExecutor.sync().execute(() -> ran[0] = Thread.currentThread());

        assertThat(ran[0]).isSameAs(Thread.currentThread());
    }
}
