package com.gitjoop.batch.detail;

import java.time.Instant;

public record GitHubRepoInfo(String fullName, String description, Instant createdAt, int stargazersCount) {}
