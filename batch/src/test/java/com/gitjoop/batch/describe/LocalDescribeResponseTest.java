package com.gitjoop.batch.describe;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.batch.analyze.LlmRequest;
import com.gitjoop.batch.analyze.LocalLlmClient;
import org.junit.jupiter.api.Test;

/** BE-069: local 가짜 AI는 레포 설명·판단 요청에 읽을 수 있는 응답을 돌려준다(관리 페이지에서 돌려 볼 수 있게). */
class LocalDescribeResponseTest {

    @Test
    void 레포_설명_요청과_판단_요청에_각각_읽을_수_있는_응답을_돌려준다() {
        LocalLlmClient local = new LocalLlmClient();

        String describe = local.complete(new LlmRequest("s", "u", DescribePrompt.DESCRIBE_SCHEMA, 1))
                .text();
        String judge = local.complete(new LlmRequest("s", "u", DescribePrompt.JUDGE_SCHEMA, 1))
                .text();

        assertThat(DescribeOutput.read(describe).content()).isNotNull();
        assertThat(DescribeOutput.readJudgement(judge).judgement()).isNotNull();
    }
}
