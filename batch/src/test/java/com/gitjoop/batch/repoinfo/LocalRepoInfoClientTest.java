package com.gitjoop.batch.repoinfo;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

/** BE-067: local 프로필 가짜는 바깥 요청 없이 요청한 레포마다 같은 순서로 정보를 돌려준다. */
class LocalRepoInfoClientTest {

    private final LocalRepoInfoClient client = new LocalRepoInfoClient();

    @Test
    void node_id_묶음에_요청_순서대로_답한다() {
        assertThat(client.fetchByIds(List.of("R_a", "R_b")))
                .extracting(FetchedRepoInfo::nodeId)
                .containsExactly("R_a", "R_b");
    }

    @Test
    void 이름_묶음에도_답하고_node_id를_만들어_준다() {
        assertThat(client.fetchByNames(List.of(new RepoName("octo", "cat"))))
                .singleElement()
                .satisfies(f -> assertThat(f.info()).isEqualTo(LocalRepoInfoClient.INFO))
                .satisfies(f -> assertThat(f.dailyStat()).isEqualTo(LocalRepoInfoClient.DAILY_STAT))
                .extracting(FetchedRepoInfo::nodeId)
                .isEqualTo("R_local_octo/cat");
    }
}
