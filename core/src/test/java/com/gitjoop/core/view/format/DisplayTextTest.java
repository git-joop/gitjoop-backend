package com.gitjoop.core.view.format;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.core.intro.IntroVolume;
import com.gitjoop.core.view.BadgeView;
import com.gitjoop.core.view.RankTrend;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** 수용 기준: 04-ui-design.md §5.2·§5.3 표의 모든 예시가 같은 문자열로 나온다. */
class DisplayTextTest {

    private static final LocalDate DAY = LocalDate.of(2026, 11, 25);

    /** KST 자정 직후의 시각 (KST 날짜가 UTC 날짜와 다른 경우도 함께 확인). */
    private static Instant kst(int y, int m, int d) {
        return LocalDate.of(y, m, d).atTime(0, 30).atZone(java.time.ZoneId.of("Asia/Seoul")).toInstant();
    }

    @Test
    void 순위_변화_표기_5_2() {
        assertThat(DisplayText.rankChange(5, 2, false, false))
                .isEqualTo(new DisplayText.RankChange("▲3", RankTrend.UP));
        assertThat(DisplayText.rankChange(3, 5, false, false))
                .isEqualTo(new DisplayText.RankChange("▼2", RankTrend.DOWN));
        assertThat(DisplayText.rankChange(4, 4, false, false))
                .isEqualTo(new DisplayText.RankChange("–", RankTrend.SAME));
        assertThat(DisplayText.rankChange(null, 3, true, false))
                .isEqualTo(new DisplayText.RankChange("첫 등장", RankTrend.NEW));
        assertThat(DisplayText.rankChange(null, 27, false, true))
                .isEqualTo(new DisplayText.RankChange("다시 등장", RankTrend.REENTRY));
    }

    @Test
    void 배지는_탑10_다음_신규_또는_재등장_순서() {
        assertThat(DisplayText.badges(true, true, false)).extracting(BadgeView::label).containsExactly("탑10", "신규");
        assertThat(DisplayText.badges(true, false, true)).extracting(BadgeView::code).containsExactly("TOP10", "REENTRY");
        assertThat(DisplayText.badges(false, false, true)).extracting(BadgeView::label).containsExactly("재등장");
        assertThat(DisplayText.badges(true, false, false)).extracting(BadgeView::label).containsExactly("탑10");
    }

    @Test
    void 스타_수_표기_5_3() {
        assertThat(DisplayText.todayStars(1234)).isEqualTo("+1,234");
        assertThat(DisplayText.todayStars(410)).isEqualTo("+410");
        assertThat(DisplayText.totalStars(5678)).isEqualTo("5,678");
        assertThat(DisplayText.totalStars(45_200)).isEqualTo("45.2k");
        assertThat(DisplayText.totalStars(45_299)).isEqualTo("45.2k");
        assertThat(DisplayText.totalStars(9_999)).isEqualTo("9,999");
        assertThat(DisplayText.totalStars(10_000)).isEqualTo("10.0k");
        assertThat(DisplayText.totalStars(12_400)).isEqualTo("12.4k");
        // 100만 이상도 k로 쓴다(04-ui-design.md §5.3 확정, gitjoop-docs#38)
        assertThat(DisplayText.totalStars(1_000_000)).isEqualTo("1000.0k");
        assertThat(DisplayText.totalStars(1_234_567)).isEqualTo("1234.5k");
    }

    @Test
    void 레포_나이_표기_5_3() {
        assertThat(DisplayText.ageLabel(kst(2026, 11, 19), DAY)).isEqualTo("생긴 지 6일");
        assertThat(DisplayText.ageLabel(kst(2022, 3, 1), DAY)).isEqualTo("4년 차");
        assertThat(DisplayText.ageLabel(kst(2026, 8, 20), DAY)).isEqualTo("3개월 차");
        assertThat(DisplayText.ageLabel(kst(2026, 10, 26), DAY)).isEqualTo("생긴 지 30일");
        assertThat(DisplayText.ageLabel(kst(2026, 10, 25), DAY)).isEqualTo("1개월 차");
        assertThat(DisplayText.ageLabel(kst(2025, 11, 25), DAY)).isEqualTo("1년 차");
        assertThat(DisplayText.ageLabel(kst(2026, 11, 25), DAY)).isEqualTo("생긴 지 1일");
        // 당일과 다음 날 모두 1일, d=31부터 1개월 차 (04-ui-design.md §5.3 확정, gitjoop-docs#38)
        assertThat(DisplayText.ageLabel(kst(2026, 11, 24), DAY)).isEqualTo("생긴 지 1일");
        assertThat(DisplayText.ageLabel(kst(2026, 11, 23), DAY)).isEqualTo("생긴 지 2일");
        assertThat(DisplayText.ageLabel(null, DAY)).isNull();
    }

