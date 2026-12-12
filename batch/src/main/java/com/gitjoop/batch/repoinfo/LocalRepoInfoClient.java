package com.gitjoop.batch.repoinfo;

import com.gitjoop.core.repo.RepoInfo;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile("local")
public class LocalRepoInfoClient implements RepoInfoClient {

    static final RepoInfo INFO = new RepoInfo(
            12_345, "MIT", "MIT License", List.of("cli", "developer-tools"), "Go", "local fake repository info");

    @Override
    public List<@Nullable FetchedRepoInfo> fetchByIds(List<String> nodeIds) {
        return nodeIds.stream().map(LocalRepoInfoClient::fetched).toList();
    }

    @Override
    public List<@Nullable FetchedRepoInfo> fetchByNames(List<RepoName> names) {
        return names.stream()
                .map(n -> fetched("R_local_" + n.owner() + "/" + n.name()))
                .toList();
    }

    private static @Nullable FetchedRepoInfo fetched(String nodeId) {
        return new FetchedRepoInfo(nodeId, INFO, false, null);
    }
}
