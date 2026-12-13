package com.gitjoop.batch.detail;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withResourceNotFound;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

/** GitHub REST API 호출. 실제 API는 부르지 않고 {@link MockRestServiceServer}로 확인한다 (BE-004 수용 기준). */
class RestGitHubClientTest {

    static final String BASE = "https://api.github.test";

    MockRestServiceServer server;
    RestGitHubClient client;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        client = new RestGitHubClient(builder, BASE, "secret-token");
    }

    @Test
    void 기본_정보를_토큰과_함께_요청해_읽는다() {
        server.expect(requestTo(BASE + "/repos/octo/cat"))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header("Authorization", "Bearer secret-token"))
                .andExpect(header("X-GitHub-Api-Version", RestGitHubClient.API_VERSION))
                .andRespond(withSuccess("""
                        {"full_name":"octo/cat","description":"고양이","created_at":"2024-03-01T10:00:00Z",
                         "stargazers_count":1234,"license":{"key":"mit"},"topics":["a"]}""", MediaType.APPLICATION_JSON));

        GitHubRepoInfo info = client.fetchRepo("octo", "cat");

        assertThat(info).isEqualTo(new GitHubRepoInfo("octo/cat", "고양이", Instant.parse("2024-03-01T10:00:00Z"), 1234));
        server.verify();
    }

    @Test
    void 기본_정보의_node_id를_읽는다() {
        server.expect(requestTo(BASE + "/repos/octo/cat")).andRespond(withSuccess("""
                        {"full_name":"octo/cat","node_id":"R_kgDOabc","description":"고양이",
                         "created_at":"2024-03-01T10:00:00Z","stargazers_count":1234}""", MediaType.APPLICATION_JSON));

        assertThat(client.fetchRepo("octo", "cat").nodeId()).isEqualTo("R_kgDOabc");
    }

    @Test
    void README는_원문으로_받고_없으면_비어_있다() {
        server.expect(requestTo(BASE + "/repos/octo/cat/readme"))
                .andExpect(header("Accept", RestGitHubClient.RAW))
                .andRespond(withSuccess("# 고양이\n설명", MediaType.TEXT_PLAIN));
        server.expect(requestTo(BASE + "/repos/octo/dog/readme")).andRespond(withResourceNotFound());

        assertThat(client.fetchReadme("octo", "cat")).contains("# 고양이\n설명");
        assertThat(client.fetchReadme("octo", "dog")).isEmpty();
        server.verify();
    }

    @Test
    void 루트의_CHANGELOG_파일을_찾아_원문을_받는다() {
        server.expect(requestTo(BASE + "/repos/octo/cat/contents/"))
                .andRespond(withSuccess("""
                        [{"name":"README.md","path":"README.md","type":"file"},
                         {"name":"changelog","path":"changelog","type":"dir"},
                         {"name":"CHANGELOG.md","path":"CHANGELOG.md","type":"file"}]""", MediaType.APPLICATION_JSON));
        server.expect(requestTo(BASE + "/repos/octo/cat/contents/CHANGELOG.md"))
                .andExpect(header("Accept", RestGitHubClient.RAW))
                .andRespond(withSuccess("## 1.0.0\n- 처음", MediaType.TEXT_PLAIN));

        assertThat(client.fetchChangelog("octo", "cat")).contains("## 1.0.0\n- 처음");
        server.verify();
    }

    @Test
    void 루트에_CHANGELOG_후보가_여럿이면_md를_먼저_그다음_이름순으로_고른다() {
        server.expect(requestTo(BASE + "/repos/octo/cat/contents/"))
                .andRespond(withSuccess("""
                        [{"name":"changelog.txt","path":"changelog.txt","type":"file"},
                         {"name":"CHANGELOG","path":"CHANGELOG","type":"file"},
                         {"name":"Changelog.md","path":"Changelog.md","type":"file"}]""", MediaType.APPLICATION_JSON));
        server.expect(requestTo(BASE + "/repos/octo/cat/contents/Changelog.md"))
                .andRespond(withSuccess("md", MediaType.TEXT_PLAIN));
        server.expect(requestTo(BASE + "/repos/octo/dog/contents/"))
                .andRespond(withSuccess("""
                        [{"name":"changelog.txt","path":"changelog.txt","type":"file"},
                         {"name":"CHANGELOG","path":"CHANGELOG","type":"file"}]""", MediaType.APPLICATION_JSON));
        server.expect(requestTo(BASE + "/repos/octo/dog/contents/CHANGELOG"))
                .andRespond(withSuccess("plain", MediaType.TEXT_PLAIN));

        assertThat(client.fetchChangelog("octo", "cat")).contains("md");
        assertThat(client.fetchChangelog("octo", "dog")).contains("plain");
        server.verify();
    }

    @Test
    void 응답에_charset이_없어도_README와_CHANGELOG를_UTF_8로_읽는다() {
        byte[] korean = "# 고양이\n- 한글".getBytes(StandardCharsets.UTF_8);
        server.expect(requestTo(BASE + "/repos/octo/cat/readme"))
                .andRespond(withSuccess(korean, MediaType.APPLICATION_OCTET_STREAM));
        server.expect(requestTo(BASE + "/repos/octo/cat/contents/"))
                .andRespond(withSuccess("""
                        [{"name":"CHANGELOG.md","path":"CHANGELOG.md","type":"file"}]""", MediaType.APPLICATION_JSON));
        server.expect(requestTo(BASE + "/repos/octo/cat/contents/CHANGELOG.md"))
                .andRespond(withSuccess(korean, MediaType.APPLICATION_OCTET_STREAM));

        assertThat(client.fetchReadme("octo", "cat")).contains("# 고양이\n- 한글");
        assertThat(client.fetchChangelog("octo", "cat")).contains("# 고양이\n- 한글");
        server.verify();
    }

    @Test
    void CHANGELOG가_없으면_정상으로_비어_있다() {
        server.expect(requestTo(BASE + "/repos/octo/cat/contents/"))
                .andRespond(withSuccess("""
                        [{"name":"README.md","path":"README.md","type":"file"}]""", MediaType.APPLICATION_JSON));
        server.expect(requestTo(BASE + "/repos/octo/empty/contents/")).andRespond(withResourceNotFound());

        assertThat(client.fetchChangelog("octo", "cat")).isEmpty();
        assertThat(client.fetchChangelog("octo", "empty")).isEmpty();
        server.verify();
    }

    @Test
    void 릴리스를_draft_prerelease_표시와_함께_읽는다() {
        server.expect(requestTo(BASE + "/repos/octo/cat/releases?per_page=" + RestGitHubClient.RELEASES_PER_PAGE))
                .andRespond(withSuccess("""
                        [{"tag_name":"v2.0.0-rc1","name":"RC","body":"rc","html_url":"https://github.com/octo/cat/releases/tag/v2.0.0-rc1",
                          "published_at":"2026-11-20T00:00:00Z","draft":false,"prerelease":true},
                         {"tag_name":"v1.1.0","name":null,"body":null,"html_url":null,
                          "published_at":null,"draft":true,"prerelease":false},
                         {"tag_name":"v1.0.0","name":"첫","body":"- 처음","html_url":"https://github.com/octo/cat/releases/tag/v1.0.0",
                          "published_at":"2026-10-01T00:00:00Z","draft":false,"prerelease":false}]""", MediaType.APPLICATION_JSON));

        List<GitHubRelease> releases = client.fetchReleases("octo", "cat");

        assertThat(releases).extracting(GitHubRelease::tag).containsExactly("v2.0.0-rc1", "v1.1.0", "v1.0.0");
        assertThat(releases.get(0).prerelease()).isTrue();
        assertThat(releases.get(1).draft()).isTrue();
        assertThat(releases.get(2))
                .isEqualTo(new GitHubRelease(
                        "v1.0.0",
                        "첫",
                        "- 처음",
                        "https://github.com/octo/cat/releases/tag/v1.0.0",
                        Instant.parse("2026-10-01T00:00:00Z"),
                        false,
                        false));
        assertThat(GitHubDetailStep.formalReleases(releases))
                .extracting(GitHubRelease::tag)
                .containsExactly("v1.0.0");
        server.verify();
    }

    @Test
    void 서버_오류와_없는_레포는_GitHubClientException이다() {
        server.expect(requestTo(BASE + "/repos/octo/cat")).andRespond(withServerError());
        server.expect(requestTo(BASE + "/repos/octo/cat/readme")).andRespond(withServerError());
        server.expect(requestTo(BASE + "/repos/octo/gone")).andRespond(withResourceNotFound());

        assertThatThrownBy(() -> client.fetchRepo("octo", "cat")).isInstanceOf(GitHubClientException.class);
        assertThatThrownBy(() -> client.fetchReadme("octo", "cat")).isInstanceOf(GitHubClientException.class);
        assertThatThrownBy(() -> client.fetchRepo("octo", "gone")).isInstanceOf(GitHubClientException.class);
        server.verify();
    }
}
