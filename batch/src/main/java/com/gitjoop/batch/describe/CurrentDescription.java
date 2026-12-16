package com.gitjoop.batch.describe;

import com.gitjoop.core.describe.RepoDescriptionContent;
import org.jspecify.annotations.Nullable;

record CurrentDescription(
        long descriptionId,
        RepoDescriptionContent content,
        String baseReadme,
        @Nullable String noImpactHash) {}