    @Test
    void 연속_탑10_표기_5_3() {
        assertThat(DisplayText.streakLabel(true, 3)).isEqualTo("3일 연속 탑10");
        assertThat(DisplayText.streakLabel(true, 1)).isEqualTo("오늘 처음 탑10");
        assertThat(DisplayText.streakLabel(false, 0)).isNull();
    }

    @Test
    void 날짜_표기_5_3() {
        assertThat(DisplayText.dateLabel(DAY)).isEqualTo("11월 25일 (수)");
        assertThat(DisplayText.shortDateLabel(DAY)).isEqualTo("11/25");
        assertThat(DisplayText.dateLabel(LocalDate.of(2026, 12, 6))).isEqualTo("12월 6일 (일)");
    }

    @Test
    void 기타_표기() {
        assertThat(DisplayText.rankLabel(3)).isEqualTo("3위");
        assertThat(DisplayText.releaseLabel("v2.1.0")).isEqualTo("새 릴리스 v2.1.0");
        assertThat(DisplayText.releaseLabel(null)).isNull();
        assertThat(DisplayText.volumeLabel(IntroVolume.FULL)).isEqualTo("전체 소개");
        assertThat(DisplayText.volumeLabel(IntroVolume.CHANGE)).isEqualTo("변화 소개");
        assertThat(DisplayText.volumeLabel(IntroVolume.SHORT)).isEqualTo("짧은 소개");
        assertThat(DisplayText.countSummary(6, 4, 2)).isEqualTo("탑10 6 · 새로 등장 4 · 계속 머무는 2");
        assertThat(DisplayText.countSummary(3, 0, 0)).isEqualTo("탑10 3");
        assertThat(DisplayText.anchorId("owner", "repo-name")).isEqualTo("owner--repo-name");
    }

    @Test
    void 제목과_미리보기_문구() {
        assertThat(DisplayText.subject("깃줍", DAY, 12)).isEqualTo("[깃줍] 11/25 오늘 주운 레포 12개");
        assertThat(DisplayText.preheader("생긴 지 6일 된 신인이 단숨에 1위로", "a/b")).isEqualTo("생긴 지 6일 된 신인이 단숨에 1위로");
        assertThat(DisplayText.preheader(null, "owner/repo")).isEqualTo("오늘의 1위: owner/repo");
        assertThat(DisplayText.preheader(" ", "owner/repo")).isEqualTo("오늘의 1위: owner/repo");
    }

    @Test
    void 근거_문구() {
        Map<String, LocalDate> dates = Map.of("v2.0.0", LocalDate.of(2026, 11, 24));
        assertThat(DisplayText.evidenceText("[\"release:v2.0.0\"]", dates)).isEqualTo("v2.0.0 릴리스 (11/24)");
        assertThat(DisplayText.evidenceText("[\"release:v2.0.0\", \"readme\", \"changelog\"]", dates))
                .isEqualTo("v2.0.0 릴리스 (11/24), README 업데이트, CHANGELOG 업데이트");
        assertThat(DisplayText.evidenceText("[\"release:v9\"]", dates)).isEqualTo("v9 릴리스");
        assertThat(DisplayText.evidenceText("[\"release:v2.0.0\",\"readme\",\"unknown\"]", dates))
                .as("수용 기준: 모르는 ID는 건너뜀").isEqualTo("v2.0.0 릴리스 (11/24), README 업데이트");
        assertThat(DisplayText.evidenceText("[\"unknown\"]", dates)).isNull();
        assertThat(DisplayText.evidenceText("[]", dates)).isNull();
        assertThat(DisplayText.evidenceText("not json", dates)).isNull();
        assertThat(DisplayText.evidenceText(null, dates)).isNull();
    }
}
