package com.gitjoop.batch.detail;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** local 가짜 클라이언트: 네트워크 없이 어떤 레포든 고정된 기본 정보·README·정식 릴리스 1개, CHANGELOG 없음. */
class LocalGitHubClientTest {

    final LocalGitHubClient client = new LocalGitHubClient();

    @Test
    void 어떤_레포든_고정된_값을_돌려준다() {
        assertThat(client.fetchRepo("any", "repo").fullName()).isEqualTo("any/repo");
        assertThat(client.fetchRepo("any", "repo").createdAt()).isEqualTo(LocalGitHubClient.CREATED_AT);
        assertThat(client.fetchReadme("a", "b"))
                .hasValueSatisfying(readme -> assertThat(readme).contains("# 가짜 레포"));
        assertThat(client.fetchReadme("a", "b")).isEqualTo(client.fetchReadme("c", "d"));
        assertThat(client.fetchChangelog("a", "b")).isEmpty();
        assertThat(GitHubDetailStep.formalReleases(client.fetchReleases("a", "b")))
                .singleElement()
                .satisfies(r -> assertThat(r.tag()).isEqualTo(LocalGitHubClient.RELEASE_TAG));
    }
}
