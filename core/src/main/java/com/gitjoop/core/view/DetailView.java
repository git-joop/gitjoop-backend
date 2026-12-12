package com.gitjoop.core.view;

import java.util.List;

public record DetailView(List<DetailSectionView> sections) {

    public DetailView {
        sections = List.copyOf(sections);
    }
}
