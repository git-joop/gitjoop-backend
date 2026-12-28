package com.gitjoop.acceptance.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.acceptance.support.MailLinks;
import com.gitjoop.acceptance.support.TrendingFixtures;
import com.gitjoop.core.run.DailyRunStatus;
import java.time.LocalDate;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;
import org.junit.jupiter.api.Test;

/** 첫 화면 인수 테스트 (TE-007): F-029. */
class HomeAcceptanceTest extends WebAcceptanceSupport {

    private static final LocalDate OLDER = LocalDate.of(2026, 11, 23);
    private static final LocalDate LATEST = LocalDate.of(2026, 11, 24); // 미리보기로 보낸 날

    @Test
    void F029_발송된_메일이_없으면_서비스_소개와_구독_폼만_보인다() throws Exception {
        // 공개되지 않은 날만 있음: 수집 실패, 진행 중
        data.failedSnapshot(OLDER, "HTTP 503");
        var ready =
                data.successfulSnapshot(LocalDate.of(2026, 11, 25), DailyRunStatus.READY, TrendingFixtures.normal());
        fullIntro(ready.runId(), repoOf(1), 1, LocalDate.of(2026, 11, 25));

        Page page = open("/");
        String main = page.main();

        assertThat(page.status()).isEqualTo(200);
        assertThat(page.view()).isEqualTo("pages/home");
        // 서비스 소개 (04 §8.3 W1 첫머리, DEC-32)
        assertThat(page.mainText())
                .contains(
                        "매일 아침 8시, GitHub 탑10을 깃줍이 주워 드려요",
                        "탑10에 새로 올라온 저장소가 뭘 하는 건지, 왜 뜨는지 한국어로 풀어 드려요.",
                        "구독하면 가장 최근 메일부터 바로 보내 드려요.",
                        "자주 묻는 질문");
        // 구독 폼 (F-001과 같은 POST /subscribe)
        assertThat(main)
                .contains("action=\"/subscribe\"", "method=\"post\"", "name=\"email\"", "name=\"consent\"", "구독하기");
        // 메일 내용은 없다
        assertThat(main)
                .doesNotContain(
                        "오늘의 탑10",
                        "오늘 주운 저장소",
                        "최근에 주운 저장소",
                        "지난 메일 모아 보기",
                        "class=\"digest\"",
                        "id=\"" + anchorOf(1) + "\"",
                        repoOf(1));
        assertThat(page.mainText()).doesNotContain("이런 저장소도 주웠어요", "메일에서는 이렇게 전달해요", "null");
        // 오류 문구는 보이지 않는다
        assertThat(main).doesNotContain("이메일 주소 형식을 확인해 주세요.", "동의가 필요해요.");
    }

    @Test
    void F029_가장_최근_발송_메일의_1_3위가_주운_레포_판에_보인다() throws Exception {
        publishedDay(OLDER, false);
        publishedDay(LATEST, true, 4);
        data.failedSnapshot(LocalDate.of(2026, 11, 25), "HTTP 503");

        Page page = open("/");

        assertThat(page.status()).isEqualTo(200);
        Document doc = Jsoup.parse(page.html());
        Elements boards = doc.select(".home-board");
        assertThat(boards).as("주운 레포 판").hasSize(1);
        Element board = boards.getFirst();
        assertThat(board.text())
                .contains("주운 저장소", "11월 24일 (화)")
                .containsSubsequence(
                        repoOf(1) + " hook " + LATEST, repoOf(2) + " hook " + LATEST, repoOf(3) + " hook " + LATEST)
                .doesNotContain(repoOf(4), "hook " + OLDER);
        assertThat(page.mainText()).doesNotContain("11월 23일");
        assertThat(board.select("li h3 a").eachAttr("href"))
                .as("판의 제목 링크는 그날 W9의 그 레포 자리")
                .containsExactly(dayLink(1), dayLink(2), dayLink(3)); // 공개 주소 + 경로
        assertThat(page.html().indexOf("action=\"/subscribe\""))
                .as("첫 구독 폼이 주운 레포 판 위에 있다")
                .isGreaterThanOrEqualTo(0)
                .isLessThan(page.html().indexOf("home-board"));
    }

    private static String dayLink(int rank) {
        return MailLinks.BASE_URL + "/archive/" + LATEST + "#" + anchorOf(rank);
    }
}
