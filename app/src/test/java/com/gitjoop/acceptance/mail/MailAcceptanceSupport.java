package com.gitjoop.acceptance.mail;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.gitjoop.acceptance.support.AcceptanceTest;
import com.gitjoop.acceptance.support.MailLinks;
import com.gitjoop.acceptance.support.RecordingMailSender.SentMail;
import com.gitjoop.acceptance.support.TrendingFixtures;
import com.gitjoop.batch.collect.TrendingItem;
import com.gitjoop.batch.send.PrepareStep;
import com.gitjoop.batch.send.SendStep;
import com.gitjoop.core.intro.AnalysisStatus;
import com.gitjoop.core.intro.IntroVolume;
import com.gitjoop.core.intro.ShortReason;
import com.gitjoop.core.run.DailyRunStatus;
import com.gitjoop.core.subscription.Subscriber;
import com.gitjoop.mail.send.OutgoingMail;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * TE-008 공용: 하루 데이터(스냅샷 + 소개 10개 + 활성 구독자)를 준비하고, 실제 메일 준비·발송 단계(BE-013)로
 * 정기 메일을 만들어 {@code RecordingMailSender}에서 꺼낸다. 메일은 실제 템플릿(FE-004·FE-005)과
 * 실제 {@code theme.yml}로 렌더링된다.
 *
 * <p>렌더링된 HTML은 app 테스트 클래스패스에 HTML 파서가 없어 정규식으로 읽는다. 메일 템플릿은 속성 순서가
 * 고정(th:href → th:style)이라 {@code <a href="…" style="…">} 모양으로 나온다(속성 사이 공백·줄바꿈은 템플릿 그대로).
 */
abstract class MailAcceptanceSupport extends AcceptanceTest {

    static final String SUBSCRIBER = "reader@example.com";
    static final String BASE = MailLinks.BASE_URL;

    /** 짧은 소개(SHORT)로 두는 순위. 중간 순위에 끼워 "그 자리에 한 줄"을 확인한다. */
    static final int SHORT_RANK = 5;

    /** 웹 전용 필드 값의 머리. 메일 어디에도 나오면 안 된다 (DEC-2). */
    static final String EASY = "쉬운설명표식";

    static final String EVIDENCE = "근거문구표식";
    static final String DETAIL = "자세한설명표식";
    /** 메일에 나와야 하는 필드 값의 머리 (대조군). */
    static final String HOOK = "훅문구";

    static final String ONE_LINER = "한줄소개문구";
    static final String REASON = "주목이유문구";

    private static final Pattern GITHUB_LINK =
            Pattern.compile("<a\\s+href=\"https://github\\.com/([^\"]+)\"[^>]*>([^<]*)</a>");
    private static final Pattern HIDDEN_PREHEADER =
            Pattern.compile("<div\\s+style=\"display:none;[^\"]*\">([^<]*)</div>");

    @Autowired
    PrepareStep prepareStep;

    @Autowired
    SendStep sendStep;

    /** 오늘(2026-11-25) 실행의 ID. {@link #prepareDay}가 채운다. */
    long runId;

    Subscriber subscriber;

    /** 1~10위 레포 이름. 1위는 {@code owner1/repo1}. */
    static String repoAt(int rank) {
        return "owner" + rank + "/repo" + rank;
    }

