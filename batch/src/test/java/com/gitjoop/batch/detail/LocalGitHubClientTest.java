package com.gitjoop.batch.detail;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import com.gitjoop.core.repo.RepoDocumentKind;
import com.gitjoop.core.testsupport.MutableClock;
import java.time.Instant;
import org.junit.jupiter.api.Test;

/** local 가짜 클라이언트: 네트워크 없이 어떤 레포든 고정된 기본 정보·README·정식 릴리스 1개, CHANGELOG 없음. */
class LocalGitHubClientTest {

    final MutableClock clock = new MutableClock(Instant.parse("2026-11-24T21:00:00Z"));
    final LocalGitHubClient client = new LocalGitHubClient(clock);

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

    /** BE-121: 가짜 레포 1개만 보안·시작하기 문서를 돌려주고, 고르기 규칙을 그대로 지난다. */
    @Test
    void 가짜_레포_1개는_보안과_시작하기_문서를_돌려주고_나머지는_문서가_없다() {
        String readme = client.fetchReadme("obra", "superpowers").orElseThrow();
        assertThat(new RepoDocFetcher(client).fetch("obra", "superpowers", readme))
                .extracting(FetchedRepoDoc::kind, FetchedRepoDoc::path)
                .containsExactly(
                        tuple(RepoDocumentKind.SECURITY, "docs/security.md"),
                        tuple(RepoDocumentKind.START, "docs/getting-started.md"));

        assertThat(client.fetchFiles("a", "b")).isEmpty();
        assertThat(client.fetchDocument("a", "b", "docs/security.md")).isEmpty();
    }

    /** BE-108: 14일 근거 기준 안에 늘 들도록, 부를 때마다 그 시각의 7일 전을 돌려준다. */
    @Test
    void 릴리스_발행일은_부른_시각의_7일_전이다() {
        assertThat(client.fetchReleases("a", "b"))
                .extracting(GitHubRelease::publishedAt)
                .containsExactly(Instant.parse("2026-11-17T21:00:00Z"));

        clock.set(Instant.parse("2026-12-24T21:00:00Z"));

        assertThat(client.fetchReleases("a", "b"))
                .extracting(GitHubRelease::publishedAt)
                .containsExactly(Instant.parse("2026-12-17T21:00:00Z"));
    }
}
