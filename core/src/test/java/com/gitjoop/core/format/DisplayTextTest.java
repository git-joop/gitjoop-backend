package com.gitjoop.core.format;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.core.intro.IntroVolume;
import com.gitjoop.core.view.RankTrend;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** 수용 기준: 04-ui-design.md §5.2·§5.3 표의 모든 예시가 같은 문자열로 나온다. */
class DisplayTextTest {

    private static final LocalDate DAY = LocalDate.of(2026, 11, 25);

    /** KST 자정 직후의 시각 (KST 날짜가 UTC 날짜와 다른 경우도 함께 확인). */
    private static Instant kst(int y, int m, int d) {
        return LocalDate.of(y, m, d)
                .atTime(0, 30)
                .atZone(ZoneId.of("Asia/Seoul"))
                .toInstant();
    }

    @Test
    void 순위_변화_표기_5_2() {
        assertThat(DisplayText.rankChange(5, 2)).isEqualTo(new DisplayText.RankChange("▲3", RankTrend.UP));
        assertThat(DisplayText.rankChange(3, 1)).isEqualTo(new DisplayText.RankChange("▲2", RankTrend.UP));
        assertThat(DisplayText.rankChange(3, 5)).isEqualTo(new DisplayText.RankChange("▼2", RankTrend.DOWN));
        assertThat(DisplayText.rankChange(4, 4)).isEqualTo(new DisplayText.RankChange("–", RankTrend.SAME));
    }

