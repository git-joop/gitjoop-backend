package com.gitjoop.core.view;

import java.util.List;

public record ArchiveListView(List<ArchiveItemView> items, String repoArchiveUrl) {}
