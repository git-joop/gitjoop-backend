package com.gitjoop.core.view;

import java.util.List;

public record DetailSectionView(String heading, List<DetailBlockView> blocks) {

    public DetailSectionView {
        blocks = List.copyOf(blocks);
    }
}
