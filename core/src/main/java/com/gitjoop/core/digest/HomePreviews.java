package com.gitjoop.core.digest;

import com.gitjoop.core.format.DisplayText;
import com.gitjoop.core.format.InlineMarks;
import com.gitjoop.core.format.LanguageTone;
import com.gitjoop.core.view.DigestView;
import com.gitjoop.core.view.HomePreviewView;
import com.gitjoop.core.view.HomeRepoView;
import com.gitjoop.core.view.HomeSampleView;
import com.gitjoop.core.view.MoleFace;
import com.gitjoop.core.view.RepoCardView;
import com.gitjoop.core.view.StayLineView;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;

public final class HomePreviews {

    public static final String TODAY_TITLE = "오늘 주운 저장소";
    public static final String RECENT_TITLE = "최근에 주운 저장소";
    public static final String NO_HOOK_TITLE = "소개 글을 준비하지 못했어요";

    private static final int BOARD_LAST_RANK = 3;
    private static final RepoFacts UNKNOWN = new RepoFacts(null, null, null, null);

    private HomePreviews() {}

    public record RepoFacts(
            @Nullable String language,
            @Nullable Integer totalStars,
            @Nullable Integer todayStars,
            @Nullable String recentHook) {}

    public static HomePreviewView of(DigestView digest, LocalDate today, Map<String, RepoFacts> factsByFullName) {
        List<RepoCardView> cards = digest.newRepos().stream()
                .sorted(Comparator.comparingInt(RepoCardView::rank))
                .toList();
        List<HomeRepoView> repos = Stream.concat(
                        cards.stream().map(card -> repo(card, facts(factsByFullName, card.fullName()))),
                        digest.stayRepos().stream().map(line -> repo(line, facts(factsByFullName, line.fullName()))))
                .sorted(Comparator.comparingInt(HomeRepoView::rank))
                .toList();
        return new HomePreviewView(
                digest.date().equals(today) ? TODAY_TITLE : RECENT_TITLE,
                digest.dateLabel(),
                digest.pageUrl(),
                repos.stream().filter(repo -> repo.rank() <= BOARD_LAST_RANK).toList(),
                repos.stream().filter(repo -> repo.rank() > BOARD_LAST_RANK).toList(),
                cards.stream()
                        .filter(RepoCardView::full)
                        .findFirst()
                        .map(card -> new HomeSampleView(
                                repo(card, facts(factsByFullName, card.fullName())), card, pickedNote(digest.date())))
                        .orElse(null));
    }

    private static String pickedNote(LocalDate date) {
        return DisplayText.monthDayLabel(date) + " 아침에 주운 저장소예요.";
    }

    private static RepoFacts facts(Map<String, RepoFacts> factsByFullName, String fullName) {
        return factsByFullName.getOrDefault(fullName, UNKNOWN);
    }

    private static HomeRepoView repo(RepoCardView card, RepoFacts facts) {
        return repo(card.rank(), card.fullName(), card.githubUrl(), card.detailUrl(), card.hook(), facts);
    }

    private static HomeRepoView repo(StayLineView line, RepoFacts facts) {
        return repo(line.rank(), line.fullName(), line.githubUrl(), line.detailUrl(), null, facts);
    }

    private static HomeRepoView repo(
            int rank, String fullName, String githubUrl, String detailUrl, @Nullable String dayHook, RepoFacts facts) {
        int slash = fullName.indexOf('/');
        String language = facts.language() == null || facts.language().isBlank() ? null : facts.language();
        Integer totalStars = facts.totalStars();
        Integer todayStars = facts.todayStars();
        return new HomeRepoView(
                rank,
                rank == 1,
                DisplayText.rankLabel(rank),
                mole(rank),
                rank == 1 ? MoleFace.CHEERING.alt() : "",
                title(dayHook, facts.recentHook()),
                detailUrl,
                fullName.substring(0, slash),
                fullName.substring(slash + 1),
                githubUrl,
                language,
                LanguageTone.of(language),
                totalStars == null ? null : DisplayText.totalStars(totalStars),
                todayStars == null ? null : DisplayText.todayStars(todayStars));
    }

    private static String title(@Nullable String dayHook, @Nullable String recentHook) {
        String hook = InlineMarks.strip(dayHook);
        if (hook == null) {
            hook = InlineMarks.strip(recentHook);
        }
        return hook == null ? NO_HOOK_TITLE : hook;
    }

    private static String mole(int rank) {
        return switch (rank) {
            case 1 -> MoleFace.CHEERING.file();
            case 2, 8 -> "mole-02-excited";
            case 3, 7 -> MoleFace.SURPRISED.file();
            case 5, 10 -> MoleFace.RELIEVED.file();
            case 6 -> "mole-04-sleepy";
            default -> "mole-01-basic";
        };
    }
}
