package com.gitjoop.acceptance.detail;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.acceptance.support.FakeGitHubClient.RepoResponse;
import com.gitjoop.acceptance.support.FakeLlmClient.Behavior;
import com.gitjoop.acceptance.support.MailLinks;
import com.gitjoop.acceptance.support.TrendingFixtures;
import com.gitjoop.core.intro.AnalysisStatus;
import com.gitjoop.core.intro.IntroVolume;
import com.gitjoop.core.run.DailyRunStatus;
import com.gitjoop.mail.send.OutgoingMail;
import java.time.Instant;
import java.util.List;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * TE-013 3~6: 자세한 분석 새 형식의 화면(F-041, W10. W9는 링크만, DEC-50), 이전 줄글 행, 다시 분석(F-038), 메일 변화 없음(DEC-2).
 * 화면은 렌더링된 HTML만 본다(03-frontend-stack.md §3, 04-ui-design.md §7.6·§7.7).
 */
class DetailScreenAcceptanceTest extends DetailFormatAcceptanceSupport {

    /** 새 릴리스가 있어 소제목 5개가 모두 저장되는 레포. */
    private static final int RICH = 1;

    private static final String ARCHIVE = "/archive/" + D2;

    private static final String RICH_PAGE = "/repos/" + repo(RICH);

    private static final List<String> RICH_HEADINGS = List.of(
            "1. " + FIRST_HEADING,
            "2. " + MIDDLE_WITH_FLOW,
            "3. " + MIDDLE_PLAIN,
            "4. " + RECENT_HEADING,
            "5. " + NOTES_HEADING);

    private static final String OLD_DETAIL = "이전 줄글 자세한 분석 표식";

    /**
     * D1·D2 이틀을 실제 단계로 돌리고(D2에 {@link #RICH}위만 새 릴리스) D2 정기 메일을 보낸 뒤 공개한다. D1 탑10은 D2와 겹치지
     * 않아 D2 탑10은 모두 처음 들어온 레포(전체 소개)다. 구독자에게 간 D2 정기 메일을 돌려준다.
     */
    private OutgoingMail publishedNewFormatDay() {
        givenDefaultRepos();
        llm.defaultBehavior(Behavior.success(RICH_RESPONSE));
        collectEarlierDayToAnalyze(D1);
        github.givenRepo(
                repo(RICH),
                RepoResponse.of(repo(RICH))
                        .withReleases(List.of(release("v2.0.0", Instant.parse("2026-11-24T12:00:00Z")))));
        long d2 = collectToAnalyze(D2);
        return sendAndPublish(d2);
    }

    private static Element detailBody(Element card) {
        Element body = card.selectFirst("details.intro-detail .detail-body");
        assertThat(body)
                .as("카드 %s에 펼치는 자세한 분석(details.intro-detail .detail-body)이 있다", card.id())
                .isNotNull();
        return body;
    }

    // ── 3. F-041 화면 ──────────────────────────────────────────

    @Test
    @DisplayName(
            "F-041 W9 → W10: 날짜별 상세에는 펼치기가 없고, 레포 상세 링크로 간 새 형식 분석은 목차가 같은 문서의 소제목 id로 이어지고, 소제목이 \"1. 어떤 프로젝트인가요\"부터 번호순이며, 흐름 단계가 단계 수만큼 상자다")
    void archiveShowsNewFormat() throws Exception {
        publishedNewFormatDay();

        Document day = page(ARCHIVE);
        assertThat(day.select("details, script")).as("W9에는 펼치기와 스크립트가 없다").isEmpty();
        String href = card(day, RICH).select("p.card__more > a").attr("href");
        assertThat(href).startsWith(MailLinks.BASE_URL + RICH_PAGE + "?date=" + D2 + "#");
        String target = href.substring(href.indexOf('#') + 1);
        String path = href.substring(MailLinks.BASE_URL.length(), href.indexOf('#'));
        assertThat(page(path).select("details.intro-detail").eachAttr("id"))
                .as("링크의 앵커는 W10의 펼치기")
                .containsExactly(target);
        assertNewFormat(path);
    }

    @Test
    @DisplayName("F-041 W10: 레포 상세의 최근 소개 카드도 새 형식(목차 → 소제목 id, 번호순 소제목, 흐름 상자)이다")
    void repoPageShowsNewFormat() throws Exception {
        publishedNewFormatDay();

        assertNewFormat(RICH_PAGE);
    }

