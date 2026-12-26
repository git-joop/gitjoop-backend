package com.gitjoop.core.view;

import java.util.List;

public record IntroArticleView(RepoCardView card, List<String> easyParagraphs, String dayNote, String dayUrl) {

    public IntroArticleView {
        easyParagraphs = List.copyOf(easyParagraphs);
    }
}
