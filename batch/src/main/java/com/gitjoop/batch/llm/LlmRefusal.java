package com.gitjoop.batch.llm;

import org.jspecify.annotations.Nullable;

public record LlmRefusal(
        String model, @Nullable String category, @Nullable String explanation) {

    static final String NO_CATEGORY = "분류 없음";

    public static String categoryText(@Nullable String category) {
        return category == null || category.isBlank() ? NO_CATEGORY : category;
    }

    public String describe() {
        return model + " 거절(" + categoryText(category) + ")";
    }
}
