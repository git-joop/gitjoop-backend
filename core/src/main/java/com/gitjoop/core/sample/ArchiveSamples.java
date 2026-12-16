package com.gitjoop.core.sample;

import static com.gitjoop.core.sample.SampleCommon.DATE;
import static com.gitjoop.core.sample.SampleCommon.unknown;

import com.gitjoop.core.view.ArchiveItemView;
import com.gitjoop.core.view.ArchiveListView;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class ArchiveSamples {

    public ArchiveSamples(String baseUrl) {}

    public ArchiveListView archiveList() {
        String[] weekdays = {"수", "화", "월", "일", "토"};
        String[] counts = {"새 레포 4개", "새 레포 없음", "새 레포 2개", "새 레포 1개", "새 레포 3개"};
        String[] headlines = {
            "4년 차 린터가 하루 만에 1위로 올라섰어요",
            "오늘 탑10은 모두 계속 있던 레포예요",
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
                    counts[i],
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
}
