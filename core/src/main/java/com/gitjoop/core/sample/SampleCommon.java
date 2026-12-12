package com.gitjoop.core.sample;

import com.gitjoop.core.digest.DetailViews;
import com.gitjoop.core.intro.DetailDoc;
import com.gitjoop.core.view.DetailView;
import com.gitjoop.core.view.MoleFace;
import com.gitjoop.core.view.RankTrend;
import com.gitjoop.core.view.RepoCardView;
import java.time.LocalDate;
import org.jspecify.annotations.Nullable;

public final class SampleCommon {

    public static final LocalDate DATE = LocalDate.of(2026, 11, 25);

    public static final LocalDate ADMIN_TODAY = LocalDate.of(2026, 12, 3);

    private SampleCommon() {}

    static RepoCardView withoutPreviousRank(RepoCardView c, MoleFace face) {
        return copy(c, null, null, face, c.detail(), c.detailView());
    }

    static RepoCardView withFace(RepoCardView c, MoleFace face) {
        return copy(c, c.rankChange(), c.trend(), face, c.detail(), c.detailView());
    }

    static RepoCardView withDetailView(RepoCardView c, DetailDoc doc) {
        return copy(c, c.rankChange(), c.trend(), c.face(), null, DetailViews.of(doc, c.anchorId()));
    }

    private static RepoCardView copy(
            RepoCardView c,
            @Nullable String rankChange,
            @Nullable RankTrend trend,
            MoleFace face,
            @Nullable String detail,
            @Nullable DetailView detailView) {
        return new RepoCardView(
                c.kind(),
                c.fullName(),
                c.githubUrl(),
                c.anchorId(),
                c.detailUrl(),
                c.repoPageUrl(),
                c.rank(),
                c.rankLabel(),
                rankChange,
                trend,
                face,
                c.todayStars(),
                c.totalStars(),
                c.ageLabel(),
                c.hook(),
                c.oneLiner(),
                c.easyExplanation(),
                c.reason(),
                c.evidenceText(),
                detail,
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
