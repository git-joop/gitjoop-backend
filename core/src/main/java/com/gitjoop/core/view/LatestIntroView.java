package com.gitjoop.core.view;

public record LatestIntroView(RepoCardView card, String dayNote, String dayUrl, String dayLinkLabel) {

    public boolean hasBody() {
        return card.reason() != null || card.hasDetail();
    }
}
