package com.gitjoop.core.sample;

import static com.gitjoop.core.sample.SampleCommon.DATE;
import static com.gitjoop.core.sample.SampleCommon.unknown;
import static com.gitjoop.core.sample.SampleCommon.withFace;

import com.gitjoop.core.view.ArchiveItemView;
import com.gitjoop.core.view.ArchiveListView;
import com.gitjoop.core.view.IntroHistoryView;
import com.gitjoop.core.view.MoleFace;
import com.gitjoop.core.view.RepoCardView;
import com.gitjoop.core.view.RepoPageView;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class ArchiveSamples {

    private final DigestSamples digests;

    public ArchiveSamples(String baseUrl) {
        this.digests = new DigestSamples(baseUrl);
    }

    public ArchiveListView archiveList() {
        String[] weekdays = {"수", "화", "월", "일", "토"};
        String[] headlines = {
            "4년 차 린터가 하루 만에 1위로 올라섰어요",
            "오늘의 1위: bigcorp/fast-db",
            "브라우저를 조종하는 AI가 1위에",
            "주말에도 꾸준한 데이터베이스",
            "생긴 지 3일 된 신인의 질주"
        };
        List<ArchiveItemView> items = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            LocalDate date = DATE.minusDays(i);
            items.add(new ArchiveItemView(
                    date,
                    String.format(Locale.ROOT, "%d월 %d일 (%s)", date.getMonthValue(), date.getDayOfMonth(), weekdays[i]),
                    "/archive/" + date,
                    headlines[i],
                    10));
        }
        return new ArchiveListView(List.copyOf(items), "/archive");
    }

    public ArchiveListView archiveEmpty() {
        return new ArchiveListView(List.of(), "/archive");
    }

    public ArchiveListView archive(String scenario) {
        return switch (scenario) {
            case "list" -> archiveList();
            case "empty" -> archiveEmpty();
            default -> throw unknown("archive", scenario);
        };
    }

    public RepoPageView repoWithIntro() {
        RepoCardView latest = withFace(digests.digestFull().top10().getFirst(), MoleFace.BASIC);
        return new RepoPageView(
                latest.fullName(),
                latest.githubUrl(),
                "45.2k",
                "4년 차",
                latest,
                "11/25",
                List.of(
                        history(DATE, "1위", "전체 소개", latest.anchorId()),
                        history(DATE.minusDays(1), "3위", "짧은 소개", latest.anchorId()),
                        history(DATE.minusDays(5), "7위", "전체 소개", latest.anchorId())));
    }

    public RepoPageView repoNoIntro() {
        String fullName = "classic/steady";
        String anchorId = "classic--steady";
        return new RepoPageView(
                fullName,
                "https://github.com/" + fullName,
                "88.1k",
                "6년 차",
                null,
                null,
                List.of(history(DATE, "6위", "짧은 소개", anchorId), history(DATE.minusDays(1), "3위", "짧은 소개", anchorId)));
    }

    public RepoPageView repo(String scenario) {
        return switch (scenario) {
            case "with-intro" -> repoWithIntro();
            case "no-intro" -> repoNoIntro();
            default -> throw unknown("repo", scenario);
        };
    }

    private static IntroHistoryView history(LocalDate date, String rankLabel, String volumeLabel, String anchorId) {
        return new IntroHistoryView(
                date,
                date.getMonthValue() + "/" + date.getDayOfMonth(),
                rankLabel,
                volumeLabel,
                "/archive/" + date + "#" + anchorId);
    }
}