    /**
     * 어제·오늘 성공 스냅샷(25개)과 오늘 소개 행 10개, 활성 구독자 1명을 만든다.
     * 소개 행은 순위와 다른 순서(10위 → 1위)로 저장해, 메일 순서가 저장 순서가 아니라 순위를 따르는지 본다.
     * {@link #SHORT_RANK}위만 짧은 소개(AI 실패), 나머지는 전체 소개(모든 글 칸 + 근거 문구). 어제 순위는 모두 한 칸 아래.
     *
     * @param firstHasHook false면 1위 전체 소개의 hook을 비운다 (F-031 대체 문구 확인)
     */
    void prepareDay(boolean firstHasHook) {
        LocalDate today = clock.today();
        List<TrendingItem> yesterdayItems = new ArrayList<>();
        for (int rank = 1; rank <= TrendingFixtures.NORMAL_SIZE; rank++) {
            // 어제는 오늘 (rank)위 레포가 (rank + 1)위였다 → 오늘 ▲1
            yesterdayItems.add(TrendingFixtures.item(rank + 1, repoAt(rank)));
        }
        data.successfulSnapshot(today.minusDays(1), yesterdayItems);
        runId = data.successfulSnapshot(today, DailyRunStatus.ANALYZING, TrendingFixtures.normal())
                .runId();

        for (int rank = 10; rank >= 1; rank--) {
            int r = rank;
            if (r == SHORT_RANK) {
                data.introduction(runId, repoAt(r), r, IntroVolume.FULL, i -> {
                    i.setPreviousRank(r + 1);
                    i.setVolume(IntroVolume.SHORT);
                    i.setShortReason(ShortReason.AI_FAILED);
                    i.setAnalysisStatus(AnalysisStatus.FAILED);
                });
                continue;
            }
            data.introduction(runId, repoAt(r), r, IntroVolume.FULL, i -> {
                i.setPreviousRank(r + 1);
                i.setAnalysisStatus(AnalysisStatus.DONE);
                i.setHook(r == 1 && !firstHasHook ? null : HOOK + r);
                i.setOneLiner(ONE_LINER + r);
                i.setEasyExplanation(EASY + r);
                i.setReason(REASON + r);
                i.setEvidenceText(EVIDENCE + r);
                i.setDetail(DETAIL + r);
                i.setAnalyzedAt(clock.instant());
            });
        }
        subscriber = data.activeSubscriber(SUBSCRIBER);
        // 미리보기 기간이 끝난 날: 구독자에게 보낸다 (준비 단계는 이미 고정된 preview를 그대로 둔다)
        jdbc.update("update daily_run set preview = false where id = ?", runId);
    }

    /** 준비·발송 단계를 돌리고 구독자에게 간 정기 메일 1통을 돌려준다. */
    OutgoingMail sendDailyMail() {
        prepareStep.run(runId);
        SendStep.Result result = sendStep.run(runId);
        assertThat(result.sent()).isEqualTo(1);
        List<SentMail> mails = mailSender.sentTo(SUBSCRIBER);
        assertThat(mails).hasSize(1);
        return mails.getFirst().mail();
    }

    /** {@code email}로 구독을 신청(동의 포함)하고 그 주소로 간 인증 메일 1통을 돌려준다. */
    OutgoingMail sendVerificationMail(String email) throws Exception {
        mvc.perform(post("/subscribe").param("email", email).param("consent", "true"))
                .andReturn();
        List<SentMail> mails = mailSender.sentTo(email);
        assertThat(mails).hasSize(1);
        return mails.getFirst().mail();
    }

    /** HTML 본문의 GitHub 링크(이름, 링크 글자)를 나온 순서대로. */
    static List<String[]> githubLinks(String html) {
        List<String[]> links = new ArrayList<>();
        Matcher m = GITHUB_LINK.matcher(html);
        while (m.find()) {
            links.add(new String[] {m.group(1), unescape(m.group(2))});
        }
        return links;
    }

    /** 숨은 미리보기 문구 요소의 글자. 없으면 null. */
    static String hiddenPreheader(String html) {
        Matcher m = HIDDEN_PREHEADER.matcher(html);
        return m.find() ? unescape(m.group(1)) : null;
    }

    /** {@code href="url"}가 나온 위치들. */
    static List<Integer> hrefPositions(String html, String url) {
        List<Integer> positions = new ArrayList<>();
        String needle = "href=\"" + url.replace("&", "&amp;") + "\"";
        for (int i = html.indexOf(needle); i >= 0; i = html.indexOf(needle, i + 1)) {
            positions.add(i);
        }
        return positions;
    }

    static String unescape(String s) {
        return s.replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&quot;", "\"")
                .replace("&#39;", "'")
                .replace("&amp;", "&");
    }

    /** 메일에 없어야 하는 #41 이전 섹션·배지·연속 탑10 문구 (planning/02 §4.1·§4.2, 04-ui-design.md §4.4). */
    static final Set<String> REMOVED_WORDS = Set.of(
            "새로 등장한 레포",
            "계속 머무는 레포",
            "연속 탑10",
            "오늘 처음 탑10",
            "일째 탑10",
            "[탑10]",
            "[신규]",
            "[재등장]",
            "신규 진입",
            "재등장",
            "다시 등장",
            "NEW",
            "REENTRY");
}
