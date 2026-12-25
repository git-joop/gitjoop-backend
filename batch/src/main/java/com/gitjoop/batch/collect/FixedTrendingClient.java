package com.gitjoop.batch.collect;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Conditional;
import org.springframework.stereotype.Component;

@Component
@Conditional(FixedTrendingCondition.class)
public class FixedTrendingClient implements TrendingClient {

    static final String REPOS_KEY = "gitjoop.trending.fixed-repos";
    static final int TOTAL_STARS = 1000;
    static final int TODAY_STARS = 100;
    private static final Pattern FULL_NAME = Pattern.compile("[A-Za-z0-9][A-Za-z0-9_-]*/[A-Za-z0-9_.-]+");
    private static final String INVALID = "GITJOOP_TRENDING_FIXEDREPOS(" + REPOS_KEY + ") 값이 잘못됨: ";

    private final List<TrendingItem> items;

    public FixedTrendingClient(@Value("${" + REPOS_KEY + "}") String repos) {
        this.items = parse(repos);
    }

    @Override
    public List<TrendingItem> fetchDaily() {
        return items;
    }

    @Override
    public List<TrendingItem> fetchWeekly(LocalDate runDate) {
        return items;
    }

    private static List<TrendingItem> parse(String repos) {
        List<TrendingItem> items = new ArrayList<>();
        Set<String> names = new HashSet<>();
        for (String part : repos.split(",", -1)) {
            String fullName = part.strip();
            int rank = items.size() + 1;
            if (!FULL_NAME.matcher(fullName).matches()) {
                throw new IllegalStateException(INVALID + rank + "번째 '" + fullName + "'이(가) owner/name 모양이 아님");
            }
            if (!names.add(fullName.toLowerCase(Locale.ROOT))) {
                throw new IllegalStateException(INVALID + fullName + "이(가) 두 번 나옴");
            }
            items.add(new TrendingItem(rank, fullName, null, null, TOTAL_STARS, TODAY_STARS));
        }
        if (items.size() < TrendingValidator.MIN_COUNT) {
            throw new IllegalStateException(
                    INVALID + "레포가 " + TrendingValidator.MIN_COUNT + "개 미만: " + items.size() + "개");
        }
        return List.copyOf(items);
    }
}
