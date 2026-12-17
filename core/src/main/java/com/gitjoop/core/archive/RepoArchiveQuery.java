package com.gitjoop.core.archive;

import com.gitjoop.core.archive.RepoArchiveRepository.ArchiveDetail;
import com.gitjoop.core.archive.RepoArchiveRepository.ArchiveEntry;
import com.gitjoop.core.describe.DescriptionCategory;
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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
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
    static final String SORT_RECENT = "recent";
    static final String SORT_STARS = "stars";
    static final String SORT_NAME = "name";
    static final String ALL_CATEGORIES = "전체";
    static final String ALL_LANGUAGES = "모든 언어";
    static final String LAST_INTRO = "마지막 소개 ";
    static final String HIT_FEATURES = "주요 기능";
    static final String HIT_DESCRIPTION = "레포 설명";
    static final String HIT_TOPICS = "토픽";
    static final String HIT_LOG = "소개 기록";
    static final String HIT_GITHUB = "GitHub 설명";

    private static final String PIECE = "\u001f";
    private static final Pattern DIGITS = Pattern.compile("[0-9]+");
    private static final Map<String, String> SORT_LABELS = sortLabels();
    private static final Comparator<String> NAME_ORDER =
            Comparator.comparing((String s) -> s.toLowerCase(Locale.ROOT)).thenComparing(Comparator.naturalOrder());

    private final RepoArchiveRepository repository;

    public RepoArchiveQuery(RepoArchiveRepository repository) {
        this.repository = repository;
    }

    private record Params(ArchiveSearch search, @Nullable DescriptionCategory category, String language, String sort) {

        String link(@Nullable DescriptionCategory cat, int page) {
            StringJoiner query = new StringJoiner("&", "?", "").setEmptyValue("");
            add(query, "q", search.query());
            add(query, "cat", cat == null ? "" : DisplayText.categoryCode(cat));
            add(query, "lang", language);
            add(query, "sort", sort.equals(SORT_RECENT) ? "" : sort);
            add(query, "page", page <= 1 ? "" : Integer.toString(page));
            return ARCHIVE_URL + query;
        }

        private static void add(StringJoiner query, String name, String value) {
            if (!value.isEmpty()) {
                query.add(name + "="
                        + URLEncoder.encode(value, StandardCharsets.UTF_8).replace("+", "%20"));
            }
        }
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
        String sortKey = sort != null && SORT_LABELS.containsKey(sort) ? sort : SORT_RECENT;
        Params params = new Params(search, category(cat), language, sortKey);

        List<ArchiveEntry> matched = all.stream()
                .filter(ArchiveEntry::getMatched)
                .filter(e ->
                        params.category() == null || params.category().name().equals(e.getCategory()))
                .filter(e -> params.language().isEmpty() || params.language().equalsIgnoreCase(e.getLanguage()))
                .sorted(order(params.sort()))
                .toList();

        int lastPage = Math.max(1, (matched.size() + PAGE_SIZE - 1) / PAGE_SIZE);
        int current = Math.min(page(page), lastPage);
        List<Long> pageIds = matched.stream()
                .skip((long) (current - 1) * PAGE_SIZE)
                .limit(PAGE_SIZE)
                .map(ArchiveEntry::getId)
                .toList();

        return new RepoArchiveView(
                DisplayText.repoCount(matched.size()),
                search.query(),
                params.language(),
                params.sort(),
                categoryCode(params.category()),
                chips(all, params),
                languageOptions(languages, params.language()),
                sortOptions(params.sort()),
                rows(pageIds, search),
                pager(params, current, lastPage),
                matched.isEmpty(),
                all.isEmpty(),
                DATES_URL);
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

    private static List<OptionView> sortOptions(String selected) {
        return SORT_LABELS.entrySet().stream()
                .map(e -> new OptionView(e.getKey(), e.getValue(), e.getKey().equals(selected)))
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

    private List<RepoRowView> rows(List<Long> ids, ArchiveSearch search) {
        if (ids.isEmpty()) {
            return List.of();
        }
        Map<Long, ArchiveDetail> details = new LinkedHashMap<>();
        repository.findArchiveDetails(ids).forEach(d -> details.put(d.getId(), d));
        return ids.stream()
                .map(details::get)
                .filter(Objects::nonNull)
                .map(d -> row(d, search))
                .toList();
    }

    private static RepoRowView row(ArchiveDetail d, ArchiveSearch search) {
        String summary = Objects.requireNonNullElse(InlineMarks.strip(d.getSummary()), "");
        String fullName = d.getOwner() + "/" + d.getName();
        int slash = d.getOwner().length();
        String language = blankToNull(d.getLanguage());
        return new RepoRowView(
                "/repos/" + d.getOwner() + "/" + d.getName(),
                DisplayText.tile(d.getOwner()),
                search.highlight(fullName, 0, slash),
                search.highlight(fullName, slash + 1, fullName.length()),
                search.highlight(summary),
                language,
                LanguageTone.of(language),
                Optional.ofNullable(d.getCategory())
                        .map(c -> DisplayText.categoryLabel(DescriptionCategory.valueOf(c)))
                        .orElse(null),
                d.getStars() == null ? null : DisplayText.totalStars(d.getStars()),
                LAST_INTRO + DisplayText.fullDateLabel(d.getLastDate()),
                hit(d, summary, search));
    }

    private static @Nullable HitView hit(ArchiveDetail d, String summary, ArchiveSearch search) {
        if (!search.active() || search.containsAll(d.getFullName() + "\n" + summary)) {
            return null;
        }
        Map<String, @Nullable String> places = new LinkedHashMap<>();
        places.put(HIT_FEATURES, d.getFeatures());
        places.put(HIT_DESCRIPTION, d.getDescription());
        places.put(HIT_TOPICS, d.getTopics());
        places.put(HIT_LOG, d.getIntroLog());
        places.put(HIT_GITHUB, d.getGithubDescription());
        for (Map.Entry<String, @Nullable String> place : places.entrySet()) {
            HitView hit = search.hit(place.getKey(), joined(place.getValue()));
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
        labels.put(SORT_RECENT, "최근 소개순");
        labels.put(SORT_STARS, "별 많은 순");
        labels.put(SORT_NAME, "이름순");
        return labels;
    }
}
