package com.gitjoop.batch.detail;

import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.web.util.UriUtils;

final class ReadmeLinks {

    private static final List<Pattern> TARGETS = List.of(
            Pattern.compile("\\]\\(\\s*+<?([^)\\s>]{1,1000})"),
            Pattern.compile("(?m)^ {0,3}\\[[^\\]\\n]{1,200}\\]:[ \\t]*+<?([^\\s>]{1,1000})"),
            Pattern.compile("(?i)\\bhref\\s*+=\\s*+[\"']([^\"']{1,1000})[\"']"),
            Pattern.compile("<([^<>\\s]{1,1000})>`_"),
            Pattern.compile("link:((?:(?!link:)[^\\[\\s]){1,1000}+)\\["),
            Pattern.compile("(?i)(https?://(?:www\\.)?github\\.com/[^\\s)\"'<>\\]]{1,1000})"));
    private static final Pattern SCHEME = Pattern.compile("(?i)^(?:[a-z][a-z0-9+.-]*:|//).*");
    private static final Pattern GITHUB_FILE =
            Pattern.compile("(?i)^https?://(?:www\\.)?github\\.com/([^/]+)/([^/]+)/(?:blob|tree)/[^/]+/(.+)$");

    private ReadmeLinks() {}

    static Set<String> paths(String readme, String owner, String name) {
        Set<String> paths = new HashSet<>();
        for (Pattern pattern : TARGETS) {
            Matcher matcher = pattern.matcher(readme);
            while (matcher.find()) {
                String path = path(matcher.group(1), owner, name);
                if (!path.isEmpty()) {
                    paths.add(path);
                }
            }
        }
        return paths;
    }

    private static String path(String target, String owner, String name) {
        String address = target.split("[?#]", 2)[0];
        Matcher github = GITHUB_FILE.matcher(address);
        if (github.matches()) {
            boolean sameRepo =
                    github.group(1).equalsIgnoreCase(owner) && github.group(2).equalsIgnoreCase(name);
            return sameRepo ? normalize(github.group(3)) : "";
        }
        return SCHEME.matcher(address).matches() ? "" : normalize(address);
    }

    private static String normalize(String path) {
        Deque<String> folders = new ArrayDeque<>();
        for (String segment : decode(path).split("/", -1)) {
            if (segment.equals("..")) {
                folders.pollLast();
            } else if (!segment.isEmpty() && !segment.equals(".")) {
                folders.addLast(segment);
            }
        }
        return String.join("/", folders).toLowerCase(Locale.ROOT);
    }

    private static String decode(String path) {
        try {
            return UriUtils.decode(path, StandardCharsets.UTF_8);
        } catch (IllegalArgumentException e) {
            return path;
        }
    }
}
