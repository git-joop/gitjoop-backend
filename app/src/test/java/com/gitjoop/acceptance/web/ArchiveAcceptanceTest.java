package com.gitjoop.acceptance.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import com.gitjoop.acceptance.support.MailLinks;
import com.gitjoop.acceptance.support.TrendingFixtures;
import com.gitjoop.core.run.DailyRunStatus;
import java.net.URI;
import java.time.LocalDate;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

/**
 * 아카이브 화면 인수 테스트 (TE-007): F-011 날짜별 목록(DEC-12 미리보기 포함), F-012 날짜별 상세, 없는 날짜 404.
 * 시계는 2026-11-25(수) 05:00 KST이고, 지난 날을 공개된 날로 만든다.
 */
@ExtendWith(OutputCaptureExtension.class)
class ArchiveAcceptanceTest extends WebAcceptanceSupport {

    private static final LocalDate SEND_MISSED_DAY = LocalDate.of(2026, 11, 19);
    private static final LocalDate MISSED_DAY = LocalDate.of(2026, 11, 20);
    private static final LocalDate DAY_1 = LocalDate.of(2026, 11, 21); // 공개 (토)
    private static final LocalDate FAILED_DAY = LocalDate.of(2026, 11, 22); // 수집 실패
    private static final LocalDate PREVIEW_DAY = LocalDate.of(2026, 11, 23); // 미리보기로 보낸 날 (월)
    private static final LocalDate DAY_3 = LocalDate.of(2026, 11, 24); // 공개 (화)
    private static final LocalDate TODAY = LocalDate.of(2026, 11, 25); // 진행 중 (READY)

    private static final Pattern ARCHIVE_LINK = Pattern.compile("href=\"/archive/(\\d{4}-\\d{2}-\\d{2})\"");
    private static final Pattern ANCHOR = Pattern.compile("id=\"(owner\\d+--repo\\d+)\"");

    /** 공개된 날 3개(그중 하나는 미리보기)와 공개되지 않은 날 4개. */
    private void prepareDays() {
        data.successfulSnapshot(SEND_MISSED_DAY, DailyRunStatus.SEND_MISSED, TrendingFixtures.normal());
        data.run(MISSED_DAY, DailyRunStatus.MISSED);
        publishedDay(DAY_1, false);
        data.failedSnapshot(FAILED_DAY, "HTTP 503");
        publishedDay(PREVIEW_DAY, true, 4);
        publishedDay(DAY_3, false);
        var today = data.successfulSnapshot(TODAY, DailyRunStatus.READY, TrendingFixtures.normal());
        fullIntro(today.runId(), repoOf(1), 1, TODAY);
    }

    // ── F-011 아카이브 날짜별 목록 ────────────────────────────────────

    @Test
    void F011_발송된_날이_최신_날짜순으로_보인다() throws Exception {
        prepareDays();

        Page page = open("/archive/dates");

        assertThat(page.status()).isEqualTo(200);
        assertThat(page.view()).isEqualTo("pages/archive-list");
        assertThat(page.all(ARCHIVE_LINK)).containsExactly("2026-11-24", "2026-11-23", "2026-11-21");
        String main = page.main();
        assertThat(main).contains("11월 24일 (화)", "11월 23일 (월)", "11월 21일 (토)");
        assertThat(main.indexOf("11월 24일 (화)")).isLessThan(main.indexOf("11월 23일 (월)"));
        assertThat(main.indexOf("11월 23일 (월)")).isLessThan(main.indexOf("11월 21일 (토)"));
        // 한 줄: 날짜 · 레포 수 · headline(1위 hook)
        assertThat(main).contains("저장소 10개", repoOf(1) + " hook " + DAY_3);
    }

    @Test
    void F011_DEC12_미리보기로_보낸_날도_목록과_상세에_나온다() throws Exception {
        prepareDays();

        Page list = open("/archive/dates");
        Page detail = open("/archive/" + PREVIEW_DAY);

        assertThat(list.all(ARCHIVE_LINK)).contains(PREVIEW_DAY.toString());
        assertThat(list.main()).contains(repoOf(1) + " hook " + PREVIEW_DAY);
        assertThat(detail.status()).isEqualTo(200);
        assertThat(detail.view()).isEqualTo("pages/archive-detail");
        assertThat(detail.main()).contains("11월 23일 (월)", repoOf(1) + " hook " + PREVIEW_DAY);
        // 웹에는 미리보기 띠가 없고 미리보기 여부를 따로 표시하지 않는다 (04-ui-design.md §7.5)
        assertThat(detail.html()).doesNotContain("미리보기 메일이에요");
        assertThat(list.html()).doesNotContain("미리보기 메일이에요");
    }

