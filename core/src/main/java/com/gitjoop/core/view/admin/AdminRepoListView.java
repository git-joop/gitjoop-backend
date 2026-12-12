package com.gitjoop.core.view.admin;

import java.util.List;
import org.jspecify.annotations.Nullable;

public record AdminRepoListView(
        List<AdminRepoListRowView> rows, @Nullable String query, String todayDescriptionCost) {}
