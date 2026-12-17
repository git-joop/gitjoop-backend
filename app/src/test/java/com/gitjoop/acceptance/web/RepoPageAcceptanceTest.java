package com.gitjoop.acceptance.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.acceptance.support.TestData.SnapshotRef;
import com.gitjoop.acceptance.support.TrendingFixtures;
import com.gitjoop.batch.collect.TrendingItem;
import com.gitjoop.core.run.DailyRunStatus;
import java.time.LocalDate;
import java.util.List;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/**
 * 레포 상세 인수 테스트 (TE-007, FE-018): F-013 깃줍 소개 기록(날짜, 순위, 전체/짧은 소개)·가장 최근 자세한 분석·GitHub 링크, 없는 레포 404.
 */
class RepoPageAcceptanceTest extends WebAcceptanceSupport {

    private static final LocalDate DAY_1 = LocalDate.of(2026, 11, 20);
    private static final LocalDate DAY_2 = LocalDate.of(2026, 11, 22); // 미리보기로 보낸 날
    private static final LocalDate DAY_3 = LocalDate.of(2026, 11, 24);
    private static final LocalDate TODAY = LocalDate.of(2026, 11, 25); // 진행 중

    private static final String REPO = "acme/linter";
    private static final String ANCHOR = "acme--linter";
    private static final Pattern HISTORY_LINK =
            Pattern.compile("class=\"intro-log__day\" href=\"(/archive/[0-9-]+#acme--linter)\"");

    /**
     * acme/linter: DAY_1 7위 전체 소개 → DAY_2(미리보기) 3위 짧은 소개 → DAY_3 2위 전체 소개 → 오늘(진행 중) 1위 전체 소개.
     */
    private void prepareHistory() {
        day(DAY_1, false, 7, true);
        day(DAY_2, true, 3, false);
        day(DAY_3, false, 2, true);
        SnapshotRef today = data.successfulSnapshot(TODAY, DailyRunStatus.ANALYZING, items(1));
        fullIntro(today.runId(), REPO, 1, TODAY);
    }

    private void day(LocalDate date, boolean preview, int rank, boolean full) {
        SnapshotRef ref = data.successfulSnapshot(date, DailyRunStatus.SENT, items(rank));
        jdbc.update("update daily_run set preview = ? where id = ?", preview, ref.runId());
        if (full) {
            fullIntro(ref.runId(), REPO, rank, date);
        } else {
            shortIntro(ref.runId(), REPO, rank);
        }
    }

    /** Trending 25개 중 {@code rank}위를 acme/linter로 바꾼 목록. 총 스타는 날마다 다르다(순위에서 나옴). */
    private static List<TrendingItem> items(int rank) {
        return TrendingFixtures.normal().stream()
                .map(i -> i.rank() == rank ? TrendingFixtures.item(rank, REPO) : i)
                .toList();
    }

    // ── F-013 ───────────────────────────────────────────────────────

    @Test
    void F013_소개_이력이_날짜_순위_소개_분량과_함께_최신순으로_보인다() throws Exception {
        prepareHistory();

        Page page = open("/repos/" + REPO);

        assertThat(page.status()).isEqualTo(200);
        assertThat(page.view()).isEqualTo("pages/repo");
        // 공개된 날(미리보기 포함)만, 최신순. 날짜는 그날 W9의 이 레포 위치로 간다.
        assertThat(page.all(HISTORY_LINK))
                .containsExactly(
                        "/archive/2026-11-24#" + ANCHOR,
                        "/archive/2026-11-22#" + ANCHOR,
                        "/archive/2026-11-20#" + ANCHOR);
        String history = page.main().substring(page.main().indexOf("깃줍 소개 기록"));
        assertThat(history)
                .containsSubsequence(
                        "2026년 11월 24일",
                        "2위",
                        REPO + " 주목받는 이유 " + DAY_3,
                        "2026년 11월 22일",
                        "3위",
                        "짧은 소개만 보낸 날",
                        "2026년 11월 20일",
                        "7위",
                        REPO + " 주목받는 이유 " + DAY_1);
        assertThat(history).doesNotContain("11/25");
    }

