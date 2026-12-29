package com.gitjoop.core.archive;

import com.gitjoop.core.archive.RepoArchiveRepository.ArchiveDetail;
import com.gitjoop.core.archive.RepoArchiveRepository.ArchiveEntry;
import com.gitjoop.core.describe.DescriptionCategory;
import com.gitjoop.core.digest.DetailViews;
import com.gitjoop.core.format.DisplayText;
import com.gitjoop.core.format.InlineMarks;
import com.gitjoop.core.format.LanguageTone;
import com.gitjoop.core.view.ChipView;
import com.gitjoop.core.view.HitView;
import com.gitjoop.core.view.OptionView;
import com.gitjoop.core.view.PageLinkView;
import com.gitjoop.core.view.PagerView;
import com.gitjoop.core.view.RepoArchiveView;
import com.gitjoop.core.view.RepoRowView;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.StringJoiner;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class RepoArchiveQuery {

    public static final String ARCHIVE_URL = "/archive";
    public static final String DATES_URL = "/archive/dates";
    static final int PAGE_SIZE = 15;
    static final String SORT_RELEVANCE = "relevance";
    static final String SORT_RECENT = "recent";
    static final String SORT_STARS = "stars";
    static final String SORT_NAME = "name";
    static final String ALL_CATEGORIES = "전체";
    static final String ALL_LANGUAGES = "모든 언어";
    static final String LAST_INTRO = "마지막 소개 ";
    static final String HIT_DESCRIPTION = "저장소 설명";
    static final String HIT_TOPICS = "토픽";
    static final String HIT_LOG = "소개 기록";
    static final String HIT_GITHUB = "GitHub 설명";
    static final String HIT_BODY = "소개 글";

    private static final String PIECE = "\u001f";
    private static final Pattern DIGITS = Pattern.compile("[0-9]+");
    private static final Map<String, String> SORT_LABELS = sortLabels();
    private static final Comparator<String> NAME_ORDER =
            Comparator.comparing((String s) -> s.toLowerCase(Locale.ROOT)).thenComparing(Comparator.naturalOrder());

    private final RepoArchiveRepository repository;

    public RepoArchiveQuery(RepoArchiveRepository repository) {
        this.repository = repository;
    }

    private record Found(ArchiveEntry entry, int level, List<String> body) {}

    private record Params(ArchiveSearch search, @Nullable DescriptionCategory category, String language, String sort) {

        String link(@Nullable DescriptionCategory cat, int page) {
            return address(
                    search.query(),
                    categoryCode(cat),
                    language,
                    sort.equals(defaultSort(search)) ? "" : sort,
                    page <= 1 ? "" : Integer.toString(page));
        }
    }

    public static String address(
            @Nullable String q,
            @Nullable String cat,
            @Nullable String lang,
            @Nullable String sort,
            @Nullable String page) {
        StringJoiner query = new StringJoiner("&", "?", "").setEmptyValue("");
        add(query, "q", q);
        add(query, "cat", cat);
        add(query, "lang", lang);
        add(query, "sort", sort);
        add(query, "page", page);
        return ARCHIVE_URL + query;
    }

    private static void add(StringJoiner query, String name, @Nullable String value) {
        if (value != null && !value.isEmpty()) {
            query.add(name + "="
                    + URLEncoder.encode(value, StandardCharsets.UTF_8).replace("+", "%20"));
        }
    }

    @Transactional(readOnly = true)
    public boolean nothingFound(@Nullable String q) {
        ArchiveSearch search = ArchiveSearch.of(q);
        return search.active()
                && matched(repository.findArchiveEntries(search.likePatterns()), search)
                        .isEmpty();
    }

    @Transactional(readOnly = true)
    public RepoArchiveView archive(
            @Nullable String q,
            @Nullable String cat,
            @Nullable String lang,
            @Nullable String sort,
            @Nullable String page) {
        ArchiveSearch search = ArchiveSearch.of(q);
        List<ArchiveEntry> all = repository.findArchiveEntries(search.likePatterns());

        List<String> languages = all.stream()
                .map(ArchiveEntry::getLanguage)
                .filter(Objects::nonNull)
                .filter(l -> !l.isBlank())
                .distinct()
                .sorted(NAME_ORDER)
                .toList();
        String language = lang == null
                ? ""
                : languages.stream()
                        .filter(l -> l.equalsIgnoreCase(lang))
                        .findFirst()
                        .orElse("");
        String sortKey = sort != null && sorts(search).contains(sort) ? sort : defaultSort(search);
        Params params = new Params(search, category(cat), language, sortKey);

        List<ArchiveEntry> chosen = all.stream()
                .filter(e ->
                        params.category() == null || params.category().name().equals(e.getCategory()))
                .filter(e -> params.language().isEmpty() || params.language().equalsIgnoreCase(e.getLanguage()))
                .toList();
        List<Found> matched = matched(chosen, search).stream()
                .sorted(foundOrder(params.sort()))
                .toList();

        int lastPage = Math.max(1, (matched.size() + PAGE_SIZE - 1) / PAGE_SIZE);
        int current = Math.min(page(page), lastPage);
        List<Found> shown = matched.stream()
                .skip((long) (current - 1) * PAGE_SIZE)
                .limit(PAGE_SIZE)
                .toList();

        return new RepoArchiveView(
                DisplayText.repoCount(matched.size()),
                search.query(),
                params.language(),
                params.sort(),
                categoryCode(params.category()),
                chips(all, params),
                languageOptions(languages, params.language()),
                sortOptions(params),
                rows(shown, search),
                pager(params, current, lastPage),
                matched.isEmpty(),
                all.isEmpty(),
                DATES_URL);
    }

    private List<Found> matched(List<ArchiveEntry> entries, ArchiveSearch search) {
        List<Long> unfound = entries.stream()
                .filter(e -> e.getLevels().indexOf(RepoArchiveRepository.BODY_LEVEL) >= 0)
                .map(ArchiveEntry::getId)
                .toList();
        Map<Long, List<String>> bodies = new HashMap<>();
        if (!unfound.isEmpty()) {
            repository
                    .findArchiveBodies(unfound)
                    .forEach(b -> bodies.put(
                            b.getRepoId(),
                            DetailViews.shownTexts(b.getEasyExplanation(), b.getDetailDoc(), b.getRunDate())));
        }
        List<Found> found = new ArrayList<>();
        for (ArchiveEntry entry : entries) {
            List<String> body = bodies.getOrDefault(entry.getId(), List.of());
            if (bodyHasRest(entry.getLevels(), body, search)) {
                int level = entry.getLevels().chars().max().orElse(0);
                found.add(new Found(entry, level, body));
            }
        }
        return found;
    }

    private static boolean bodyHasRest(String levels, List<String> body, ArchiveSearch search) {
        for (int i = 0; i < levels.length(); i++) {
            if (levels.charAt(i) == RepoArchiveRepository.BODY_LEVEL
                    && !ArchiveSearch.contains(body, search.terms().get(i))) {
                return false;
            }
        }
        return true;
    }

    private static @Nullable DescriptionCategory category(@Nullable String code) {
        return Arrays.stream(DescriptionCategory.values())
                .filter(c -> DisplayText.categoryCode(c).equals(code))
                .findFirst()
                .orElse(null);
    }

    private static String categoryCode(@Nullable DescriptionCategory category) {
        return category == null ? "" : DisplayText.categoryCode(category);
    }

    private static int page(@Nullable String value) {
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

    private static Comparator<Found> foundOrder(String sort) {
        return sort.equals(SORT_RELEVANCE)
                ? Comparator.comparingInt(Found::level).thenComparing(Found::entry, order(SORT_RECENT))
                : Comparator.comparing(Found::entry, order(sort));
    }

    private static Comparator<ArchiveEntry> order(String sort) {
        Comparator<ArchiveEntry> byName = Comparator.comparing(ArchiveEntry::getFullName, NAME_ORDER);
        Comparator<ArchiveEntry> recent =
                Comparator.comparing(ArchiveEntry::getLastDate).reversed();
        Comparator<ArchiveEntry> byId = Comparator.comparingLong(ArchiveEntry::getId);
        return switch (sort) {
            case SORT_STARS ->
                Comparator.comparing(ArchiveEntry::getStars, Comparator.nullsLast(Comparator.<Integer>reverseOrder()))
                        .thenComparing(recent)
                        .thenComparing(byName)
                        .thenComparing(byId);
            case SORT_NAME -> byName.thenComparing(byId);
            default -> recent.thenComparing(byName).thenComparing(byId);
        };
    }

    private static List<ChipView> chips(List<ArchiveEntry> all, Params params) {
        Map<DescriptionCategory, Long> counts = all.stream()
                .map(ArchiveEntry::getCategory)
                .filter(Objects::nonNull)
                .map(DescriptionCategory::valueOf)
                .collect(Collectors.groupingBy(
                        Function.identity(), () -> new EnumMap<>(DescriptionCategory.class), Collectors.counting()));
        List<ChipView> chips = new ArrayList<>();
        chips.add(new ChipView(
                ALL_CATEGORIES, Integer.toString(all.size()), params.link(null, 1), params.category() == null));
        counts.forEach((category, count) -> chips.add(new ChipView(
                DisplayText.categoryLabel(category),
                Long.toString(count),
                params.link(category, 1),
                category == params.category())));
        return chips;
    }

    private static List<OptionView> languageOptions(List<String> languages, String selected) {
        List<OptionView> options = new ArrayList<>();
        options.add(new OptionView("", ALL_LANGUAGES, selected.isEmpty()));
        languages.forEach(l -> options.add(new OptionView(l, l, l.equals(selected))));
        return options;
    }

    private static String defaultSort(ArchiveSearch search) {
        return search.active() ? SORT_RELEVANCE : SORT_RECENT;
    }

    private static List<String> sorts(ArchiveSearch search) {
        return SORT_LABELS.keySet().stream()
                .filter(sort -> search.active() || !sort.equals(SORT_RELEVANCE))
                .toList();
    }

    private static List<OptionView> sortOptions(Params params) {
        String defaultSort = defaultSort(params.search());
        return sorts(params.search()).stream()
                .map(sort -> new OptionView(
                        sort.equals(defaultSort) ? "" : sort,
                        Objects.requireNonNull(SORT_LABELS.get(sort)),
                        sort.equals(params.sort())))
                .toList();
    }

    private static @Nullable PagerView pager(Params params, int current, int lastPage) {
        if (lastPage == 1) {
            return null;
        }
        List<PageLinkView> pages = new ArrayList<>();
        for (int n = 1; n <= lastPage; n++) {
            pages.add(new PageLinkView(Integer.toString(n), params.link(params.category(), n), n == current));
        }
        return new PagerView(
                current > 1 ? params.link(params.category(), current - 1) : null,
                current < lastPage ? params.link(params.category(), current + 1) : null,
                pages);
    }

    private List<RepoRowView> rows(List<Found> shown, ArchiveSearch search) {
        if (shown.isEmpty()) {
            return List.of();
        }
        Map<Long, ArchiveDetail> details = new LinkedHashMap<>();
        repository
                .findArchiveDetails(shown.stream().map(f -> f.entry().getId()).toList())
                .forEach(d -> details.put(d.getId(), d));
        List<RepoRowView> rows = new ArrayList<>();
        for (Found found : shown) {
            ArchiveDetail detail = details.get(found.entry().getId());
            if (detail != null) {
                rows.add(row(detail, found.body(), search));
            }
        }
        return rows;
    }

    private static RepoRowView row(ArchiveDetail d, List<String> body, ArchiveSearch search) {
        String summary = Objects.requireNonNullElse(InlineMarks.strip(d.getSummary()), "");
        String fullName = d.getOwner() + "/" + d.getName();
        int slash = d.getOwner().length();
        String language = blankToNull(d.getLanguage());
        DescriptionCategory category = d.getCategory() == null ? null : DescriptionCategory.valueOf(d.getCategory());
        return new RepoRowView(
                "/repos/" + d.getOwner() + "/" + d.getName(),
                DisplayText.tile(category),
                search.highlight(fullName, 0, slash),
                search.highlight(fullName, slash + 1, fullName.length()),
                search.highlight(summary),
                language,
                LanguageTone.of(language),
                category == null ? null : DisplayText.categoryLabel(category),
                d.getStars() == null ? null : DisplayText.totalStars(d.getStars()),
                LAST_INTRO + DisplayText.fullDateLabel(d.getLastDate()),
                hit(d, summary, body, search));
    }

    private static @Nullable HitView hit(ArchiveDetail d, String summary, List<String> body, ArchiveSearch search) {
        List<String> missing = search.missingFrom(d.getFullName() + "\n" + summary);
        if (missing.isEmpty()) {
            return null;
        }
        Map<String, String> places = new LinkedHashMap<>();
        places.put(HIT_DESCRIPTION, joined(d.getDescription()));
        places.put(HIT_TOPICS, joined(d.getTopics()));
        places.put(HIT_LOG, joined(d.getIntroLog()));
        places.put(HIT_GITHUB, joined(d.getGithubDescription()));
        places.put(HIT_BODY, String.join(ArchiveSearch.JOIN, body));
        for (Map.Entry<String, String> place : places.entrySet()) {
            HitView hit = search.hit(place.getKey(), place.getValue(), missing);
            if (hit != null) {
                return hit;
            }
        }
        return null;
    }

    private static String joined(@Nullable String pieces) {
        if (pieces == null) {
            return "";
        }
        return Arrays.stream(pieces.split(PIECE, -1))
                .map(InlineMarks::strip)
                .filter(Objects::nonNull)
                .collect(Collectors.joining(ArchiveSearch.JOIN));
    }

    private static @Nullable String blankToNull(@Nullable String s) {
        return s == null || s.isBlank() ? null : s;
    }

    private static Map<String, String> sortLabels() {
        Map<String, String> labels = new LinkedHashMap<>();
        labels.put(SORT_RELEVANCE, "관련도순");
        labels.put(SORT_RECENT, "최근 소개순");
        labels.put(SORT_STARS, "별 많은 순");
        labels.put(SORT_NAME, "이름순");
        return labels;
    }
}
