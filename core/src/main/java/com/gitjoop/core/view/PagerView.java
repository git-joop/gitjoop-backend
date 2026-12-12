package com.gitjoop.core.view;

import java.util.List;
import org.jspecify.annotations.Nullable;

public record PagerView(@Nullable String prevUrl, @Nullable String nextUrl, List<PageLinkView> pages) {

    public PagerView {
        pages = List.copyOf(pages);
    }
}
