package com.gitjoop.batch.detail;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withResourceNotFound;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.SequenceInputStream;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Iterator;
import java.util.List;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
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

    // ── 레포 문서 (BE-121) ───────────────────────────────────

    static final String TREE = BASE + "/repos/octo/cat/git/trees/HEAD?recursive=1";

    @Test
    void 파일_목록에서_경로_모드_종류_크기만_읽고_잘린_목록도_받은_만큼_돌려준다() {
        server.expect(requestTo(TREE))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header("Accept", RestGitHubClient.JSON))
                .andExpect(header("Authorization", "Bearer secret-token"))
                .andRespond(withSuccess("""
                        {"sha":"a","extra":{"tree":[{"path":"가짜"}]},"tree":[
                         {"path":"docs","mode":"040000","type":"tree","sha":"b","url":"u"},
                         {"path":"docs/보안.md","mode":"100644","type":"blob","sha":"c","size":1234,"more":{"size":9},"url":"u"},
                         {"path":"link.md","mode":"120000","type":"blob","size":12}],"truncated":true}""", MediaType.APPLICATION_JSON));

        assertThat(client.fetchFiles("octo", "cat"))
                .containsExactly(
                        new RepoFile("docs", "040000", "tree", 0),
                        new RepoFile("docs/보안.md", "100644", "blob", 1234),
                        new RepoFile("link.md", "120000", "blob", 12));
        server.verify();
    }

    @Test
    void 항목_20000개의_파일_목록을_스트림에서_읽는다() {
        InputStream body = treeOf(20_000);
        server.expect(requestTo(TREE))
                .andRespond(withSuccess(new InputStreamResource(body), MediaType.APPLICATION_JSON));

        List<RepoFile> files = client.fetchFiles("octo", "cat");

        assertThat(files).hasSize(20_000);
        assertThat(files.getFirst()).isEqualTo(new RepoFile("docs/page-0.md", "100644", "blob", 1000));
        assertThat(files.getLast()).isEqualTo(new RepoFile("docs/page-19999.md", "100644", "blob", 20_999));
        server.verify();
    }

    /** 앞에서 모양이 틀어진 목록: 스트림에서 읽으면 뒤가 남고, 문자열로 다 받으면 끝까지 읽힌다. */
    @Test
    void 파일_목록을_끝까지_받아_두지_않고_스트림에서_읽는다() throws IOException {
        InputStream rest = treeOf(20_000);
        InputStream broken = new ByteArrayInputStream("{\"tree\":[x".getBytes(StandardCharsets.UTF_8));
        server.expect(requestTo(TREE))
                .andRespond(withSuccess(
                        new InputStreamResource(new SequenceInputStream(broken, rest)), MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> client.fetchFiles("octo", "cat")).isInstanceOf(GitHubClientException.class);

        assertThat(rest.read()).as("읽지 않은 뒷부분이 남아 있음").isNotEqualTo(-1);
        server.verify();
    }

    /** 응답을 통째로 만들지 않고 항목마다 흘려보낸다. */
    private static InputStream treeOf(int count) {
        Iterator<byte[]> parts = Stream.of(
                        Stream.of("{\"sha\":\"a\",\"tree\":["),
                        IntStream.range(0, count).mapToObj(i -> (i == 0 ? "" : ",") + """
                                {"path":"docs/page-%d.md","mode":"100644","type":"blob","sha":"%040d","size":%d,\
                                "url":"https://api.github.test/repos/octo/cat/git/blobs/%040d"}""".formatted(i, i, 1000 + i, i)),
                        Stream.of("],\"truncated\":false}"))
                .flatMap(part -> part)
                .map(part -> part.getBytes(StandardCharsets.UTF_8))
                .iterator();
        return new InputStream() {
            private byte[] part = new byte[0];
            private int next;

            @Override
            public int read() {
                byte[] one = new byte[1];
                return read(one, 0, 1) < 0 ? -1 : one[0] & 0xff;
            }

            @Override
            public int read(byte[] buffer, int offset, int length) {
                if (next == part.length) {
                    if (!parts.hasNext()) {
                        return -1;
                    }
                    part = parts.next();
                    next = 0;
                }
                int copied = Math.min(length, part.length - next);
                System.arraycopy(part, next, buffer, offset, copied);
                next += copied;
                return copied;
            }
        };
    }

    @Test
    void 파일_목록을_받지_못하거나_읽지_못하면_GitHubClientException이다() {
        server.expect(requestTo(TREE))
                .andRespond(withStatus(HttpStatus.FORBIDDEN).body("{\"message\":\"limit\"}"));
        server.expect(requestTo(TREE)).andRespond(withResourceNotFound());
        server.expect(requestTo(TREE)).andRespond(withException(new SocketTimeoutException("늦음")));
        server.expect(requestTo(TREE)).andRespond(withSuccess("{\"tree\":[{\"path\":\"a", MediaType.APPLICATION_JSON));
        server.expect(requestTo(TREE)).andRespond(withSuccess("{\"message\":\"x\"}", MediaType.APPLICATION_JSON));

        for (int i = 0; i < 5; i++) {
            assertThatThrownBy(() -> client.fetchFiles("octo", "cat")).isInstanceOf(GitHubClientException.class);
        }
        server.verify();
    }

    @Test
    void 문서는_경로_조각마다_인코딩해_원문으로_받고_없으면_비어_있다() {
        server.expect(requestTo(BASE + "/repos/octo/cat/contents/docs/a%20b%23c%3F%25/%EB%B3%B4%EC%95%88.md"))
                .andExpect(header("Accept", RestGitHubClient.RAW))
                .andRespond(withSuccess("# 보안".getBytes(StandardCharsets.UTF_8), MediaType.APPLICATION_OCTET_STREAM));
        server.expect(requestTo(BASE + "/repos/octo/cat/contents/gone.md")).andRespond(withResourceNotFound());
        server.expect(requestTo(BASE + "/repos/octo/cat/contents/error.md")).andRespond(withServerError());

        assertThat(client.fetchDocument("octo", "cat", "docs/a b#c?%/보안.md")).contains("# 보안");
        assertThat(client.fetchDocument("octo", "cat", "gone.md")).isEmpty();
        assertThatThrownBy(() -> client.fetchDocument("octo", "cat", "error.md"))
                .isInstanceOf(GitHubClientException.class);
        server.verify();
    }
}