    @Test
    void 직전_순위가_없으면_순위_변화를_표시하지_않는다() {
        assertThat(DisplayText.rankChange(null, 3)).isNull();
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
    void 날짜_표기_5_3() {
        assertThat(DisplayText.dateLabel(DAY)).isEqualTo("11월 25일 (수)");
        assertThat(DisplayText.shortDateLabel(DAY)).isEqualTo("11/25");
        assertThat(DisplayText.dateLabel(LocalDate.of(2026, 12, 6))).isEqualTo("12월 6일 (일)");
    }

    @Test
    void 기타_표기() {
        assertThat(DisplayText.rankLabel(3)).isEqualTo("3위");
        assertThat(DisplayText.volumeLabel(IntroVolume.FULL)).isEqualTo("전체 소개");
        assertThat(DisplayText.volumeLabel(IntroVolume.SHORT)).isEqualTo("짧은 소개");
        assertThat(Arrays.stream(IntroVolume.values()).map(DisplayText::volumeLabel))
                .as("W10 소개 이력의 volumeLabel은 둘뿐")
                .containsExactly("전체 소개", "전체 소개", "짧은 소개", "짧은 소개");
        assertThat(DisplayText.anchorId("owner", "repo-name")).isEqualTo("owner--repo-name");
    }

    @Test
    void 날짜_칸의_일과_요일과_달_이름() {
        LocalDate dec17 = LocalDate.of(2026, 12, 17);
        assertThat(DisplayText.dayOfMonthLabel(dec17)).isEqualTo("17");
        assertThat(DisplayText.weekdayLabel(dec17)).isEqualTo("목");
        assertThat(DisplayText.dayOfMonthLabel(LocalDate.of(2026, 12, 8))).isEqualTo("8");
        assertThat(DisplayText.monthLabel(YearMonth.of(2026, 12))).isEqualTo("2026년 12월");
        assertThat(DisplayText.monthLabel(YearMonth.of(2027, 1))).isEqualTo("2027년 1월");
    }

    @Test
    void 제목과_미리보기_문구() {
        assertThat(DisplayText.subject("깃줍", DAY, 10)).isEqualTo("[깃줍] 11/25 오늘 주운 저장소 10개");
        assertThat(DisplayText.preheader("생긴 지 6일 된 신인이 단숨에 1위로", "a/b")).isEqualTo("생긴 지 6일 된 신인이 단숨에 1위로");
        assertThat(DisplayText.preheader(null, "owner/repo")).isEqualTo("오늘의 새 저장소: owner/repo");
        assertThat(DisplayText.preheader(" ", "owner/repo")).isEqualTo("오늘의 새 저장소: owner/repo");
        assertThat(DisplayText.subject("깃줍", DAY, 0)).isEqualTo("[깃줍] 11/25 오늘은 새 저장소가 없어요");
        assertThat(DisplayText.countLabel(3)).isEqualTo("오늘 주운 저장소 3개");
        assertThat(DisplayText.countLabel(0)).isEqualTo("오늘은 새 저장소가 없어요");
        assertThat(DisplayText.archiveCountLabel(3)).isEqualTo("새 저장소 3개");
        assertThat(DisplayText.archiveCountLabel(0)).isEqualTo("새 저장소 없음");
    }

    /** BE-139 (04 §8.3): 개수가 두 자리인 날에도 메일 제목이 25자 이하다. */
    @Test
    void 새로_들어온_것이_10개인_12월_28일의_제목은_25자_이하다() {
        String subject = DisplayText.subject("깃줍", LocalDate.of(2026, 12, 28), 10);

        assertThat(subject).isEqualTo("[깃줍] 12/28 오늘 주운 저장소 10개");
        assertThat(subject.length()).isLessThanOrEqualTo(25);
    }

    /** BE-122 (02 §6.6 ⑤): 최근에 바뀐 점의 버전 줄. */
    @Test
    void 버전_줄은_날짜나_이름이_없으면_있는_것만_쓰고_연도가_다르면_연도를_붙인다() {
        LocalDate intro = LocalDate.of(2026, 12, 25);
        LocalDate sameYear = LocalDate.of(2026, 12, 23);
        LocalDate lastYear = LocalDate.of(2025, 12, 23);

        assertThat(DisplayText.versionLabel("v1.4.320", sameYear, intro)).isEqualTo("v1.4.320 (12/23)");
        assertThat(DisplayText.versionLabel("v1.4.320", null, intro)).isEqualTo("v1.4.320");
        assertThat(DisplayText.versionLabel(null, sameYear, intro)).isEqualTo("12/23");
        assertThat(DisplayText.versionLabel("v1.4.320", lastYear, intro)).isEqualTo("v1.4.320 (2025/12/23)");
        assertThat(DisplayText.versionLabel(null, lastYear, intro)).isEqualTo("2025/12/23");
        assertThat(DisplayText.versionLabel(null, null, intro)).isNull();
    }

    @Test
    void 계속_있는_레포_한_줄과_돌아온_안내_문구() {
        LocalDate dec7 = LocalDate.of(2026, 12, 7);
        assertThat(DisplayText.dayLabel(LocalDate.of(2026, 12, 3), dec7)).isEqualTo("5일째");
        assertThat(DisplayText.dayLabel(dec7, dec7)).isEqualTo("1일째");
        assertThat(DisplayText.rankMove(2, 4)).isEqualTo("2위→4위");
        assertThat(DisplayText.rankMove(4, 4)).isEqualTo("순위 그대로");
        assertThat(DisplayText.rankMove(null, 4)).isNull();
        assertThat(DisplayText.releaseLabel("v2.0")).isEqualTo("v2.0 릴리스");
        assertThat(DisplayText.releaseLabel(null)).isNull();
        assertThat(DisplayText.releaseLabel(" ")).isNull();
        LocalDate dec1 = LocalDate.of(2026, 12, 1);
        assertThat(DisplayText.returnNote(dec1, 2, true)).isEqualTo("12/1 이후 2번째로 탑10에 돌아왔어요.");
        assertThat(DisplayText.returnNote(dec1, 2, false)).isEqualTo("12/1 이후 2번째로 탑10에 돌아왔어요. 이번에 돌아온 이유는 확인하지 못했어요.");
        assertThat(DisplayText.returnNote(null, 2, true)).isNull();
        assertThat(DisplayText.returnNote(dec1, 1, true)).isEqualTo("12/1 이후 처음으로 탑10에 돌아왔어요.");
        assertThat(DisplayText.returnNote(dec1, 1, false)).isEqualTo("12/1 이후 처음으로 탑10에 돌아왔어요. 이번에 돌아온 이유는 확인하지 못했어요.");
    }

    @Test
    void 근거_문구() {
        Map<String, LocalDate> dates = Map.of("v2.0.0", LocalDate.of(2026, 11, 24));
        assertThat(DisplayText.evidenceText("[\"release:v2.0.0\"]", dates)).isEqualTo("v2.0.0 릴리스 (11/24)");
        assertThat(DisplayText.evidenceText("[\"release:v2.0.0\", \"readme\", \"changelog\"]", dates))
                .isEqualTo("v2.0.0 릴리스 (11/24), README 업데이트, CHANGELOG 업데이트");
        assertThat(DisplayText.evidenceText("[\"release:v9\"]", dates)).isEqualTo("v9 릴리스");
        assertThat(DisplayText.evidenceText("[\"release:v2.0.0\",\"readme\",\"unknown\"]", dates))
                .as("수용 기준: 모르는 ID는 건너뜀")
                .isEqualTo("v2.0.0 릴리스 (11/24), README 업데이트");
        assertThat(DisplayText.evidenceText("[\"unknown\"]", dates)).isNull();
        assertThat(DisplayText.evidenceText("[]", dates)).isNull();
        assertThat(DisplayText.evidenceText("not json", dates)).isNull();
        assertThat(DisplayText.evidenceText(null, dates)).isNull();
    }

    /** BE-110(F-052): 날짜는 ID에서 읽고 판 이름은 적힌 그대로다. */
    @Test
    void CHANGELOG_최근_항목_근거_문구() {
        Map<String, LocalDate> dates = Map.of();
        assertThat(DisplayText.evidenceText("[\"changelog:2026-12-20:2.1.0\"]", dates))
                .isEqualTo("CHANGELOG 2.1.0 (12/20)");
        assertThat(DisplayText.evidenceText("[\"changelog:2026-12-05:v2.6.7\"]", dates))
                .isEqualTo("CHANGELOG v2.6.7 (12/5)");
        assertThat(DisplayText.evidenceText("[\"changelog:2026-12-20\"]", dates))
                .isEqualTo("CHANGELOG (12/20)");
        assertThat(DisplayText.evidenceText("[\"changelog\"]", dates)).isEqualTo("CHANGELOG 업데이트");
        assertThat(DisplayText.evidenceText(
                        "[\"changelog:\",\"changelog:2026-02-30:1.0\",\"changelog:2.1.0\",\"readme\"]", dates))
                .as("날짜를 읽을 수 없는 ID는 건너뜀")
                .isEqualTo("README 업데이트");
    }
}