    @Test
    void F011_수집_실패_건너뛴_날_진행_중인_날은_목록과_상세에_나오지_않는다() throws Exception {
        prepareDays();

        Page list = open("/archive/dates");

        assertThat(list.all(ARCHIVE_LINK))
                .doesNotContain(
                        FAILED_DAY.toString(), MISSED_DAY.toString(), SEND_MISSED_DAY.toString(), TODAY.toString());
        assertThat(list.main()).doesNotContain("11월 22일", "11월 20일", "11월 19일", "11월 25일");
        for (LocalDate hidden : List.of(FAILED_DAY, MISSED_DAY, SEND_MISSED_DAY, TODAY)) {
            Page detail = open("/archive/" + hidden);
            assertThat(detail.status()).as("%s 상세", hidden).isEqualTo(404);
            assertThat(detail.view()).isEqualTo("error/404");
        }
    }

    @Test
    void F011_발송된_날이_없으면_빈_상태_문구가_보인다() throws Exception {
        data.failedSnapshot(FAILED_DAY, "HTTP 503");

        Page page = open("/archive/dates");

        assertThat(page.status()).isEqualTo(200);
        assertThat(page.all(ARCHIVE_LINK)).isEmpty();
        assertThat(page.main()).contains("아직 주운 저장소가 없어요. 첫 메일을 보내면 여기에 모아 둘게요.");
    }

    // ── F-012 아카이브 날짜별 상세 ────────────────────────────────────

    @Test
    void F012_그날_처음_들어온_탑10이_새로_들어온_레포_구역에_순위순으로_모두_나온다() throws Exception {
        prepareDays();

        Page page = open("/archive/" + PREVIEW_DAY);

        assertThat(page.status()).isEqualTo(200);
        // 1~10위가 순위순으로 한 번씩 (전체 소개 카드와 짧은 소개 한 줄이 섞임). 11위 아래는 없다.
        assertThat(page.all(ANCHOR))
                .containsExactlyElementsOf(IntStream.rangeClosed(1, 10)
                        .mapToObj(WebAcceptanceSupport::anchorOf)
                        .toList());
        assertThat(page.main()).contains("오늘 주운 저장소 10개", "새로 들어온 저장소");
        assertThat(page.html()).doesNotContain(repoOf(11));
        // 모두 처음 들어온 날이라 구역은 "새로 들어온 레포" 하나 (FE-027, 옛 "오늘의 탑10" 제목 없음)
        assertThat(page.main()).doesNotContain("오늘의 탑10", "계속 있는 저장소", "새로 등장한 저장소", "계속 머무는 저장소");
        // 순위 문구
        for (int rank = 1; rank <= 10; rank++) {
            assertThat(page.blockText(anchorOf(rank), anchorOf(rank + 1))).contains(rank + "위");
        }
    }

    @Test
    void F012_전체_소개_카드에_웹_전용_필드가_보인다() throws Exception {
        prepareDays();

        Page page = open("/archive/" + DAY_3);
        String card = page.block(anchorOf(2), anchorOf(3));

        assertThat(card)
                .contains(
                        repoOf(2) + " hook " + DAY_3,
                        "https://github.com/" + repoOf(2),
                        ">오늘 +980</span>",
                        ">총 9,800</span>",
                        // 웹 전용 (planning/02 §4.2): 쉬운 설명, 근거 문구, 레포 상세 링크(DEC-50)
                        "쉽게 설명하면",
                        repoOf(2) + " 쉬운 설명 " + DAY_3,
                        "왜 주목받나요?",
                        repoOf(2) + " 주목받는 이유 " + DAY_3,
                        "근거: README 업데이트, CHANGELOG 업데이트",
                        "href=\"" + detailLink(2, DAY_3) + "\"",
                        ">자세한 분석 보기</a>");
        // 쉬운 설명이 있으면 한 줄 소개는 없고, 자세한 분석은 레포 상세에만 있다 (DEC-50)
        assertThat(card)
                .doesNotContain(
                        repoOf(2) + " 한 줄 소개 " + DAY_3, "<details", "자세한 분석 펼치기", repoOf(2) + " 자세한 분석 " + DAY_3);
        assertThat(page.html()).doesNotContain("<details", "<script");

        assertThat(open("/repos/" + repoOf(2)).main())
                .contains(repoOf(2) + " 자세한 분석 " + DAY_3)
                .doesNotContain("intro-detail", "펼치기", "접기");
    }

    /** 그날 기준 가장 최근 전체 소개가 {@code date}인 레포의 레포 상세 링크 (02-architecture.md §6.3). */
    private static String detailLink(int rank, LocalDate date) {
        return MailLinks.BASE_URL + "/repos/" + repoOf(rank) + "?date=" + date;
    }

