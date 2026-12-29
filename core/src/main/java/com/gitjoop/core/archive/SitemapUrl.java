package com.gitjoop.core.archive;

import java.time.LocalDate;
import org.jspecify.annotations.Nullable;

public record SitemapUrl(String loc, @Nullable LocalDate lastmod) {}
