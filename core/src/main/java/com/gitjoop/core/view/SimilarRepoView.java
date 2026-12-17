package com.gitjoop.core.view;

public record SimilarRepoView(String fullName, String pageUrl, TileView tile) {

    public String owner() {
        return fullName.substring(0, fullName.indexOf('/'));
    }

    public String name() {
        return fullName.substring(fullName.indexOf('/') + 1);
    }
}
