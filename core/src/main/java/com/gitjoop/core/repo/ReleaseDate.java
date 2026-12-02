package com.gitjoop.core.repo;

import java.time.Instant;

/** 근거 문구에 필요한 릴리스 칸만 (레포, 태그, 발행일). 본문({@code body})은 읽지 않는다(BE-026). */
public record ReleaseDate(Long repoId, String tag, Instant publishedAt) {}
