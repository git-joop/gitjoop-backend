package com.gitjoop.batch.collect;

public record TrendingItem(
        Integer rank, String fullName, String description, String language, Integer totalStars, Integer todayStars) {}
