package com.gitjoop.mail.render;

import com.gitjoop.core.view.CardKind;
import com.gitjoop.core.view.RankTrend;
import java.time.LocalDate;
import java.util.List;

/**
 * FE-005 테스트용 digest: 05-tickets.md §3의 <b>새 모양</b>(git-joop/gitjoop-docs#41 반영)을 그대로 옮긴 record.
 *
 * <p>머지된 core의 DigestView·RepoCardView에는 아직 "#41로 삭제" 필드가 남아 있고 BE-016이 지운다. 이 record에는 그 필드가
 * 없으므로, 템플릿이 지운 필드를 하나라도 읽으면 SpEL이 속성을 찾지 못해 렌더링이 실패한다. 그래서 이 값으로 렌더링이
 * 통과하면 BE-016 뒤에도 템플릿이 깨지지 않는다. enum은 BE-016 뒤에도 남는 값(FULL·SHORT, UP·DOWN·SAME)만 쓴다.
 */
final class TopTenDigest {

    private TopTenDigest() {}

    /** §3 DigestView 새 모양. */
    record Digest(LocalDate date, String dateLabel, String shortDateLabel, boolean preview, String subject,
                  String preheader, int totalCount, List<Card> top10, String archiveUrl, String pageUrl) {

        Digest withPreheader(String value) {
            return new Digest(date, dateLabel, shortDateLabel, preview, subject, value, totalCount, top10, archiveUrl,
                    pageUrl);
        }
    }

    /** §3 RepoCardView 새 모양. */
    record Card(CardKind kind, String fullName, String githubUrl, String anchorId, String detailUrl,
                String repoPageUrl, int rank, String rankLabel, String rankChange, RankTrend trend,
                String todayStars, String totalStars, String ageLabel, String streakLabel, String hook,
                String oneLiner, String easyExplanation, String reason, String evidenceText, String detail) {
    }

    static final String BASE = MailTemplatesTest.BASE;
    static final String PAGE = BASE + "/archive/2026-11-25";

    /** 짧은 소개 한 줄 레포의 연속 탑10 문구. 전체 소개 카드와 겹치지 않게 골랐다 (한 줄에 나오면 안 됨). */
    static final List<String> SHORT_STREAKS = List.of("2일 연속 탑10", "9일 연속 탑10");

    /**
     * 1~10위. 3위·7위가 짧은 소개 한 줄, 4위(전체 소개)·7위(한 줄)는 직전 순위가 없어 rankChange = null,
     * 5위는 reason = null, 5위·10위는 순위 그대로(SAME).
     */
    static Digest sample() {
        List<Card> cards = List.of(
                full(1, "▲2", RankTrend.UP, "+5,120", "12.3k", "3일 연속 탑10", "어제 v2.0이 나왔어요."),
                full(2, "▼1", RankTrend.DOWN, "+3,400", "88.1k", "5일 연속 탑10", "README에 새 예제가 생겼어요."),
                shortLine(3, "▲1", RankTrend.UP, "+2,104", "45.2k", SHORT_STREAKS.get(0)),
                full(4, null, null, "+1,980", "1,250", "오늘 처음 탑10", "생긴 지 2일 만에 올라왔어요."),
                full(5, "–", RankTrend.SAME, "+1,500", "7,700", "4일 연속 탑10", null),
                full(6, "▲4", RankTrend.UP, "+1,200", "3,300", "오늘 처음 탑10", "새 릴리스가 나왔어요."),
                shortLine(7, null, null, "+410", "1,251", SHORT_STREAKS.get(1)),
                full(8, "▼3", RankTrend.DOWN, "+390", "20.0k", "6일 연속 탑10", "문서가 크게 바뀌었어요."),
                full(9, "▲1", RankTrend.UP, "+350", "9,999", "7일 연속 탑10", "플러그인을 지원해요."),
                full(10, "–", RankTrend.SAME, "+300", "1000.0k", "8일 연속 탑10", "속도가 두 배가 됐어요."));
        return new Digest(LocalDate.of(2026, 11, 25), "11월 25일 (수)", "11/25", false,
                "[깃줍] 11/25 오늘 주운 레포 10개", cards.getFirst().hook(), cards.size(), cards,
                BASE + "/archive", PAGE);
    }

    static Card full(int rank, String rankChange, RankTrend trend, String today, String total, String streak,
                     String reason) {
        String name = "owner/repo-" + rank;
        return new Card(CardKind.FULL, name, "https://github.com/" + name, anchor(rank),
                PAGE + "#" + anchor(rank), "/repos/" + name, rank, rank + "위", rankChange, trend, today, total,
                "생긴 지 " + (rank + 1) + "일", streak, "이야기 제목 " + rank, "한 줄 소개 " + rank,
                "쉬운 설명 " + rank, reason, reason == null ? null : "근거 " + rank, "자세한 분석 " + rank);
    }

    static Card shortLine(int rank, String rankChange, RankTrend trend, String today, String total,
                          String streak) {
        String name = "owner/repo-" + rank;
        return new Card(CardKind.SHORT, name, "https://github.com/" + name, anchor(rank),
                PAGE + "#" + anchor(rank), "/repos/" + name, rank, rank + "위", rankChange, trend, today, total,
                "3년 차", streak, null, null, null, null, null, null);
    }

    static String anchor(int rank) {
        return "owner--repo-" + rank;
    }
}
