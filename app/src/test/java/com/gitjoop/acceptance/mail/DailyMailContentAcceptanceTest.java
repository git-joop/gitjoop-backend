package com.gitjoop.acceptance.mail;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.gitjoop.acceptance.support.MailLinks;
import com.gitjoop.mail.send.OutgoingMail;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.IntStream;
import org.jsoup.Jsoup;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

/**
 * TE-008: 정기 메일 내용·헤더 (F-008, F-009, F-031, DEC-2, planning/02 §4.1·§4.2, gitjoop-docs#41).
 *
 * <p>하루 데이터를 준비해 실제 메일 준비·발송 단계로 구독자 1명에게 보내고, {@code RecordingMailSender}에 모인
 * 메일(HTML·텍스트·헤더)을 확인한다. 테마(DEC-19)는 {@link ThemeAccentAcceptanceTest}.
 */
class DailyMailContentAcceptanceTest extends MailAcceptanceSupport {

    // ── F-031 미리보기 문구 ──────────────────────────────────────

    @Test
    void F031_미리보기_문구는_1위의_hook이다() {
        prepareDay(true);

        OutgoingMail mail = sendDailyMail();

        assertThat(hiddenPreheader(mail.html())).isEqualTo(HOOK + 1);
        assertThat(jdbc.queryForObject("select preheader from daily_run where id = ?", String.class, runId))
                .isEqualTo(HOOK + 1);
    }

    @Test
    void F031_1위에_hook이_없으면_미리보기_문구는_오늘의_새_레포_owner_name이다() {
        prepareDay(false);

        OutgoingMail mail = sendDailyMail();

        assertThat(hiddenPreheader(mail.html())).isEqualTo("오늘의 새 레포: " + repoAt(1));
        assertThat(mail.html()).as("2위 카드의 hook은 그대로 실린다(미리보기 문구로 쓰지 않을 뿐)").contains(HOOK + 2);
    }

    @Test
    void F031_제목은_깃줍_M_D_오늘_주운_레포_N개_형식이다() {
        prepareDay(true);

        OutgoingMail mail = sendDailyMail();

        assertThat(mail.subject()).isEqualTo("[깃줍] 11/25 오늘 주운 레포 10개");
    }

    // ── F-008, F-009 수신 거부 ─────────────────────────────────────

    @Test
    void F008_수신_거부_링크가_HTML_머리말과_꼬리말_두_곳에_있다() {
        prepareDay(true);

        OutgoingMail mail = sendDailyMail();

        String html = mail.html();
        String unsubscribeUrl = MailLinks.UNSUBSCRIBE_URL_PREFIX + subscriber.getUnsubscribeToken();
        List<Integer> links = hrefPositions(html, unsubscribeUrl);
        assertThat(links).as("이 구독자의 수신 거부 링크").hasSize(2);
        int sectionStart = html.indexOf("새로 들어온 레포");
        int lastCard = html.lastIndexOf("https://github.com/" + repoAt(10));
        assertThat(sectionStart).isPositive();
        assertThat(links.get(0)).as("머리말: 탑10 섹션보다 앞").isLessThan(sectionStart);
        assertThat(links.get(1)).as("꼬리말: 마지막 레포보다 뒤").isGreaterThan(lastCard);
    }

    @Test
    void F008_수신_거부_링크가_텍스트_버전_머리말과_꼬리말에도_있다() {
        prepareDay(true);

        OutgoingMail mail = sendDailyMail();

        String text = mail.text();
        String line = "수신 거부: " + MailLinks.UNSUBSCRIBE_URL_PREFIX + subscriber.getUnsubscribeToken();
        int first = text.indexOf(line);
        int last = text.lastIndexOf(line);
        assertThat(first).isNotNegative();
        assertThat(last).isGreaterThan(first);
        assertThat(first).isLessThan(text.indexOf("새로 들어온 레포"));
        assertThat(last).isGreaterThan(text.lastIndexOf("https://github.com/" + repoAt(10)));
    }

