package com.gitjoop.acceptance.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.acceptance.support.TrendingFixtures;
import com.gitjoop.core.run.DailyRunStatus;
import java.time.LocalDate;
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
        // 서비스 소개
        assertThat(main).contains("어제와 뭐가 달라졌는지", "매일 아침 주운 레포를 보내 드려요", "첫 메일이 나가면 여기에서 볼 수 있어요.");
        // 구독 폼 (F-001과 같은 POST /subscribe)
        assertThat(main)
                .contains("action=\"/subscribe\"", "method=\"post\"", "name=\"email\"", "name=\"consent\"", "구독하기");
        // 메일 내용은 없다
        assertThat(main)
                .doesNotContain(
                        "오늘의 탑10",
                        "오늘 주운 레포",
                        "지난 메일 모아 보기",
                        "class=\"digest\"",
                        "id=\"" + anchorOf(1) + "\"",
                        repoOf(1));
        // 오류 문구는 보이지 않는다
        assertThat(main).doesNotContain("이메일 주소 형식을 확인해 주세요.", "동의가 필요해요.");
    }

    @Test
    void F029_가장_최근_발송_메일의_날짜별_상세가_구독_폼_아래에_보인다() throws Exception {
        publishedDay(OLDER, false);
        publishedDay(LATEST, true, 4);
        data.failedSnapshot(LocalDate.of(2026, 11, 25), "HTTP 503");

        Page page = open("/");
        String main = page.main();
        Page detail = open("/archive/" + LATEST);

        assertThat(page.status()).isEqualTo(200);
        assertThat(main)
                .contains(
                        "11월 24일 (화)",
                        "오늘 주운 레포 10개",
                        "오늘의 탑10",
                        repoOf(1) + " hook " + LATEST,
                        "쉽게 말하면",
                        "지난 메일 모아 보기 →");
        assertThat(main).doesNotContain(repoOf(1) + " hook " + OLDER, "11월 23일");
        assertThat(main.indexOf("action=\"/subscribe\""))
                .as("구독 폼이 메일 내용 위에 있다")
                .isLessThan(main.indexOf("오늘의 탑10"));
        // W9 본문과 같은 조각: 같은 카드 순서
        assertThat(page.all(java.util.regex.Pattern.compile("id=\"(owner\\d+--repo\\d+)\"")))
                .containsExactlyElementsOf(detail.all(java.util.regex.Pattern.compile("id=\"(owner\\d+--repo\\d+)\"")))
                .hasSize(10);
        assertThat(main).doesNotContain("첫 메일이 나가면 여기에서 볼 수 있어요.");
    }
}