    @Test
    void F013_가장_최근_공개된_전체_소개_내용이_보인다() throws Exception {
        prepareHistory();

        Page page = open("/repos/" + REPO);
        String main = page.main();

        assertThat(page.mainText()).contains("2026년 11월 24일 2위로 소개");
        assertThat(main).contains("가장 최근 자세한 분석 ·");
        // W10은 그날 카드의 자세한 분석 부분만 그린다(04 §7.7, 02 §6.7). 주목받는 이유는 소개 기록 줄에 있다.
        String latest = main.substring(main.indexOf("가장 최근 자세한 분석 ·"), main.indexOf("깃줍 소개 기록"));
        assertThat(latest)
                .doesNotContain(
                        REPO + " hook " + DAY_3,
                        REPO + " 한 줄 소개 " + DAY_3,
                        REPO + " 쉬운 설명 " + DAY_3,
                        REPO + " 주목받는 이유 " + DAY_3,
                        "근거: README 업데이트, CHANGELOG 업데이트");
        assertThat(latest).contains("그날 쓴 분석 펼치기", REPO + " 자세한 분석 " + DAY_3);
        assertThat(latest).contains("href=\"/archive/2026-11-24#" + ANCHOR + "\">11월 24일 소개 전체 보기 →</a>");
        assertThat(page.mainText()).doesNotContain("날짜별 소개에서", "생긴 지", "소개 횟수");
        assertThat(main.substring(main.indexOf("깃줍 소개 기록"))).contains(REPO + " 주목받는 이유 " + DAY_3);
        // 진행 중인 날의 소개는 보이지 않는다
        assertThat(page.html()).doesNotContain(REPO + " hook " + TODAY);
        // 연속 탑10 문구 없음 (planning/02 §4.2)
        assertThat(page.html()).doesNotContain("연속 탑10", "오늘 처음 탑10");
    }

    @Test
    void F013_GitHub_레포_링크가_있다() throws Exception {
        prepareHistory();

        Page page = open("/repos/" + REPO);

        assertThat(page.main()).contains("href=\"https://github.com/" + REPO + "\"", "GitHub에서 보기");
        assertThat(page.main()).contains("<h1>" + REPO + "</h1>");
    }

    @Test
    void F013_전체_소개를_받은_적이_없는_레포는_안내_문구와_이력만_보인다() throws Exception {
        day(DAY_2, true, 3, false);

        Page page = open("/repos/" + REPO);

        assertThat(page.status()).isEqualTo(200);
        assertThat(page.main()).contains("href=\"https://github.com/" + REPO + "\"");
        assertThat(page.main()).doesNotContain("아직 자세히 소개한 적이 없어요");
        assertThat(page.all(HISTORY_LINK)).containsExactly("/archive/2026-11-22#" + ANCHOR);
        assertThat(page.main()).containsSubsequence("2026년 11월 22일", "3위", "짧은 소개만 보낸 날");
        assertThat(page.main()).doesNotContain("가장 최근 자세한 분석 ·", "쉽게 설명하면");
    }

    @Test
    void F013_이름은_대소문자를_구분하지_않는다() throws Exception {
        prepareHistory();

        Page page = open("/repos/ACME/Linter");

        assertThat(page.status()).isEqualTo(200);
        assertThat(page.main()).contains("<h1>" + REPO + "</h1>");
    }

    // ── 404 ─────────────────────────────────────────────────────────

    @Test
    void 없는_레포와_공개된_소개가_없는_레포는_404다() throws Exception {
        prepareHistory();
        // Trending에만 있고 소개 행이 없는 레포 (DAY_1의 25위)
        // 진행 중인 날에만 소개된 레포
        SnapshotRef today = data.successfulSnapshot(
                LocalDate.of(2026, 11, 26), DailyRunStatus.READY, List.of(TrendingFixtures.item(1, "only/today")));
        fullIntro(today.runId(), "only/today", 1, LocalDate.of(2026, 11, 26));

        for (String path : List.of("/repos/nobody/nothing", "/repos/" + repoOf(25), "/repos/only/today")) {
            Page page = open(path);
            assertThat(page.status()).as(path).isEqualTo(404);
            assertThat(page.view()).isEqualTo("error/404");
            assertThat(page.main()).contains("주울 게 없는 곳이에요");
        }
    }
}
