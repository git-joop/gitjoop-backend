package com.gitjoop.batch.repoinfo;

import com.gitjoop.core.repo.RepoInfo;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import tools.jackson.databind.JsonNode;

class GraphQlRepoInfoClient implements RepoInfoClient {

    private static final Logger log = LoggerFactory.getLogger(GraphQlRepoInfoClient.class);

    static final String PATH = "/graphql";
    static final String NEXT_GLOBAL_ID_HEADER = "X-Github-Next-Global-ID";
    static final int TOPICS = 20;

    static final String FIELDS = "fragment info on Repository { id stargazerCount licenseInfo { spdxId name }"
            + " repositoryTopics(first: " + TOPICS + ") { nodes { topic { name } } }"
            + " primaryLanguage { name } description usesCustomOpenGraphImage openGraphImageUrl"
            + " forkCount pushedAt issues(states: OPEN) { totalCount } }";

    static final String BY_IDS = "query($ids: [ID!]!) { nodes(ids: $ids) { ...info } } " + FIELDS;

    private final RestClient restClient;

    GraphQlRepoInfoClient(RestClient.Builder builder, String baseUrl, String token) {
        this.restClient = builder.baseUrl(baseUrl)
                .defaultHeader(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .defaultHeader(HttpHeaders.USER_AGENT, "gitjoop")
                .defaultHeader(NEXT_GLOBAL_ID_HEADER, "1")
                .build();
    }

    @Override
    public List<@Nullable FetchedRepoInfo> fetchByIds(List<String> nodeIds) {
        JsonNode data = post(BY_IDS, Map.of("ids", nodeIds));
        JsonNode nodes = data.path("nodes");
        if (!nodes.isArray() || nodes.size() != nodeIds.size()) {
            throw new RepoInfoClientException("GraphQL nodes 응답의 개수가 요청과 다릅니다.");
        }
        List<@Nullable FetchedRepoInfo> out = new ArrayList<>();
        for (JsonNode node : nodes) {
            out.add(parse(node));
        }
        return out;
    }

    @Override
    public List<@Nullable FetchedRepoInfo> fetchByNames(List<RepoName> names) {
        JsonNode data = post(byNamesQuery(names.size()), byNamesVariables(names));
        List<@Nullable FetchedRepoInfo> out = new ArrayList<>();
        for (int i = 0; i < names.size(); i++) {
            out.add(parse(data.path("r" + i)));
        }
        return out;
    }

    static String byNamesQuery(int count) {
        StringBuilder params = new StringBuilder();
        StringBuilder body = new StringBuilder();
        for (int i = 0; i < count; i++) {
            params.append(i == 0 ? "" : ", ")
                    .append("$o")
                    .append(i)
                    .append(": String!, $n")
                    .append(i)
                    .append(": String!");
            body.append(" r")
                    .append(i)
                    .append(": repository(owner: $o")
                    .append(i)
                    .append(", name: $n")
                    .append(i)
                    .append(") { ...info }");
        }
        return "query(" + params + ") {" + body + " } " + FIELDS;
    }

    private static Map<String, Object> byNamesVariables(List<RepoName> names) {
        Map<String, Object> variables = new LinkedHashMap<>();
        for (int i = 0; i < names.size(); i++) {
            variables.put("o" + i, names.get(i).owner());
            variables.put("n" + i, names.get(i).name());
        }
        return variables;
    }

    private JsonNode post(String query, Map<String, Object> variables) {
        JsonNode body;
        try {
            body = restClient
                    .post()
                    .uri(PATH)
                    .contentType(MediaType.APPLICATION_JSON)
                    .accept(MediaType.APPLICATION_JSON)
                    .body(Map.of("query", query, "variables", variables))
                    .retrieve()
                    .body(JsonNode.class);
        } catch (RestClientException e) {
            throw new RepoInfoClientException("GraphQL 요청 실패: " + e.getMessage(), e);
        }
        if (body == null) {
            throw new RepoInfoClientException("GraphQL 응답이 비어 있습니다.");
        }
        JsonNode errors = body.path("errors");
        JsonNode data = body.path("data");
        if (!data.isObject()) {
            throw new RepoInfoClientException("GraphQL 응답에 data가 없습니다 (errors " + errors.size() + "개, 첫 오류 "
                    + errors.path(0).path("type").asString("") + ").");
        }
        if (errors.isArray() && !errors.isEmpty()) {
            log.warn(
                    "GraphQL 응답에 레포별 오류 {}개 (첫 오류 {})",
                    errors.size(),
                    errors.path(0).path("type").asString(""));
        }
        return data;
    }

    static @Nullable FetchedRepoInfo parse(JsonNode node) {
        String id = text(node.path("id"));
        if (id == null || !node.path("stargazerCount").isNumber()) {
            return null;
        }
        List<String> topics = new ArrayList<>();
        for (JsonNode topic : node.path("repositoryTopics").path("nodes")) {
            String name = text(topic.path("topic").path("name"));
            if (name != null) {
                topics.add(name);
            }
        }
        JsonNode license = node.path("licenseInfo");
        RepoInfo info = new RepoInfo(
                node.path("stargazerCount").asInt(),
                text(license.path("spdxId")),
                text(license.path("name")),
                topics,
                text(node.path("primaryLanguage").path("name")),
                text(node.path("description")));
        return new FetchedRepoInfo(
                id,
                info,
                node.path("usesCustomOpenGraphImage").asBoolean(false),
                text(node.path("openGraphImageUrl")),
                parseDailyStat(id, node));
    }

    private static @Nullable FetchedDailyStat parseDailyStat(String id, JsonNode node) {
        JsonNode forks = node.path("forkCount");
        JsonNode openIssues = node.path("issues").path("totalCount");
        if (!forks.isNumber() || !openIssues.isNumber()) {
            log.warn("레포 {}의 포크·열린 이슈 수를 읽지 못함", id);
            return null;
        }
        String pushedAt = text(node.path("pushedAt"));
        try {
            return new FetchedDailyStat(
                    forks.asInt(), openIssues.asInt(), pushedAt == null ? null : Instant.parse(pushedAt));
        } catch (DateTimeParseException e) {
            log.warn("레포 {}의 마지막 푸시 시각을 읽지 못함", id);
            return null;
        }
    }

    private static @Nullable String text(JsonNode node) {
        return node.isString() ? node.asString() : null;
    }
}
