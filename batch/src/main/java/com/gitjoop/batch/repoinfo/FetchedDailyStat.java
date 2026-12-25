package com.gitjoop.batch.repoinfo;

import java.time.Instant;
import org.jspecify.annotations.Nullable;

public record FetchedDailyStat(
        int forks, int openIssues, @Nullable Instant pushedAt) {}
