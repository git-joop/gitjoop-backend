package com.gitjoop.core.sample;

import com.gitjoop.core.digest.DetailViews;
import com.gitjoop.core.intro.DetailDoc;
import com.gitjoop.core.view.DetailView;
import com.gitjoop.core.view.RepoCardView;
import java.time.LocalDate;

public final class SampleCommon {

    public static final LocalDate DATE = LocalDate.of(2026, 11, 25);

    public static final LocalDate ADMIN_TODAY = LocalDate.of(2026, 12, 3);

    private SampleCommon() {}

    static RepoCardView withDetailView(RepoCardView c, DetailDoc doc, LocalDate introDate) {
        DetailView detailView = DetailViews.of(doc, c.anchorId(), introDate);
        return new RepoCardView(
                c.kind(),
                c.fullName(),
                c.githubUrl(),
                c.anchorId(),
                c.detailUrl(),
                c.repoLink(),
                c.rank(),
                c.rankLabel(),
                c.rankChange(),
                c.trend(),
                c.face(),
                c.entryTag(),
                c.todayStars(),
                c.totalStars(),
                c.ageLabel(),
                c.hook(),
                c.label(),
                c.oneLiner(),
                c.returnNote(),
                c.easyExplanation(),
                c.reason(),
                c.evidenceText(),
                null,
                detailView);
    }

    static IllegalArgumentException unknown(String target, String scenario) {
        return new UnknownScenarioException(target, scenario);
    }

    public static final class UnknownScenarioException extends IllegalArgumentException {
        public UnknownScenarioException(String target, String scenario) {
            super(target + "에 '" + scenario + "' 시나리오가 없습니다");
        }
    }
}