    @Test
    void F008_메일의_수신_거부_링크를_열면_확인_화면이_나오고_구독자는_그대로다() throws Exception {
        prepareDay(true);
        OutgoingMail mail = sendDailyMail();
        String token = subscriber.getUnsubscribeToken();
        assertThat(hrefPositions(mail.html(), MailLinks.UNSUBSCRIBE_URL_PREFIX + token))
                .isNotEmpty();

        mvc.perform(get("/unsubscribe").queryParam("token", token)).andExpect(status().isOk());

        assertThat(subscriberCount()).isEqualTo(1);
    }

    @Test
    void F009_List_Unsubscribe와_List_Unsubscribe_Post_헤더가_있다() {
        prepareDay(true);

        OutgoingMail mail = sendDailyMail();

        assertThat(mail.headers())
                .containsEntry(
                        "List-Unsubscribe",
                        "<" + MailLinks.ONE_CLICK_URL_PREFIX + subscriber.getUnsubscribeToken() + ">")
                .containsEntry("List-Unsubscribe-Post", "List-Unsubscribe=One-Click");
    }

    @Test
    void F009_List_Unsubscribe_주소로_원클릭_POST를_보내면_확인_없이_구독자가_삭제된다() throws Exception {
        prepareDay(true);
        OutgoingMail mail = sendDailyMail();
        String header = mail.headers().get("List-Unsubscribe");
        URI uri = URI.create(header.substring(1, header.length() - 1));
        String token = uri.getQuery().substring("token=".length());

        mvc.perform(post(uri.getPath())
                        .queryParam("token", token)
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .content("List-Unsubscribe=One-Click".getBytes(StandardCharsets.UTF_8)))
                .andExpect(status().isOk());

        assertThat(subscriberCount()).isZero();
    }

    // ── DEC-2 웹 전용 필드 ─────────────────────────────────────────

    @Test
    void DEC2_메일에_웹_전용_필드_easyExplanation_근거_detail이_없다() {
        prepareDay(true);

        OutgoingMail mail = sendDailyMail();

        for (String body : List.of(mail.html(), mail.text())) {
            assertThat(body).doesNotContain(EASY, EVIDENCE, DETAIL);
            // 대조군: 메일 노출 필드는 실려 있다 (같은 소개 행에서 웹 전용만 빠짐)
            assertThat(body).contains(HOOK + 1, ONE_LINER + 1, REASON + 1);
        }
    }

    // ── 새로 들어온 레포 구역 (planning/02 §4.1·§4.2, FE-027) ───────────────────

    @Test
    void 처음_들어온_탑10이_순위순으로_실리고_구역은_새로_들어온_레포_하나다() {
        prepareDay(true);

        OutgoingMail mail = sendDailyMail();

        List<String> expected = IntStream.rangeClosed(1, 10)
                .mapToObj(MailAcceptanceSupport::repoAt)
                .toList();
        List<String> htmlOrder =
                githubLinks(mail.html()).stream().map(l -> l[0]).toList();
        assertThat(htmlOrder).as("HTML: 저장 순서(10위→1위)가 아니라 순위순").containsExactlyElementsOf(expected);

        String text = mail.text();
        List<Integer> textPositions = expected.stream()
                .map(name -> text.indexOf("https://github.com/" + name))
                .toList();
        assertThat(textPositions).doesNotContain(-1).isSorted();

        assertThat(count(mail.html(), "새로 들어온 레포")).as("구역 제목 1개 (title 제외 본문)").isEqualTo(1);
        assertThat(count(text, "새로 들어온 레포")).isEqualTo(1);
        assertThat(mail.html()).doesNotContain("계속 있는 레포", "오늘의 탑10");
        assertThat(text).doesNotContain("계속 있는 레포", "오늘의 탑10");
    }

