package com.gitjoop.core.intro;

import java.util.Set;

public final class DetailHeadings {

    public static final String OVERVIEW = "어떤 프로젝트인가요";
    public static final String EXTRAS = "이런 것도 돼요";
    public static final String RECENT_CHANGES = "최근에 바뀐 점";
    public static final String WHO = "누구에게 맞나요";
    public static final String NOTES = "알아 둘 점";
    public static final String UNTITLED = "더 알아보기";

    private static final Set<String> FIXED = Set.of(OVERVIEW, EXTRAS, RECENT_CHANGES, WHO, NOTES, UNTITLED);

    private DetailHeadings() {}

    public static boolean isFixed(String heading) {
        return FIXED.contains(heading);
    }
}