    @Test
    void F012_짧은_소개는_같은_순위_자리에_한_줄로_나온다() throws Exception {
        prepareDays();

        Page page = open("/archive/" + PREVIEW_DAY);
        String line = page.block(anchorOf(4), anchorOf(5));

        assertThat(page.indexOfId(anchorOf(3))).isLessThan(page.indexOfId(anchorOf(4)));
        assertThat(page.indexOfId(anchorOf(4))).isLessThan(page.indexOfId(anchorOf(5)));
        assertThat(line)
                .contains(
                        "href=\"https://github.com/" + repoOf(4) + "\"",
                        ">오늘 +960</span>",
                        ">총 9,600</span>",
                        "오늘은 소개 글을 준비하지 못해 순위만 알려 드려요.",
                        "href=\"" + detailLink(4, DAY_1) + "\"");
        assertThat(page.blockText(anchorOf(4), anchorOf(5))).contains("4위");
        assertThat(line).doesNotContain("쉽게 설명하면", "왜 주목받나요?", "<details");
    }

    @Test
    void F012_상세에_연속_탑10_문구가_없다() throws Exception {
        prepareDays();
        // 여러 날 연속으로 탑10에 있었던 레포들 (DAY_1, PREVIEW_DAY, DAY_3)

        Page page = open("/archive/" + DAY_3);

        assertThat(page.status()).isEqualTo(200);
        assertThat(page.html()).doesNotContain("연속 탑10", "오늘 처음 탑10", "일 연속");
    }

    // ── 404 ─────────────────────────────────────────────────────────

    @Test
    void 없는_날짜와_형식이_틀린_날짜는_404다() throws Exception {
        prepareDays();

        for (String date : List.of("2026-11-18", "2030-01-01", "2026-1-5", "20261124", "2026-02-30", "latest")) {
            Page page = open("/archive/" + date);
            assertThat(page.status()).as("/archive/%s", date).isEqualTo(404);
            assertThat(page.view()).isEqualTo("error/404");
            assertThat(page.main()).contains("주울 게 없는 곳이에요", "주소를 다시 확인해 주세요.");
        }
    }

    // ── F-011 한 달씩 (BE-142, DEC-58) ─────────────────────────────────

    private static final Pattern TITLE = Pattern.compile("<title>([^<]*)</title>");
    private static final Pattern NOINDEX = Pattern.compile("<meta name=\"robots\" content=\"(noindex)\"");

    private void prepareMonths() {
        publishedDay(LocalDate.of(2026, 7, 31), false);
        publishedDay(LocalDate.of(2026, 9, 30), false);
        publishedDay(LocalDate.of(2026, 10, 1), false);
        prepareDays();
    }

    @Test
    void F011_달을_고르면_그_달의_공개된_날만_보이고_제목에_달이_있다() throws Exception {
        prepareMonths();

        Page first = open("/archive/dates");
        assertThat(first.all(ARCHIVE_LINK)).containsExactly("2026-11-24", "2026-11-23", "2026-11-21", "2026-10-01");
        assertThat(first.all(TITLE)).containsExactly("날짜별 GitHub 트렌딩 소개 · 깃줍");
        assertThat(first.all(NOINDEX)).isEmpty();

        Page november = open("/archive/dates?month=2026-11");
        assertThat(november.status()).isEqualTo(200);
        assertThat(november.all(ARCHIVE_LINK)).containsExactly("2026-11-24", "2026-11-23", "2026-11-21");
        assertThat(november.all(TITLE)).containsExactly("2026년 11월 GitHub 트렌딩 소개 · 깃줍");
        assertThat(november.all(NOINDEX)).isEmpty();

        Page september = open("/archive/dates?month=2026-09");
        assertThat(september.all(ARCHIVE_LINK)).containsExactly("2026-09-30");
        assertThat(september.main()).doesNotContain("seat--lead");
    }

    @Test
    void F011_틀린_달은_200이고_처음_화면과_내용이_같고_noindex이며_경고를_남기지_않는다(CapturedOutput output) throws Exception {
        prepareMonths();
        Page first = open("/archive/dates");
        int before = output.getAll().length();

        for (String month : List.of(
                "2026-08",
                "2026-12",
                "2027-01",
                "2026-13",
                "2026-1",
                "abc",
                "%00",
                "%F0%9F%90%B9",
                "2026-11,2026-09")) {
            Page page = open(URI.create("/archive/dates?month=" + month));
            assertThat(page.status()).as(month).isEqualTo(200);
            assertThat(page.main()).as(month).isEqualTo(first.main());
            assertThat(page.all(TITLE)).as(month).isEqualTo(first.all(TITLE));
            assertThat(page.all(NOINDEX)).as(month).containsExactly("noindex");
        }
        Page empty = open("/archive/dates?month=");
        assertThat(empty.main()).isEqualTo(first.main());
        assertThat(empty.all(NOINDEX)).isEmpty();
        assertThat(output.getAll().substring(before)).doesNotContain("WARN", "ERROR", "Exception");
    }

    private Page open(URI uri) throws Exception {
        return perform(get(uri));
    }
}
