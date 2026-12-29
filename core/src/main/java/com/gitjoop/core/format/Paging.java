package com.gitjoop.core.format;

import com.gitjoop.core.view.PageLinkView;
import com.gitjoop.core.view.PagerView;
import java.util.ArrayList;
import java.util.List;
import java.util.function.IntFunction;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

public final class Paging {

    private static final Pattern DIGITS = Pattern.compile("[0-9]+");

    private Paging() {}

    public static int requestedPage(@Nullable String value) {
        if (value == null) {
            return 1;
        }
        String digits = value.strip();
        if (!DIGITS.matcher(digits).matches()) {
            return 1;
        }
        try {
            return Math.max(1, Integer.parseInt(digits));
        } catch (NumberFormatException e) {
            return Integer.MAX_VALUE;
        }
    }

    public static int lastPage(long total, int pageSize) {
        return Math.toIntExact(Math.max(1, (total + pageSize - 1) / pageSize));
    }

    public static @Nullable PagerView pager(int current, int lastPage, IntFunction<String> url) {
        if (lastPage == 1) {
            return null;
        }
        List<PageLinkView> pages = new ArrayList<>();
        for (int n = 1; n <= lastPage; n++) {
            pages.add(new PageLinkView(Integer.toString(n), url.apply(n), n == current));
        }
        return new PagerView(
                current > 1 ? url.apply(current - 1) : null, current < lastPage ? url.apply(current + 1) : null, pages);
    }
}
