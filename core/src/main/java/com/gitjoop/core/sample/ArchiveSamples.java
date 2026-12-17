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
            "코드를 저장할 때마다 실수를 바로 짚어 줘요",
            "오늘 탑10은 모두 계속 있던 레포예요",
            "AI가 브라우저를 대신 조종해 줘요",
            "주말에도 꾸준한 데이터베이스",
            "회의록을 AI가 대신 정리해 줘요"
        };
        List<ArchiveItemView> items = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            LocalDate date = DATE.minusDays(i);
            items.add(new ArchiveItemView(
                    date,
                    String.format(Locale.ROOT, "%d월 %d일 (%s)", date.getMonthValue(), date.getDayOfMonth(), weekdays[i]),
                    "/archive/" + date,
                    headlines[i],
                    counts[i]));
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
