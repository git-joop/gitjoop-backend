package com.gitjoop.core.view;

/** 공통 모델 속성 {@code meta}. 웹 화면만 (03-frontend-stack.md §8). */
public record PageMeta(String title, String description, boolean noindex) {}
