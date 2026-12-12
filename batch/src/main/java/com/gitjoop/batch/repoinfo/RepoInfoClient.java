package com.gitjoop.batch.repoinfo;

import java.util.List;
import org.jspecify.annotations.Nullable;

public interface RepoInfoClient {

    List<@Nullable FetchedRepoInfo> fetchByIds(List<String> nodeIds) throws RepoInfoClientException;

    List<@Nullable FetchedRepoInfo> fetchByNames(List<RepoName> names) throws RepoInfoClientException;
}
