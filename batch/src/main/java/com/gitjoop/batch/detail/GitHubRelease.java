package com.gitjoop.batch.detail;

import java.time.Instant;

public record GitHubRelease(String tag, String name, String body, String htmlUrl, Instant publishedAt,
                            boolean draft, boolean prerelease) {}
