package com.gitjoop.batch.detail;

import java.util.List;
import java.util.Optional;

public interface GitHubClient {

    GitHubRepoInfo fetchRepo(String owner, String name);

    Optional<String> fetchReadme(String owner, String name);

    Optional<String> fetchChangelog(String owner, String name);

    List<GitHubRelease> fetchReleases(String owner, String name);

    List<RepoFile> fetchFiles(String owner, String name);

    Optional<String> fetchDocument(String owner, String name, String path);
}
