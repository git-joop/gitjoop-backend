package com.gitjoop.core.repo;

/** 상세 수집 범위 (F-021). */
public enum DetailScope {
    /** 전체·변화 소개 대상: 기본 정보·README·CHANGELOG·릴리스 */
    FULL,
    /** 짧은 소개 대상: 릴리스만 */
    RELEASES_ONLY
}
