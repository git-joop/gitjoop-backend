package com.gitjoop.batch.detail;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpHeaders;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * {@link RestClient}로 GitHub REST API를 직접 부른다 (01-backend-setup.md §4.2).
 * 레포 기본 정보, README, 루트 CHANGELOG, 릴리스만 가져온다.
 *
 * <ul>
 *   <li>README·CHANGELOG가 없으면(404) {@link Optional#empty()}.
 *   <li>그 밖의 HTTP 오류·네트워크 오류·응답을 읽을 수 없음은 {@link GitHubClientException}.
 * </ul>
 */
class RestGitHubClient implements GitHubClient {

    static final String API_VERSION = "2022-11-28";
    static final String JSON = "application/vnd.github+json";
    static final String RAW = "application/vnd.github.raw+json";
    /** 한 번에 받는 릴리스 수. 직전 상세 수집(하루 전) 이후 릴리스와 최근 3개를 고르기에 충분하다. */
    static final int RELEASES_PER_PAGE = 30;
    /** 루트 CHANGELOG 파일 이름 (대소문자 무시). */
    static final Pattern CHANGELOG_NAME = Pattern.compile("(?i)changelog(\\.(md|markdown|txt|rst|adoc))?");

    private final RestClient restClient;

    RestGitHubClient(RestClient.Builder builder, String baseUrl, String token) {
        this.restClient = builder.baseUrl(baseUrl)
                .defaultHeader(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .defaultHeader("X-GitHub-Api-Version", API_VERSION)
                .defaultHeader(HttpHeaders.USER_AGENT, "gitjoop")
                .build();
    }

    @Override
    public GitHubRepoInfo fetchRepo(String owner, String name) {
        RepoJson repo = call(
                owner,
                name,
                "기본 정보",
                () -> restClient
                        .get()
                        .uri("/repos/{owner}/{name}", owner, name)
                        .header(HttpHeaders.ACCEPT, JSON)
                        .retrieve()
                        .body(RepoJson.class));
        if (repo == null || repo.fullName() == null) {
            throw new GitHubClientException(owner + "/" + name + " 기본 정보 응답이 비어 있습니다.");
        }
        return new GitHubRepoInfo(repo.fullName(), repo.description(), repo.createdAt(), repo.stargazersCount());
    }

    @Override
    public Optional<String> fetchReadme(String owner, String name) {
        return optional(
                        owner,
                        name,
                        "README",
                        () -> restClient
                                .get()
                                .uri("/repos/{owner}/{name}/readme", owner, name)
                                .header(HttpHeaders.ACCEPT, RAW)
                                .retrieve()
                                .body(byte[].class))
                .map(RestGitHubClient::utf8);
    }

    @Override
    public Optional<String> fetchChangelog(String owner, String name) {
        Optional<List<ContentJson>> root = optional(
                owner,
                name,
                "루트 파일 목록",
                () -> restClient
                        .get()
                        .uri("/repos/{owner}/{name}/contents/", owner, name)
                        .header(HttpHeaders.ACCEPT, JSON)
                        .retrieve()
                        .body(new ParameterizedTypeReference<List<ContentJson>>() {}));
        Optional<ContentJson> changelog = root.orElse(List.of()).stream()
                .filter(c -> "file".equals(c.type())
                        && c.name() != null
                        && CHANGELOG_NAME.matcher(c.name()).matches())
                // CHANGELOG.md를 먼저, 그다음 이름순
                .min(Comparator.comparing(
                                (ContentJson c) -> !c.name().toLowerCase().endsWith(".md"))
                        .thenComparing(ContentJson::name));
        if (changelog.isEmpty()) {
            return Optional.empty();
        }
        String path = changelog.get().path() != null
                ? changelog.get().path()
                : changelog.get().name();
        return optional(
                        owner,
                        name,
                        "CHANGELOG",
                        () -> restClient
                                .get()
                                .uri("/repos/{owner}/{name}/contents/{path}", owner, name, path)
                                .header(HttpHeaders.ACCEPT, RAW)
                                .retrieve()
                                .body(byte[].class))
                .map(RestGitHubClient::utf8);
    }

    @Override
    public List<GitHubRelease> fetchReleases(String owner, String name) {
        List<ReleaseJson> releases = call(
                owner,
                name,
                "릴리스",
                () -> restClient
                        .get()
                        .uri("/repos/{owner}/{name}/releases?per_page={perPage}", owner, name, RELEASES_PER_PAGE)
                        .header(HttpHeaders.ACCEPT, JSON)
                        .retrieve()
                        .body(new ParameterizedTypeReference<List<ReleaseJson>>() {}));
        if (releases == null) {
            return List.of();
        }
        return releases.stream()
                .map(r -> new GitHubRelease(
                        r.tagName(), r.name(), r.body(), r.htmlUrl(), r.publishedAt(), r.draft(), r.prerelease()))
                .toList();
    }

    /** README·CHANGELOG 원문은 응답에 charset이 없어도 UTF-8로 읽는다 (기본값 ISO-8859-1이면 한글이 깨짐). */
    private static String utf8(byte[] bytes) {
        return new String(bytes, StandardCharsets.UTF_8);
    }

    /** 404면 비어 있음(정상), 그 밖의 실패는 예외. */
    private <T> Optional<T> optional(String owner, String name, String what, Fetch<T> fetch) {
        try {
            return Optional.ofNullable(fetch.get());
        } catch (HttpClientErrorException.NotFound e) {
            return Optional.empty();
        } catch (RestClientException e) {
            throw failure(owner, name, what, e);
        }
    }

    private <T> T call(String owner, String name, String what, Fetch<T> fetch) {
        try {
            return fetch.get();
        } catch (RestClientException e) {
            throw failure(owner, name, what, e);
        }
    }

    private static GitHubClientException failure(String owner, String name, String what, RestClientException e) {
        return new GitHubClientException(owner + "/" + name + " " + what + " 요청 실패: " + e.getMessage(), e);
    }

    @FunctionalInterface
    private interface Fetch<T> {
        T get();
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record RepoJson(
            @JsonProperty("full_name") String fullName,
            @JsonProperty("description") String description,
            @JsonProperty("created_at") Instant createdAt,
            @JsonProperty("stargazers_count") int stargazersCount) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    record ReleaseJson(
            @JsonProperty("tag_name") String tagName,
            @JsonProperty("name") String name,
            @JsonProperty("body") String body,
            @JsonProperty("html_url") String htmlUrl,
            @JsonProperty("published_at") Instant publishedAt,
            @JsonProperty("draft") boolean draft,
            @JsonProperty("prerelease") boolean prerelease) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    record ContentJson(
            @JsonProperty("name") String name,
            @JsonProperty("path") String path,
            @JsonProperty("type") String type) {}
}
