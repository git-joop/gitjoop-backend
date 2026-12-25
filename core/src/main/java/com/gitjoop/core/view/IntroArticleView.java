package com.gitjoop.core.view;

import java.util.List;

public record IntroArticleView(
        RepoCardView card,
        List<String> easyParagraphs,
        String dayLabel,
        String dayNote,
        String dayUrl,
        boolean openDetail) {

    public IntroArticleView {
        easyParagraphs = List.copyOf(easyParagraphs);
    }
}