    @Test
    @DisplayName("F-041 꾸밈: 문단의 **굵게**는 <strong>, `명령어`는 <code>이고, 문단 속 <img …> 태그는 글자 그대로 보이며 img 요소가 없다 (W10)")
    void paragraphMarksAreSafe() throws Exception {
        publishedNewFormatDay();

        String path = RICH_PAGE;
        String html = html(path);
        Element overview = section(card(Jsoup.parse(html), RICH), 1);

        assertThat(overview.select("p strong").eachText())
                .as("%s 첫 소제목 문단의 **%s** → <strong>", path, BOLD)
                .containsExactly(BOLD);
        assertThat(overview.select("p code").eachText())
                .as("%s 첫 소제목 문단의 `%s` → <code>", path, CODE)
                .containsExactly(CODE);
        assertThat(overview.text()).as("%s 문단에 표시(**, `)가 남지 않는다", path).doesNotContain("**", "`");
        assertThat(overview.select("p").eachText())
                .as("%s 문단 속 HTML 태그는 보이는 글자 그대로다", path)
                .anySatisfy(t -> assertThat(t).contains(IMG_TAG));
        assertThat(overview.select("img")).as("%s 문단에 img 요소가 생기지 않는다", path).isEmpty();
        assertThat(html)
                .as("%s 응답 HTML에서 태그 글자는 이스케이프돼 있다", path)
                .contains("&lt;img src=x onerror=alert(1)&gt;")
                .doesNotContain(IMG_TAG);
    }

    private void assertNewFormat(String path) throws Exception {
        Document page = page(path);
        Element card = card(page, RICH);
        Element body = detailBody(card);

        Elements links = body.select("nav.detail-toc a");
        assertThat(links.eachText()).as("%s 목차 글자", path).containsExactlyElementsOf(RICH_HEADINGS);
        for (Element link : links) {
            String href = link.attr("href");
            assertThat(href).as("%s 목차 링크는 같은 문서 안 앵커", path).startsWith("#");
            Element target = page.getElementById(href.substring(1));
            assertThat(target).as("%s 목차 링크 %s가 가리키는 id가 같은 문서에 있다", path, href).isNotNull();
            assertThat(target.is("section.detail-section"))
                    .as("%s 목차 링크 %s는 소제목(section.detail-section)으로 이어진다", path, href)
                    .isTrue();
            assertThat(target.selectFirst("h4").text())
                    .as("%s 목차 링크 %s의 글자와 소제목이 같다", path, href)
                    .isEqualTo(link.text());
            assertThat(card.getElementById(target.id()))
                    .as("%s 소제목 %s는 같은 카드 안", path, href)
                    .isNotNull();
        }

        assertThat(body.select("section.detail-section > h4").eachText())
                .as("%s 소제목은 1. 어떤 프로젝트인가요부터 번호순", path)
                .containsExactlyElementsOf(RICH_HEADINGS);

        Elements steps = body.select("li.detail-flow__step");
        assertThat(steps).as("%s 흐름 단계 상자 수 = 응답의 단계 수", path).hasSize(FLOW_STEPS.size());
        assertThat(steps.select(".detail-flow__name").eachText())
                .as("%s 흐름 단계 이름 순서", path)
                .containsExactlyElementsOf(FLOW_STEPS);
        assertThat(section(card, 2).select("li.detail-flow__step"))
                .as("%s 흐름은 응답에서 흐름을 단 소제목(2. %s) 안에 있다", path, MIDDLE_WITH_FLOW)
                .hasSize(FLOW_STEPS.size());
    }

    /** 카드의 n번째 소제목 ({@code id = owner--name:n}). */
    private static Element section(Element card, int number) {
        Element section = card.getElementById(card.id() + ":" + number);
        assertThat(section).as("카드 %s에 소제목 %d이 있다", card.id(), number).isNotNull();
        return section;
    }

    // ── 4. 이전 줄글 ────────────────────────────────────────────

