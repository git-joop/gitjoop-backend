package com.gitjoop.batch.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.gitjoop.batch.describe.DescribeJob;
import com.gitjoop.core.port.RepoDescriptionRegenerateResult;
import com.gitjoop.core.port.RepoDescriptionRunResult;
import org.junit.jupiter.api.Test;

/** BE-069: 관리 실행 "레포 설명 작업 지금 실행"(꺼져 있으면 DISABLED)과 다시 만들기 결과. */
class AdminRepoDescriptionServiceTest {

    private final DescribeJob job = mock(DescribeJob.class);
    private final AdminRepoDescriptionService service = new AdminRepoDescriptionService(job, AdminBatchExecutor.sync());

    @Test
    void since가_비어_꺼져_있으면_DISABLED이고_작업을_시작하지_않는다() {
        when(job.enabled()).thenReturn(false);

        assertThat(service.runRepoDescriptionsNow()).isEqualTo(RepoDescriptionRunResult.DISABLED);
        verify(job, never()).startIn(any());
    }

    @Test
    void 켜져_있으면_관리_실행_스레드에서_시작하고_이미_돌면_ALREADY_RUNNING이다() {
        when(job.enabled()).thenReturn(true);
        when(job.startIn(any())).thenReturn(true, false);

        assertThat(service.runRepoDescriptionsNow()).isEqualTo(RepoDescriptionRunResult.STARTED);
        assertThat(service.runRepoDescriptionsNow()).isEqualTo(RepoDescriptionRunResult.ALREADY_RUNNING);
    }

    @Test
    void 다시_만들기는_작업의_결과를_그대로_돌려준다() {
        when(job.regenerate("octo/cat")).thenReturn(RepoDescriptionRegenerateResult.COST_LIMIT);

        assertThat(service.regenerateDescription("octo/cat")).isEqualTo(RepoDescriptionRegenerateResult.COST_LIMIT);
    }
}
