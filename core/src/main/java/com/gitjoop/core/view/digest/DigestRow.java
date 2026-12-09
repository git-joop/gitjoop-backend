package com.gitjoop.core.view.digest;

import com.gitjoop.core.intro.IntroVolume;
import java.time.Instant;

public record DigestRow(
        String owner,
        String name,
        int rank,
        Integer previousRank,
        IntroVolume volume,
        String hook,
        String oneLiner,
        String easyExplanation,
        String reason,
        String evidenceText,
        String detail,
        Integer todayStars,
        Integer totalStars,
        Instant githubCreatedAt) {

    public String fullName() {
        return owner + "/" + name;
    }
}
