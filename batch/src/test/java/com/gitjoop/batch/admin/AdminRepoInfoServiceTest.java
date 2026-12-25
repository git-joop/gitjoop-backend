package com.gitjoop.batch.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.gitjoop.batch.repoinfo.RepoImageFetcher;
import com.gitjoop.batch.repoinfo.RepoInfoClient;
import com.gitjoop.batch.repoinfo.RepoInfoRefresher;
import com.gitjoop.batch.support.Pauser;
import com.gitjoop.core.intro.IntroductionRepository;
import com.gitjoop.core.port.OperatorAlertPort;
import com.gitjoop.core.port.RepoInfoRefreshResult;
import com.gitjoop.core.repo.RepoDailyStatRepository;
import com.gitjoop.core.repo.RepoRepository;
import com.gitjoop.core.testsupport.TestGitjoopProperties;
import com.gitjoop.core.trending.TrendingEntryRepository;
import java.time.Clock;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;

/** BE-067: 관리 실행 "레포 정보 갱신 지금 실행"은 관리 실행 스레드에서 돌고, 이미 돌고 있으면 ALREADY_RUNNING을 돌려준다. */
class AdminRepoInfoServiceTest {

    @Test
    void 관리_실행_스레드에서_돌고_도는_동안_다시_부르면_ALREADY_RUNNING이다() throws InterruptedException {
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        AtomicReference<String> thread = new AtomicReference<>();
        IntroductionRepository introductions = mock(IntroductionRepository.class);
        when(introductions.findArchivedRepos()).thenAnswer(inv -> {
            thread.set(Thread.currentThread().getName());
            entered.countDown();
            release.await(10, TimeUnit.SECONDS);
            return List.of();
        });
        PlatformTransactionManager tm = mock(PlatformTransactionManager.class);
        when(tm.getTransaction(any())).thenReturn(mock(TransactionStatus.class));
        RepoInfoRefresher refresher = new RepoInfoRefresher(
                mock(RepoInfoClient.class),
                mock(RepoImageFetcher.class),
                mock(RepoRepository.class),
                introductions,
                mock(TrendingEntryRepository.class),
                mock(RepoDailyStatRepository.class),
                mock(OperatorAlertPort.class),
                tm,
                Clock.systemUTC(),
                new DefaultListableBeanFactory().getBeanProvider(Pauser.class),
                TestGitjoopProperties.bind("gitjoop.repo-info.batch-size=50"));
        AdminRepoInfoService service = new AdminRepoInfoService(refresher, AdminBatchExecutor.platformThread());
        try {
            assertThat(service.refreshRepoInfoNow()).isEqualTo(RepoInfoRefreshResult.STARTED);
            assertThat(entered.await(10, TimeUnit.SECONDS)).isTrue();

            assertThat(service.refreshRepoInfoNow()).isEqualTo(RepoInfoRefreshResult.ALREADY_RUNNING);
            assertThat(thread.get()).isEqualTo(AdminBatchExecutor.THREAD_NAME);

            release.countDown();
            for (int i = 0; i < 100 && refresher.isRunning(); i++) {
                Thread.sleep(50);
            }
            assertThat(refresher.isRunning()).isFalse();
            assertThat(service.refreshRepoInfoNow()).isEqualTo(RepoInfoRefreshResult.STARTED);
        } finally {
            release.countDown();
            service.destroy();
        }
    }
}
