package com.gitjoop.core.port;

public interface RepoDescriptionPort {

    RepoDescriptionRunResult runRepoDescriptionsNow();

    RepoDescriptionRegenerateResult regenerateDescription(String fullName);
}
