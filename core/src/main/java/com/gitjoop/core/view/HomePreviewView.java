package com.gitjoop.core.view;

import java.util.List;
import org.jspecify.annotations.Nullable;

public record HomePreviewView(
        String boardTitle,
        String dateLabel,
        String pageUrl,
        List<HomeRepoView> board,
        List<HomeRepoView> more,
        @Nullable HomeSampleView sample,
        List<RepoCardView> top3) {}