    @Test
    void 짧은_소개_레포는_그_순위_자리에_한_줄이다() {
        prepareDay(true);

        OutgoingMail mail = sendDailyMail();

        // HTML: 이름 링크는 모두 이름만, 레포 10개 모두에 레포 상세 링크 (FE-045, DEC-50)
        List<String[]> links = githubLinks(mail.html());
        assertThat(links).hasSize(10);
        for (int rank = 1; rank <= 10; rank++) {
            String[] link = links.get(rank - 1);
            assertThat(link[1]).as("%d위 이름 링크", rank).isEqualTo(repoAt(rank));
        }
        List<String> repoLinks = Jsoup.parse(mail.html()).select("a[href^=" + BASE + "/repos/]").stream()
                .map(a -> a.text() + " " + a.attr("href"))
                .toList();
        assertThat(repoLinks)
                .containsExactlyElementsOf(IntStream.rangeClosed(1, 10)
                        .mapToObj(rank -> repoLinkAt(rank, " "))
                        .toList());
        for (int rank = 1; rank <= 10; rank++) {
            String line = repoLinkAt(rank, ": ");
            assertThat(mail.text().lines().map(String::strip).filter(line::equals))
                    .as("%d위 텍스트 링크", rank)
                    .hasSize(1);
        }
        assertThat(mail.html()).doesNotContain("자세히 보기");
        assertThat(mail.html()).doesNotContain("archive/2026-11-25#owner" + SHORT_RANK + "--repo" + SHORT_RANK);

        // 텍스트: "5위 ▲1 owner5/repo5  오늘 +950  총 9,500" 한 줄 (순위, 순위 변화, 이름, 오늘, 총)
        List<String> lines = mail.text().lines().toList();
        String shortLine = lines.stream()
                .filter(l -> l.contains(repoAt(SHORT_RANK) + "  오늘"))
                .findFirst()
                .orElseThrow();
        assertThat(shortLine).isEqualTo(SHORT_RANK + "위 ▲1 " + repoAt(SHORT_RANK) + "  오늘 +950  총 9,500");
        int index = lines.indexOf(shortLine);
        assertThat(String.join("\n", lines.subList(0, index)))
                .contains(repoAt(SHORT_RANK - 1))
                .doesNotContain("https://github.com/" + repoAt(SHORT_RANK + 1));
        assertThat(String.join("\n", lines.subList(index + 1, lines.size())))
                .contains("https://github.com/" + repoAt(SHORT_RANK + 1));
    }

    @Test
    void 메일에_유형_배지_옛_섹션_연속_탑10_문구가_없다() {
        prepareDay(true);

        OutgoingMail mail = sendDailyMail();

        for (String body : List.of(mail.subject(), mail.html(), mail.text())) {
            assertThat(body).doesNotContain(REMOVED_WORDS.toArray(String[]::new));
        }
    }

    // ── 메일 앱 호환을 위한 기본 조건 (03-frontend-stack.md §4, 04-ui-design.md §4.1 Gmail 잘림, 메일 앱 목록은 test resources
    // acceptance/mail/mail-clients.md) ──

    @Test
    void 메일_HTML은_메일_앱이_지우는_요소_없이_Gmail_잘림_한도보다_작다() {
        prepareDay(true);

        OutgoingMail mail = sendDailyMail();

        String html = mail.html();
        assertThat(html)
                .doesNotContain("<style", "<link", "<script", "var(--", "@media")
                .doesNotContainPattern("<img\\s(?![^>]*src=\"" + Pattern.quote(BASE + "/brand/png/") + ")");
        // Gmail은 HTML이 102KB를 넘으면 뒷부분(꼬리말 수신 거부 포함)을 잘라 "전체 메일 보기"로 숨긴다
        assertThat(html.getBytes(StandardCharsets.UTF_8).length).isLessThan(102 * 1024);
        assertThat(mail.text()).isNotBlank();
    }

    /** n위 레포의 레포 상세 링크: 짧은 소개만 한 레포는 "레포 보기", 나머지는 그날의 자세한 분석. */
    private static String repoLinkAt(int rank, String separator) {
        String page = BASE + "/repos/" + repoAt(rank);
        return rank == SHORT_RANK
                ? "레포 보기" + separator + page
                : "자세한 분석 보기" + separator + page + "?date=2026-11-25#"
                        + repoAt(rank).replace("/", "--") + ":detail";
    }

    private int subscriberCount() {
        return jdbc.queryForObject("select count(*) from subscriber", Integer.class);
    }

    /** 본문({@code <body>} 뒤)에서 나온 횟수. */
    private static int count(String s, String needle) {
        int body = s.indexOf("<body");
        String target = body >= 0 ? s.substring(body) : s;
        int n = 0;
        for (int i = target.indexOf(needle); i >= 0; i = target.indexOf(needle, i + 1)) {
            n++;
        }
        return n;
    }
}
