package com.gitjoop.batch.collect;

/**
 * Trending 목록의 레포 1개 (planning/03 §4.1). 페이지에서 읽지 못한 값은 null.
 *
 * @param fullName "owner/name"
 */
public record TrendingItem(Integer rank, String fullName, String description, String language,
                           Integer totalStars, Integer todayStars) {}
