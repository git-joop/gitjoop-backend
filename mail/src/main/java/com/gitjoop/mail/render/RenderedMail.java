package com.gitjoop.mail.render;

import org.jspecify.annotations.Nullable;

public record RenderedMail(String subject, @Nullable String html, String text) {}
