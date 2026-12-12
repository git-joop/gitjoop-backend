package com.gitjoop.batch.detail;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;

/** 테스트용 메모리 GitHub. 레포마다 응답을 정하고, 받은 요청을 기록한다. */
class FakeGitHubClient implements GitHubClient {

    static final class RepoState {
        Instant createdAt = Instant.parse("2024-01-01T00:00:00Z");
        String readme = "# 레포\n설명";
        String changelog;
        List<GitHubRelease> releases = new ArrayList<>();
        boolean fail;
        /** REST가 주는 {@code node_id}. 없으면 {@link #nodeId}. */
        String restNodeId;
        /** 이 레포 요청마다 먼저 부른다(받은 요청 이름). 인터럽트·예기치 못한 예외를 흉내 낼 때 쓴다. */
        Consumer<String> onCall = what -> {};
    }

    final Map<String, RepoState> repos = new HashMap<>();
    final List<String> calls = new ArrayList<>();

    RepoState repo(String fullName) {
        return repos.computeIfAbsent(fullName, k -> new RepoState());
    }

    void reset() {
        repos.clear();
        calls.clear();
    }

    private RepoState state(String what, String owner, String name) {
        String fullName = owner + "/" + name;
        calls.add(what + " " + fullName);
        RepoState state = repo(fullName);
        state.onCall.accept(what);
        if (state.fail) {
            throw new GitHubClientException(fullName + " " + what + " 요청 실패: 500");
        }
        return state;
    }

    static String nodeId(String fullName) {
        return "R_" + fullName;
    }

    @Override
    public GitHubRepoInfo fetchRepo(String owner, String name) {
        RepoState s = state("repo", owner, name);
        String nodeId = s.restNodeId != null ? s.restNodeId : nodeId(owner + "/" + name);
        return new GitHubRepoInfo(owner + "/" + name, "설명", s.createdAt, 100, nodeId);
    }

    @Override
    public Optional<String> fetchReadme(String owner, String name) {
        return Optional.ofNullable(state("readme", owner, name).readme);
    }

    @Override
    public Optional<String> fetchChangelog(String owner, String name) {
        return Optional.ofNullable(state("changelog", owner, name).changelog);
    }

    @Override
    public List<GitHubRelease> fetchReleases(String owner, String name) {
        return List.copyOf(state("releases", owner, name).releases);
    }

    static GitHubRelease release(String tag, String publishedAt) {
        return new GitHubRelease(
                tag,
                tag,
                "- " + tag + " 노트",
                "https://github.com/x/y/releases/tag/" + tag,
                Instant.parse(publishedAt),
                false,
                false);
    }

    static GitHubRelease draft(String tag) {
        return new GitHubRelease(tag, tag, "draft", null, null, true, false);
    }

    static GitHubRelease prerelease(String tag, String publishedAt) {
        return new GitHubRelease(tag, tag, "pre", null, Instant.parse(publishedAt), false, true);
    }
}
