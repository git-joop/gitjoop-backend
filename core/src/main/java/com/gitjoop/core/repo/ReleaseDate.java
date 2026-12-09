package com.gitjoop.core.repo;

import java.time.Instant;

public record ReleaseDate(Long repoId, String tag, Instant publishedAt) {}
