package com.gitjoop.core.format;

import org.jspecify.annotations.Nullable;

public final class LanguageTone {

    private static final String OTHER = "other";

    private LanguageTone() {}

    public static @Nullable String of(@Nullable String language) {
        if (language == null) {
            return null;
        }
        return switch (language) {
            case "JavaScript" -> "js";
            case "TypeScript" -> "ts";
            case "HTML" -> "html";
            case "Shell" -> "shell";
            case "Python" -> "python";
            case "Rust" -> "rust";
            case "C#" -> "csharp";
            case "Go" -> "go";
            case "Java" -> "java";
            case "C++" -> "cpp";
            case "C" -> "c";
            case "Kotlin" -> "kotlin";
            case "Swift" -> "swift";
            default -> OTHER;
        };
    }
}