    @Test
    @DisplayName("이전 줄글: detail만 있는 행(detail_doc 없음)은 W10에서 줄글 한 문단이고 목차·소제목이 없다")
    void oldProseRowShowsOneParagraph() throws Exception {
        long runId = data.successfulSnapshot(D2, DailyRunStatus.SENT, TrendingFixtures.normal())
                .runId();
        data.introduction(runId, repo(1), 1, IntroVolume.FULL, i -> {
            i.top10(true);
            i.finalVolume(IntroVolume.FULL);
            i.analysisStatus(AnalysisStatus.DONE);
            i.hook("이전 형식 hook");
            i.oneLiner("이전 형식 한 줄 소개");
            i.detail(OLD_DETAIL);
            i.analyzedAt(clock.instant());
        });

        String path = "/repos/" + repo(1);
        Element body = detailBody(card(page(path), 1));

        assertThat(body.children())
                .as("%s 자세한 분석은 줄글 한 문단", path)
                .singleElement()
                .satisfies(p -> {
                    assertThat(p.tagName()).isEqualTo("p");
                    assertThat(p.text()).isEqualTo(OLD_DETAIL);
                });
        assertThat(body.select("nav.detail-toc")).as("%s 목차가 없다", path).isEmpty();
        assertThat(body.select("section.detail-section")).as("%s 소제목이 없다", path).isEmpty();
    }

    // ── 5. F-038 다시 분석 ───────────────────────────────────────

    @Test
    @DisplayName("F-038: 줄글 행을 관리 페이지에서 다시 분석하면 W10에 새 형식이 보이고, DB의 detail 줄글은 그대로다")
    void reanalyzingProseRowShowsNewFormat() throws Exception {
        publishedNewFormatDay();
        int target = 3;
        String rowFilter = " where run_id = (select id from daily_run where run_date = ?)"
                + " and repo_id = (select id from repository where full_name = ?)";
        jdbc.update("update introduction set detail_doc = null, detail = ?" + rowFilter, OLD_DETAIL, D2, repo(target));
        String targetPage = "/repos/" + repo(target);
        Element before = detailBody(card(page(targetPage), target));
        assertThat(before.select("nav.detail-toc")).as("다시 분석 전: 줄글 행에는 목차가 없다").isEmpty();
        assertThat(before.text()).as("다시 분석 전: 줄글이 보인다").isEqualTo(OLD_DETAIL);
        llm.reset();
        llm.defaultBehavior(Behavior.success(RICH_RESPONSE));

        String location = reanalyze(D2, target);

        assertThat(location).as("다시 분석 결과 안내").contains("notice=REANALYZED");
        Element after = detailBody(card(page(targetPage), target));
        assertThat(after.select("nav.detail-toc")).as("다시 분석 뒤: 목차가 있다").hasSize(1);
        assertThat(after.select("section.detail-section > h4").eachText())
                .as("다시 분석 뒤: 소제목이 1. 어떤 프로젝트인가요부터 번호순")
                .first()
                .isEqualTo("1. " + FIRST_HEADING);
        assertThat(after.text()).as("다시 분석 뒤: 화면에 이전 줄글이 없다").doesNotContain(OLD_DETAIL);
        assertThat(jdbc.queryForObject("select detail from introduction" + rowFilter, String.class, D2, repo(target)))
                .as("DB의 이전 줄글 detail은 그대로")
                .isEqualTo(OLD_DETAIL);
        assertThat(jdbc.queryForObject(
                        "select detail_doc from introduction" + rowFilter, String.class, D2, repo(target)))
                .as("DB의 detail_doc은 새 형식으로 채워진다")
                .isNotNull();
    }

    // ── 6. 메일은 바뀌지 않음 (DEC-2) ──────────────────────────────

    @Test
    @DisplayName("DEC-2: 같은 날 정기 메일 HTML·텍스트에 자세한 분석의 소제목 문구와 문단 글이 없다")
    void dailyMailHasNoDetail() throws Exception {
        OutgoingMail mail = publishedNewFormatDay();
        assertThat(detailBody(card(page(RICH_PAGE), RICH)).text())
                .as("대조군: 그날 분석은 W10에 자세한 분석이 보인다")
                .contains(FIRST_HEADING, OVERVIEW_TEXT);

        List<String> forbidden = List.of(
                FIRST_HEADING,
                MIDDLE_WITH_FLOW,
                MIDDLE_PLAIN,
                RECENT_HEADING,
                NOTES_HEADING,
                OVERVIEW_TEXT,
                MIDDLE_TEXT,
                RECENT_TEXT,
                NOTES_TEXT,
                CODE);
        assertThat(mail.html()).as("대조군: 메일 HTML에 hook은 있다").contains("새 형식 hook");
        for (String text : forbidden) {
            assertThat(mail.html()).as("정기 메일 HTML에 자세한 분석 글 \"%s\"이 없다", text).doesNotContain(text);
            assertThat(mail.text()).as("정기 메일 텍스트에 자세한 분석 글 \"%s\"이 없다", text).doesNotContain(text);
        }
    }
}
