package com.gitjoop.batch.detail;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.context.annotation.Profile;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

@Component
@Profile("local")
public class LocalGitHubClient implements GitHubClient {

    static final String README_RESOURCE = "local/detail/README.md";
    static final String DOCUMENTED_REPO = "obra/superpowers";
    static final String DOCUMENT_RESOURCES = "local/detail/";
    static final List<String> DOCUMENT_PATHS = List.of("docs/security.md", "docs/getting-started.md");
    static final Instant CREATED_AT = Instant.parse("2025-06-01T00:00:00Z");
    static final int STARS = 12_345;
    static final String NODE_ID_PREFIX = "R_local_";
    static final String RELEASE_TAG = "v1.0.0";
    static final Duration RELEASE_AGE = Duration.ofDays(7);

    private final Clock clock;
    private final String readme;
    private final Map<String, String> documents = new LinkedHashMap<>();

    public LocalGitHubClient(Clock clock) {
        this.clock = clock;
        this.readme = read(README_RESOURCE);
        DOCUMENT_PATHS.forEach(path -> documents.put(path, read(DOCUMENT_RESOURCES + path)));
    }

    private static String read(String resource) {
        try (InputStream in = new ClassPathResource(resource).getInputStream()) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException("local 가짜 GitHub 자료(" + resource + ")를 읽을 수 없습니다.", e);
        }
    }

    @Override
    public GitHubRepoInfo fetchRepo(String owner, String name) {
        return new GitHubRepoInfo(
                owner + "/" + name, "local 가짜 GitHub 클라이언트가 돌려준 설명", CREATED_AT, STARS, nodeId(owner, name));
    }

    static String nodeId(String owner, String name) {
        return NODE_ID_PREFIX + owner + "/" + name;
    }

    @Override
    public Optional<String> fetchReadme(String owner, String name) {
        return Optional.of(readme);
    }

    @Override
    public Optional<String> fetchChangelog(String owner, String name) {
        return Optional.empty();
    }

    @Override
    public List<GitHubRelease> fetchReleases(String owner, String name) {
        return List.of(new GitHubRelease(
                RELEASE_TAG,
                RELEASE_TAG,
                "- 첫 정식 릴리스 (local 가짜 데이터)",
                "https://github.com/" + owner + "/" + name + "/releases/tag/" + RELEASE_TAG,
                clock.instant().minus(RELEASE_AGE),
                false,
                false));
    }

    @Override
    public List<RepoFile> fetchFiles(String owner, String name) {
        if (!DOCUMENTED_REPO.equals(owner + "/" + name)) {
            return List.of();
        }
        return documents.entrySet().stream()
                .map(document -> new RepoFile(
                        document.getKey(),
                        "100644",
                        RepoFile.BLOB,
                        document.getValue().getBytes(StandardCharsets.UTF_8).length))
                .toList();
    }

    @Override
    public Optional<String> fetchDocument(String owner, String name, String path) {
        return DOCUMENTED_REPO.equals(owner + "/" + name) ? Optional.ofNullable(documents.get(path)) : Optional.empty();
    }
}
