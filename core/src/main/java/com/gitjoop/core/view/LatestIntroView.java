package com.gitjoop.core.view;

public record LatestIntroView(RepoCardView card, String dayNote, String dayUrl) {

    public boolean hasBody() {
        return card.reason() != null || card.hasDetail();
    }
}
