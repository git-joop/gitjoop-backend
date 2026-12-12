package com.gitjoop.batch.repoinfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.gitjoop.core.repo.RepoInfo;
import java.util.List;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

/** BE-067: GitHub GraphQL 레포 정보 호출. 실제 API는 부르지 않고 {@link MockRestServiceServer}로 확인한다. */
class GraphQlRepoInfoClientTest {

    static final String BASE = "https://api.github.test";

    static final String CAT = """
            {"id":"R_cat","stargazerCount":1234,"licenseInfo":{"spdxId":"MIT","name":"MIT License"},
             "repositoryTopics":{"nodes":[{"topic":{"name":"cli"}},{"topic":{"name":"go"}}]},
             "primaryLanguage":{"name":"Go"},"description":"A cat",
             "usesCustomOpenGraphImage":true,
             "openGraphImageUrl":"https://repository-images.githubusercontent.com/1/abc"}""";

    static final RepoInfo CAT_INFO = new RepoInfo(1234, "MIT", "MIT License", List.of("cli", "go"), "Go", "A cat");

    MockRestServiceServer server;
    GraphQlRepoInfoClient client;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        client = new GraphQlRepoInfoClient(builder, BASE, "secret-token");
    }

    @Test
    void node_id_묶음을_nodes로_한_번에_부르고_받는_칸을_모두_읽는다() {
        server.expect(requestTo(BASE + "/graphql"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("Authorization", "Bearer secret-token"))
                .andExpect(header("X-Github-Next-Global-ID", "1"))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.query", Matchers.containsString("nodes(ids: $ids)")))
                .andExpect(jsonPath("$.query", Matchers.containsString("stargazerCount")))
                .andExpect(jsonPath("$.query", Matchers.containsString("licenseInfo { spdxId name }")))
                .andExpect(jsonPath("$.query", Matchers.containsString("repositoryTopics(first: 20)")))
                .andExpect(jsonPath("$.query", Matchers.containsString("primaryLanguage { name }")))
                .andExpect(jsonPath("$.query", Matchers.containsString("usesCustomOpenGraphImage")))
                .andExpect(jsonPath("$.query", Matchers.containsString("openGraphImageUrl")))
                .andExpect(jsonPath("$.variables.ids", Matchers.contains("R_cat", "R_gone")))
                .andRespond(withSuccess(
                        "{\"data\":{\"nodes\":[" + CAT + ",null]},"
                                + "\"errors\":[{\"type\":\"NOT_FOUND\",\"path\":[\"nodes\",1]}]}",
                        MediaType.APPLICATION_JSON));

        List<FetchedRepoInfo> result = client.fetchByIds(List.of("R_cat", "R_gone"));

        assertThat(result).hasSize(2);
        assertThat(result.get(0))
                .isEqualTo(new FetchedRepoInfo(
                        "R_cat", CAT_INFO, true, "https://repository-images.githubusercontent.com/1/abc"));
        assertThat(result.get(1)).isNull();
        server.verify();
    }

    @Test
    void 라이선스_언어_설명이_없는_레포는_빈_값으로_읽는다() {
        server.expect(requestTo(BASE + "/graphql")).andRespond(withSuccess("""
                        {"data":{"nodes":[{"id":"R_x","stargazerCount":0,"licenseInfo":null,
                          "repositoryTopics":{"nodes":[]},"primaryLanguage":null,"description":null,
                          "usesCustomOpenGraphImage":false,"openGraphImageUrl":"https://opengraph.githubassets.com/x"}]}}""", MediaType.APPLICATION_JSON));

        assertThat(client.fetchByIds(List.of("R_x")).getFirst())
                .isEqualTo(new FetchedRepoInfo(
                        "R_x",
                        new RepoInfo(0, null, null, List.of(), null, null),
                        false,
                        "https://opengraph.githubassets.com/x"));
    }

    @Test
    void node_id가_없는_레포는_owner_name_별칭_묶음으로_부르고_변수로_넘긴다() {
        server.expect(requestTo(BASE + "/graphql"))
                .andExpect(header("X-Github-Next-Global-ID", "1"))
                .andExpect(jsonPath(
                        "$.query",
                        Matchers.containsString("r0: repository(owner: $o0, name: $n0) { ...info }"
                                + " r1: repository(owner: $o1, name: $n1) { ...info }")))
                .andExpect(jsonPath("$.variables.o0").value("octo"))
                .andExpect(jsonPath("$.variables.n0").value("cat"))
                .andExpect(jsonPath("$.variables.o1").value("octo"))
                .andExpect(jsonPath("$.variables.n1").value("gone"))
                .andRespond(withSuccess(
                        "{\"data\":{\"r0\":" + CAT + ",\"r1\":null},"
                                + "\"errors\":[{\"type\":\"NOT_FOUND\",\"path\":[\"r1\"]}]}",
                        MediaType.APPLICATION_JSON));

        List<FetchedRepoInfo> result =
                client.fetchByNames(List.of(new RepoName("octo", "cat"), new RepoName("octo", "gone")));

        assertThat(result.get(0))
                .isEqualTo(new FetchedRepoInfo(
                        "R_cat", CAT_INFO, true, "https://repository-images.githubusercontent.com/1/abc"));
        assertThat(result.get(1)).isNull();
    }

    @Test
    void HTTP_오류는_묶음_실패다() {
        server.expect(requestTo(BASE + "/graphql")).andRespond(withServerError());

        assertThatThrownBy(() -> client.fetchByIds(List.of("R_cat"))).isInstanceOf(RepoInfoClientException.class);
    }

    @Test
    void errors만_있고_data가_없으면_묶음_실패다() {
        server.expect(requestTo(BASE + "/graphql"))
                .andRespond(withSuccess(
                        "{\"errors\":[{\"type\":\"RATE_LIMITED\",\"message\":\"API rate limit exceeded\"}]}",
                        MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> client.fetchByIds(List.of("R_cat")))
                .isInstanceOf(RepoInfoClientException.class)
                .hasMessageContaining("RATE_LIMITED");
    }

    @Test
    void data가_null이어도_묶음_실패다() {
        server.expect(requestTo(BASE + "/graphql"))
                .andRespond(withSuccess(
                        "{\"data\":null,\"errors\":[{\"message\":\"Something went wrong\"}]}",
                        MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> client.fetchByNames(List.of(new RepoName("octo", "cat"))))
                .isInstanceOf(RepoInfoClientException.class);
    }
}
