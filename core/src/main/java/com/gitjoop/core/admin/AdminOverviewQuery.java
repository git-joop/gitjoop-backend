package com.gitjoop.core.admin;

import com.gitjoop.core.config.CoreConfiguration;
import com.gitjoop.core.config.GitjoopProperties;
import com.gitjoop.core.delivery.DeliveryCount;
import com.gitjoop.core.delivery.DeliveryRepository;
import com.gitjoop.core.delivery.DeliveryStatus;
import com.gitjoop.core.describe.DailyAiCost;
import com.gitjoop.core.describe.RepoDescriptionCallRepository;
import com.gitjoop.core.format.DisplayText;
import com.gitjoop.core.ops.DailyOpsStat;
import com.gitjoop.core.ops.DailyOpsStatRepository;
import com.gitjoop.core.run.DailyRun;
import com.gitjoop.core.run.DailyRunRepository;
import com.gitjoop.core.run.DailyRunStatus;
import com.gitjoop.core.view.admin.AdminDayNumbersView;
import com.gitjoop.core.view.admin.AdminOverviewView;
import com.gitjoop.core.view.admin.AdminTileView;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AdminOverviewQuery {

    private static final int MONTH_DAYS = 30;
    private static final int WEEK_DAYS = 7;
    private static final Set<DailyRunStatus> NOT_COLLECTED =
            Set.of(DailyRunStatus.COLLECT_FAILED, DailyRunStatus.MISSED);

    private final DailyRunRepository runs;
    private final DeliveryRepository deliveries;
    private final RepoDescriptionCallRepository calls;
    private final DailyOpsStatRepository stats;
    private final GitjoopProperties properties;
    private final Clock clock;

    public AdminOverviewQuery(
            DailyRunRepository runs,
            DeliveryRepository deliveries,
            RepoDescriptionCallRepository calls,
            DailyOpsStatRepository stats,
            GitjoopProperties properties,
            Clock clock) {
        this.runs = runs;
        this.deliveries = deliveries;
        this.calls = calls;
        this.stats = stats;
        this.properties = properties;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public AdminOverviewView overview() {
        LocalDate today = LocalDate.ofInstant(clock.instant(), CoreConfiguration.ZONE);
        LocalDate from = today.minusDays(MONTH_DAYS - 1);
        List<LocalDate> month = from.datesUntil(today.plusDays(1)).toList();
        List<LocalDate> week = month.subList(MONTH_DAYS - WEEK_DAYS, MONTH_DAYS);
        List<DailyRun> latestRuns = runs.findAllByOrderByRunDateDesc(Limit.of(MONTH_DAYS + 1));
        Map<LocalDate, DailyAiCost> costs = recordedCosts(month, latestRuns);
        Map<LocalDate, DailyOpsStat> numbers = stats.findByStatDateBetween(from, today).stream()
                .collect(Collectors.toMap(DailyOpsStat::getStatDate, Function.identity()));
        List<AdminTileView> tiles = List.of(
                todayMail(today, latestRuns),
                new AdminTileView(
                        "활성 구독자",
                        AdminText.count(stats.countActiveSubscribers(), "명"),
                        AdminText.subscriberNote(
                                sum(week, numbers, DailyOpsStat::getNewSubscribers),
                                sum(week, numbers, DailyOpsStat::getLeftSubscribers))),
                new AdminTileView(
                        "AI 비용 (30일)",
                        AdminText.recordedCost(costs.values().stream()
                                .map(DailyAiCost::total)
                                .reduce(BigDecimal::add)
                                .orElse(null)),
                        AdminText.costNote(
                                total(costs.get(today)), properties.llm().dailyCostLimitUsd())),
                new AdminTileView(
                        "발송 실패 (30일)",
                        AdminText.count(sum(month, numbers, DailyOpsStat::getSendFailures), "통"),
                        AdminText.notCollectedNote(notCollected(from, latestRuns))),
                new AdminTileView(
                        "결과 없는 검색 (7일)",
                        AdminText.count(sum(week, numbers, DailyOpsStat::getEmptySearches), "번"),
                        "검색어는 저장하지 않아요"));
        return new AdminOverviewView(
                tiles,
                AdminChart.costs(month, costs),
                AdminChart.subscribers(month, activeSubscribers(numbers)),
                week.reversed().stream()
                        .map(date -> day(date, numbers.get(date), costs.get(date)))
                        .toList());
    }

    private Map<LocalDate, DailyAiCost> recordedCosts(List<LocalDate> month, List<DailyRun> latestRuns) {
        if (latestRuns.isEmpty()) {
            return Map.of();
        }
        LocalDate firstRun = latestRuns.getLast().getRunDate();
        Map<LocalDate, DailyAiCost> spent = calls.dailyAiCosts(month.getFirst(), month.getLast());
        return month.stream()
                .filter(date -> !date.isBefore(firstRun))
                .collect(Collectors.toMap(Function.identity(), date -> spent.getOrDefault(date, DailyAiCost.ZERO)));
    }

    private AdminTileView todayMail(LocalDate today, List<DailyRun> latestRuns) {
        DailyRun run = latestRuns.stream()
                .filter(r -> r.getRunDate().equals(today))
                .findFirst()
                .orElse(null);
        if (run == null) {
            return new AdminTileView("오늘 메일", AdminText.todayMail(null, false), null);
        }
        long sent = deliveries.countByRunIds(List.of(Objects.requireNonNull(run.getId()))).stream()
                .filter(c -> c.status() == DeliveryStatus.SENT)
                .mapToLong(DeliveryCount::count)
                .sum();
        return new AdminTileView(
                "오늘 메일",
                AdminText.todayMail(run.getStatus(), run.isSendInterrupted()),
                AdminText.todayMailNote(run.getSendStartedAt(), Boolean.TRUE.equals(run.getPreview()), sent));
    }

    private static List<LocalDate> notCollected(LocalDate from, List<DailyRun> latestRuns) {
        return latestRuns.stream()
                .filter(r -> NOT_COLLECTED.contains(r.getStatus()))
                .map(DailyRun::getRunDate)
                .filter(date -> !date.isBefore(from))
                .toList();
    }

    private static Map<LocalDate, Integer> activeSubscribers(Map<LocalDate, DailyOpsStat> numbers) {
        Map<LocalDate, Integer> active = new HashMap<>();
        numbers.forEach((date, stat) -> {
            Integer count = stat.getActiveSubscribers();
            if (count != null) {
                active.put(date, count);
            }
        });
        return active;
    }

    private static @Nullable Long sum(
            List<LocalDate> dates, Map<LocalDate, DailyOpsStat> numbers, Function<DailyOpsStat, Integer> column) {
        return dates.stream()
                .map(numbers::get)
                .filter(Objects::nonNull)
                .map(column)
                .filter(Objects::nonNull)
                .map(Integer::longValue)
                .reduce(Long::sum)
                .orElse(null);
    }

    private static @Nullable BigDecimal total(@Nullable DailyAiCost cost) {
        return cost == null ? null : cost.total();
    }

    private static AdminDayNumbersView day(LocalDate date, @Nullable DailyOpsStat stat, @Nullable DailyAiCost cost) {
        return new AdminDayNumbersView(
                DisplayText.dateLabel(date),
                number(stat == null ? null : stat.getActiveSubscribers()),
                number(stat == null ? null : stat.getNewSubscribers()),
                number(stat == null ? null : stat.getLeftSubscribers()),
                number(stat == null ? null : stat.getSendFailures()),
                number(stat == null ? null : stat.getEmptySearches()),
                AdminText.recordedCost(cost == null ? null : cost.intro()),
                AdminText.recordedCost(cost == null ? null : cost.describe()),
                AdminText.recordedCost(total(cost)));
    }

    private static String number(@Nullable Integer count) {
        return count == null ? AdminText.NO_RECORD : count.toString();
    }
}
