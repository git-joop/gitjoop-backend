package com.gitjoop.batch.detail;

import java.time.Instant;

/** 레포 기본 정보 중 서버 정보에 필요한 값. */
public record GitHubRepoInfo(String fullName, String description, Instant createdAt, int stargazersCount) {}
