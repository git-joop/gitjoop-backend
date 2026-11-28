package com.gitjoop.core.view;

/** 공통 모델 속성 {@code site}. mailProcessor = "Resend, Inc." */
public record SiteView(String name, String baseUrl, String contact, String mailProcessor) {}
