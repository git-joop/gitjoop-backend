package com.gitjoop.acceptance.repoarchive;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.acceptance.support.MailLinks;
import com.gitjoop.acceptance.support.RecordingMailSender.SentMail;
import com.gitjoop.batch.send.PrepareStep;
import com.gitjoop.batch.send.SendStep;
import com.gitjoop.core.run.DailyRunStatus;
import com.gitjoop.mail.send.OutgoingMail;
import java.net.URI;
import java.time.LocalDate;
import java.util.List;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * 레포 아카이브 주소 인수 테스트 (TE-017, F-048): {@code /archive/dates}(W8) → {@code /archive/{date}}(W9), 정기 메일의 레포
 * 상세 주소와 이미 보낸 주소({@code /archive}, {@code /archive/{date}#{앵커}}, {@code /repos/{owner}/{name}})가 그대로 열린다. 모든 공개 화면 머리에 레포 아카이브·날짜별
 * 소개 두 링크가 있고, 지금 보는 갈래에 {@code aria-current="page"}가 붙는다. 꼬리말에도 두 링크가 있다(TE-021, 04 §7.0).
 */
class ArchiveAddressAcceptanceTest extends RepoArchiveAcceptanceSupport {

    private static final String READER = "reader@example.com";

    @Autowired
    PrepareStep prepareStep;

    @Autowired
    SendStep sendStep;

    /**
     * 오늘(2026-11-25) 정기 메일을 실제 준비·발송 단계로 보내고 구독자가 받은 1통을 돌려준다. 상태 전이는 스케줄러 몫이라
     * 보낸 뒤 그날을 공개(SENT)로 둔다.
     */
    private OutgoingMail sendTodayMail() {
        LocalDate today = clock.today();
        long runId = publishDay(today, "mail/first", "mail/second").runId();
        jdbc.update("update daily_run set status = ? where id = ?", DailyRunStatus.ANALYZING.name(), runId);
        data.activeSubscriber(READER);
        prepareStep.run(runId);
        assertThat(sendStep.run(runId).sent()).isEqualTo(1);
        jdbc.update("update daily_run set status = ? where id = ?", DailyRunStatus.SENT.name(), runId);
        List<SentMail> mails = mailSender.sentTo(READER);
        assertThat(mails).hasSize(1);
        return mails.getFirst().mail();
    }

    @Test
    void F048_날짜별_소개_목록에서_그날_화면으로_가는_링크가_열린다() throws Exception {
        publishDay(LocalDate.of(2026, 11, 20), "day/one");
        publishDay(LocalDate.of(2026, 11, 22), "day/two");

        Page dates = open("/archive/dates");
        assertThat(dates.status()).isEqualTo(200);
        List<String> dayLinks = dates.doc().select("main a[href^=/archive/2026-]").stream()
                .map(a -> a.attr("href"))
                .distinct()
                .toList();
        assertThat(dayLinks).as("W8의 날짜 링크, 최신순").containsExactly("/archive/2026-11-22", "/archive/2026-11-20");

        Page day = open(dayLinks.getFirst());
        assertThat(day.status()).isEqualTo(200);
        assertThat(day.doc().getElementById("day--two")).as("그날 소개 카드 앵커").isNotNull();
        assertThat(open("/archive/2026-11-21").status()).as("공개되지 않은 날은 404").isEqualTo(404);
    }

    @Test
    void F048_정기_메일의_레포_상세_주소가_열리고_그날_자세한_분석이_있다() throws Exception {
        OutgoingMail mail = sendTodayMail();

        List<String> htmlLinks = Jsoup.parse(mail.html()).select("a").stream()
                .filter(a -> a.text().equals("자세한 분석 보기"))
                .map(a -> a.attr("href"))
                .toList();
        assertThat(htmlLinks)
                .as("HTML 메일의 자세한 분석 보기 주소")
                .containsExactly(
                        MailLinks.BASE_URL + "/repos/mail/first?date=2026-11-25",
                        MailLinks.BASE_URL + "/repos/mail/second?date=2026-11-25");
        assertThat(mail.text()).contains("자세한 분석 보기: " + htmlLinks.getFirst());

        for (String link : htmlLinks) {
            String path = link.substring(MailLinks.BASE_URL.length());
            Page page = open(path);
            assertThat(page.status()).as("메일 주소 %s가 열린다", link).isEqualTo(200);
            assertThat(page.doc().select("section.repo-intro > .detail-body"))
                    .as("%s에 자세한 분석이 있다", path)
                    .hasSize(1);
        }
    }

    /** FE-045~FE-049 사이에 보낸 메일의 주소에는 {@code #…:detail}이 붙어 있다. 브라우저는 {@code #} 뒤를 서버에 보내지 않는다. */
    @Test
    void F048_앵커가_붙은_예전_레포_상세_주소도_열리고_자세한_분석이_접히지_않고_있다() throws Exception {
        sendTodayMail();
        URI sent = URI.create(MailLinks.BASE_URL + "/repos/mail/first?date=2026-11-25#mail--first:detail");

        Page page = open(sent.getRawPath() + "?" + sent.getRawQuery());

        assertThat(page.status()).isEqualTo(200);
        assertThat(page.doc().getElementById(sent.getFragment()))
                .as("앵커가 없어 맨 위에서 열린다")
                .isNull();
        assertThat(page.doc().select("section.repo-intro > .detail-body"))
                .singleElement()
                .satisfies(body -> {
                    assertThat(body.hasText()).isTrue();
                    assertThat(body.closest("details")).isNull();
                });
    }

    /** 레포 상세 링크로 바뀌기 전(FE-045 이전)에 보낸 메일의 "자세히 보기" 주소. 지금 메일에는 없으므로 주소를 직접 적는다. */
    @Test
    void F048_이미_보낸_메일의_날짜별_상세_주소가_그대로_열리고_그_카드_앵커가_있다() throws Exception {
        sendTodayMail();

        Page page = open("/archive/2026-11-25");
        assertThat(page.status()).isEqualTo(200);
        for (String anchor : List.of("mail--first", "mail--second")) {
            assertThat(page.doc().getElementById(anchor))
                    .as("/archive/2026-11-25#%s의 앵커가 있다", anchor)
                    .isNotNull();
        }
    }

    @Test
    void F048_이미_보낸_주소_archive와_repos는_레포_아카이브와_레포_상세로_열린다() throws Exception {
        publishDay(LocalDate.of(2026, 11, 20), "old/link");

        Page archive = open("/archive");
        assertThat(archive.status()).isEqualTo(200);
        assertThat(archive.doc().selectFirst("main h1").text()).isEqualTo("깃줍이 주운 저장소");
        assertThat(archive.rowNames()).containsExactly("old/link");

        Page repo = open("/repos/old/link");
        assertThat(repo.status()).isEqualTo(200);
        assertThat(repo.doc().selectFirst("main h1").text()).isEqualTo("old/link hook 2026-11-20");
    }

    @Test
    void F048_모든_공개_화면_머리에_레포_아카이브와_날짜별_소개_링크가_있고_지금_갈래에_aria_current가_붙는다() throws Exception {
        publishDay(LocalDate.of(2026, 11, 20), "head/check");

        for (String path : List.of(
                "/",
                "/archive",
                "/archive/dates",
                "/archive/2026-11-20",
                "/repos/head/check",
                "/privacy",
                "/subscribe")) {
            Page page = open(path);
            assertThat(page.status()).as("%s 열림", path).isEqualTo(200);
            assertThat(page.headerLinks())
                    .as("%s 머리 링크", path)
                    .contains("저장소 아카이브 → /archive", "날짜별 소개 → /archive/dates");
        }

        assertThat(currentNav("/archive")).isEqualTo("저장소 아카이브");
        assertThat(currentNav("/repos/head/check")).isEqualTo("저장소 아카이브");
        assertThat(currentNav("/archive/dates")).isEqualTo("날짜별 소개");
        assertThat(currentNav("/archive/2026-11-20")).isEqualTo("날짜별 소개");
        assertThat(currentNav("/")).as("다른 화면은 표시 없음").isEmpty();
    }

    @Test
    void F048_모든_공개_화면_꼬리말에_레포_아카이브와_날짜별_소개_링크가_있다() throws Exception {
        publishDay(LocalDate.of(2026, 11, 20), "foot/check");

        for (String path : List.of(
                "/",
                "/archive",
                "/archive/dates",
                "/archive/2026-11-20",
                "/repos/foot/check",
                "/privacy",
                "/subscribe")) {
            Page page = open(path);
            assertThat(page.status()).as("%s 열림", path).isEqualTo(200);
            assertThat(page.footerLinks())
                    .as("%s 꼬리말 링크", path)
                    .contains("저장소 아카이브 → /archive", "날짜별 소개 → /archive/dates");
        }
    }

    private String currentNav(String path) throws Exception {
        Element header = open(path).doc().selectFirst("header");
        assertThat(header).isNotNull();
        return header.select("a[aria-current=page]").text();
    }
}
