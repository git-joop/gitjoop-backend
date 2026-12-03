package com.gitjoop.batch.admin;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.core.port.BatchStartResult;
import com.gitjoop.core.run.DailyRun;
import com.gitjoop.core.run.DailyRunStatus;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;

/** BE-040 수용 기준(동기 실행기, 가짜 외부 연동): 미리보기 모드가 꺼졌을 때 관리 배치 실행은 구독자마다 1통이다. */
@TestPropertySource(properties = "gitjoop.mail.preview-mode=false")
class AdminBatchSubscriberFlowTest extends AdminFlowTestSupport {

    @Test
    void 미리보기_모드가_꺼졌으면_행이_없는_지난_날짜를_실행해_구독자마다_1통이고_다시_실행해도_더_가지_않는다() {
        assertThat(admin.startDailyBatch(PAST)).isEqualTo(BatchStartResult.STARTED);

        assertThat(status(PAST)).isEqualTo(DailyRunStatus.SENT);
        assertThat(run(PAST).getPreview()).isFalse();
        assertThat(mail.recipients()).containsExactlyInAnyOrderElementsOf(SUBSCRIBERS);

        assertThat(admin.startDailyBatch(PAST)).isEqualTo(BatchStartResult.ALREADY_SENT);
        assertThat(mail.sent).hasSize(SUBSCRIBERS.size());
    }

    @Test
    void ANALYZING에서_SEND_MISSED가_된_날을_실행하면_preview를_지금_설정으로_다시_고정해_구독자마다_1통이다() {
        sendMissedWhileAnalyzing(true); // 그때는 미리보기로 고정되어 있었음

        assertThat(admin.startDailyBatch(PAST)).isEqualTo(BatchStartResult.STARTED);

        DailyRun after = run(PAST);
        assertThat(after.getStatus()).isEqualTo(DailyRunStatus.SENT);
        assertThat(after.getPreview()).isFalse();
        assertThat(trending.calls).hasValue(0);
        assertThat(github.calls).hasValue(0);
        assertThat(llm.requests).hasSize(5);
        assertThat(mail.recipients()).containsExactlyInAnyOrderElementsOf(SUBSCRIBERS);
    }
}
