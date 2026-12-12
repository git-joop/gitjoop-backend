package com.gitjoop.core.repoimage;

public record RepoImageRef(long repoId, String contentType, String contentHash, int width, int height) {

    public String url() {
        return RepoImage.path(repoId, contentHash, contentType);
    }
}
