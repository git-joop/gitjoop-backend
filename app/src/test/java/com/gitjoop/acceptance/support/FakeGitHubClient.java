package com.gitjoop.acceptance.support;

import com.gitjoop.batch.detail.GitHubClient;
import com.gitjoop.batch.detail.GitHubClientException;
import com.gitjoop.batch.detail.GitHubRelease;
import com.gitjoop.batch.detail.GitHubRepoInfo;
import com.gitjoop.batch.detail.RepoFile;
import java.time.Instant;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * 가짜 GitHub API. 레포별로 응답을 정해 둔다 ({@link #givenRepo}, {@link #givenFailure}).
 * 정하지 않은 레포를 물으면 {@link GitHubClientException}을 던진다 (모르는 레포를 조용히 성공시키지 않는다).
 * 부른 기록은 {@link #calls()}로 본다.
 */
public class FakeGitHubClient implements GitHubClient {

    /**
     * 레포 1개의 응답. readme·changelog가 null이면 "파일 없음"(Optional.empty).
     */
    public record RepoResponse(GitHubRepoInfo info, String readme, String changelog, List<GitHubRelease> releases) {

        public RepoResponse {
            releases = releases == null ? List.of() : List.copyOf(releases);
        }

        /** 기본 응답: 2026-01-01 생성, README 있음, CHANGELOG·릴리스 없음. */
        public static RepoResponse of(String fullName) {
            return new RepoResponse(
                    new GitHubRepoInfo(
                            fullName, "Description of " + fullName, Instant.parse("2026-01-01T00:00:00Z"), 1_000),
                    "# " + fullName + "\n\nREADME",
                    null,
                    List.of());
        }

        public RepoResponse withReadme(String readme) {
            return new RepoResponse(info, readme, changelog, releases);
        }

        public RepoResponse withChangelog(String changelog) {
            return new RepoResponse(info, readme, changelog, releases);
        }

        public RepoResponse withReleases(List<GitHubRelease> releases) {
            return new RepoResponse(info, readme, changelog, releases);
        }

        public RepoResponse withCreatedAt(Instant createdAt) {
            return new RepoResponse(
                    new GitHubRepoInfo(info.fullName(), info.description(), createdAt, info.stargazersCount()),
                    readme,
                    changelog,
                    releases);
        }
    }

    /** 부른 메서드와 레포. {@code path}는 문서 요청({@code fetchDocument})에만 있고 나머지는 빈 글자다. */
    public record Call(String method, String fullName, String path) {}

    private final Map<String, RepoResponse> responses = new ConcurrentHashMap<>();
    private final Map<String, RuntimeException> failures = new ConcurrentHashMap<>();
    private final Map<String, Map<String, String>> documents = new ConcurrentHashMap<>();
    private final Set<String> fileListFailures = ConcurrentHashMap.newKeySet();
    private final Map<String, String> documentFailures = new ConcurrentHashMap<>();
    private final List<Call> calls = new CopyOnWriteArrayList<>();

    public void reset() {
        responses.clear();
        failures.clear();
        documents.clear();
        fileListFailures.clear();
        documentFailures.clear();
        calls.clear();
    }

    /** 이 레포는 기본 응답({@link RepoResponse#of})을 돌려준다. */
    public RepoResponse givenRepo(String fullName) {
        return givenRepo(fullName, RepoResponse.of(fullName));
    }

    public RepoResponse givenRepo(String fullName, RepoResponse response) {
        failures.remove(fullName);
        responses.put(fullName, response);
        return response;
    }

    /** 이 레포의 파일 목록에 문서를 하나 더한다. 정하지 않은 레포는 문서가 없다. */
    public void givenDocument(String fullName, String path, String content) {
        documents
                .computeIfAbsent(fullName, name -> Collections.synchronizedMap(new LinkedHashMap<>()))
                .put(path, content);
    }

    /** 이 레포는 파일 목록 요청만 실패한다. */
    public void givenFileListFailure(String fullName) {
        fileListFailures.add(fullName);
    }

    /** 이 레포의 문서 가운데 {@code path} 하나만 받다가 실패한다. 파일 목록에는 있어야 하므로 {@link #givenDocument}도 부른다. */
    public void givenDocumentFailure(String fullName, String path) {
        documentFailures.put(fullName, path);
    }

    /** 이 레포는 어떤 요청이든 실패한다. */
    public void givenFailure(String fullName) {
        failures.put(fullName, new GitHubClientException("가짜 GitHub 실패 (acceptance): " + fullName));
    }

    public List<Call> calls() {
        return List.copyOf(calls);
    }

    /** 이 레포의 파일 목록·문서 요청 (부른 순서). */
    public List<Call> documentCallsFor(String fullName) {
        return calls.stream()
                .filter(c -> c.fullName().equals(fullName))
                .filter(c -> c.method().equals("fetchFiles") || c.method().equals("fetchDocument"))
                .toList();
    }

    public long callsFor(String fullName) {
        return calls.stream().filter(c -> c.fullName().equals(fullName)).count();
    }

    @Override
    public GitHubRepoInfo fetchRepo(String owner, String name) {
        return lookup("fetchRepo", owner, name).info();
    }

    @Override
    public Optional<String> fetchReadme(String owner, String name) {
        return Optional.ofNullable(lookup("fetchReadme", owner, name).readme());
    }

    @Override
    public Optional<String> fetchChangelog(String owner, String name) {
        return Optional.ofNullable(lookup("fetchChangelog", owner, name).changelog());
    }

    @Override
    public List<GitHubRelease> fetchReleases(String owner, String name) {
        return lookup("fetchReleases", owner, name).releases();
    }

    /** {@link #givenDocument}로 정한 문서만 있다. 없으면 파일 목록이 비어 있어 문서 요청도 없다. */
    @Override
    public List<RepoFile> fetchFiles(String owner, String name) {
        lookup("fetchFiles", owner, name);
        if (fileListFailures.contains(owner + "/" + name)) {
            throw new GitHubClientException("가짜 GitHub 파일 목록 실패 (acceptance): " + owner + "/" + name);
        }
        return documents.getOrDefault(owner + "/" + name, Map.of()).entrySet().stream()
                .map(doc -> new RepoFile(
                        doc.getKey(),
                        "100644",
                        "blob",
                        Math.max(1_000, doc.getValue().length())))
                .toList();
    }

    @Override
    public Optional<String> fetchDocument(String owner, String name, String path) {
        lookup("fetchDocument", owner, name, path);
        if (path.equals(documentFailures.get(owner + "/" + name))) {
            throw new GitHubClientException("가짜 GitHub 문서 실패 (acceptance): " + path);
        }
        return Optional.ofNullable(
                documents.getOrDefault(owner + "/" + name, Map.of()).get(path));
    }

    private RepoResponse lookup(String method, String owner, String name) {
        return lookup(method, owner, name, "");
    }

    private RepoResponse lookup(String method, String owner, String name, String path) {
        String fullName = owner + "/" + name;
        calls.add(new Call(method, fullName, path));
        RuntimeException failure = failures.get(fullName);
        if (failure != null) {
            throw failure;
        }
        RepoResponse response = responses.get(fullName);
        if (response == null) {
            throw new GitHubClientException("가짜 GitHub에 응답이 정해지지 않은 레포 (acceptance): " + fullName);
        }
        return response;
    }
}
