package com.gitjoop.core.digest;

import com.gitjoop.core.view.RepoLinkView;
import java.time.LocalDate;
import org.jspecify.annotations.Nullable;

public final class RepoLinks {

    private RepoLinks() {}

    public static RepoLinkView of(String baseUrl, String fullName, String anchorId, @Nullable LocalDate fullDate) {
        String page = baseUrl + "/repos/" + fullName;
        return fullDate == null
                ? new RepoLinkView("레포 보기", page)
                : new RepoLinkView("자세한 분석 보기", page + "?date=" + fullDate + "#" + anchorId + ":detail");
    }
}
