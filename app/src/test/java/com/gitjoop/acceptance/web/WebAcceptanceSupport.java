package com.gitjoop.acceptance.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.gitjoop.acceptance.support.AcceptanceTest;
import com.gitjoop.acceptance.support.MailLinks;
import com.gitjoop.acceptance.support.MvcHelpers;
import com.gitjoop.acceptance.support.TestData.SnapshotRef;
import com.gitjoop.acceptance.support.TrendingFixtures;
import com.gitjoop.core.intro.AnalysisStatus;
import com.gitjoop.core.intro.IntroVolume;
import com.gitjoop.core.intro.ShortReason;
import com.gitjoop.core.run.DailyRunStatus;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jsoup.Jsoup;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * 웹 화면 인수 테스트(TE-007) 공용 도우미.
 *
 * <p>HTTP 요청은 {@code MockMvc}로 앱 전체(실제 컨트롤러·서비스·Thymeleaf 템플릿·DB)에 보내고, 렌더링된 HTML 문자열을 본다.
 * 브라우저는 쓰지 않는다(03-frontend-stack.md §3). HTML 파서는 app 테스트 의존성에 없어서 문자열·정규식으로 확인한다.
 *
 * <p>데이터는 {@link com.gitjoop.acceptance.support.TestData}로 공개된 날({@code daily_run.status = SENT})과 소개 행을
 * 만든다. 배치 단계는 부르지 않는다.
 */
abstract class WebAcceptanceSupport extends AcceptanceTest {

    /** 화면 응답: 상태 코드, 뷰 이름(없으면 null), 렌더링된 HTML. */
    record Page(int status, String view, String html) {

        static Page of(MvcResult result) throws Exception {
            return new Page(
                    result.getResponse().getStatus(),
                    MvcHelpers.viewName(result),
                    result.getResponse().getContentAsString(StandardCharsets.UTF_8));
        }

        /** 공통 꼬리(fragments/footer)의 HTML. 없으면 실패한다. */
        String footer() {
            int start = html.indexOf("<footer class=\"site-footer\"");
            assertThat(start).as("공통 꼬리말이 있다").isGreaterThanOrEqualTo(0);
            int end = html.indexOf("</footer>", start);
            assertThat(end).as("꼬리말 닫는 태그").isGreaterThan(start);
            return html.substring(start, end);
        }

        /** {@code <main>} 본문 HTML (머리·꼬리 제외). */
        String main() {
            int start = html.indexOf("<main");
            int end = html.indexOf("</main>", start);
            assertThat(start).as("<main>이 있다").isGreaterThanOrEqualTo(0);
            return html.substring(start, end);
        }

        /** {@code <main>} 본문의 보이는 글자(jsoup {@code text()}). */
        String mainText() {
            return Jsoup.parseBodyFragment(main()).text();
        }

        /** {@link #block}과 같은 범위의 보이는 글자(jsoup {@code text()}). 그 요소의 여는 태그부터 읽는다. */
        String blockText(String id, String... nextIds) {
            String block = block(id, nextIds);
            int start = indexOfId(id);
            int tag = html.lastIndexOf('<', start);
            return Jsoup.parseBodyFragment(html.substring(tag, start) + block).text();
        }

        /** {@code id="..."}를 단 요소의 시작 위치. 없으면 -1. */
        int indexOfId(String id) {
            return html.indexOf("id=\"" + id + "\"");
        }

        /** {@code id="..."}로 시작하는 요소부터 다음 같은 종류 요소 앞까지(대략 그 카드·한 줄 영역). */
        String block(String id, String... nextIds) {
            int start = indexOfId(id);
            assertThat(start).as("id=%s 요소가 있다", id).isGreaterThanOrEqualTo(0);
            int end = html.length();
            for (String next : nextIds) {
                int i = indexOfId(next);
                if (i > start && i < end) {
                    end = i;
                }
            }
            int sectionEnd = html.indexOf("</section>", start);
            if (sectionEnd > start && sectionEnd < end) {
                end = sectionEnd;
            }
            return html.substring(start, end);
        }

        /** 패턴과 맞는 모든 첫 그룹, 나온 순서대로. */
        List<String> all(Pattern pattern) {
            List<String> found = new ArrayList<>();
            Matcher m = pattern.matcher(html);
            while (m.find()) {
                found.add(m.group(1));
            }
            return found;
        }
    }

    // ── 요청 ───────────────────────────────────────────────────────

    Page open(String path) throws Exception {
        return perform(get(path));
    }

    Page perform(MockHttpServletRequestBuilder request) throws Exception {
        return Page.of(mvc.perform(request).andReturn());
    }

    Page postSubscribe(String email, boolean consent) throws Exception {
        MockHttpServletRequestBuilder request = post("/subscribe").param("email", email);
        if (consent) {
            request.param("consent", "true");
        }
        return perform(request);
    }

    /** 테스트 설정의 공개 주소로 만든 인증 주소 ({@link MailLinks}). */
    static final String VERIFY_URL_PREFIX = MailLinks.VERIFY_URL_PREFIX;

    /** 동의하고 신청한 뒤, 받은 마지막 인증 메일의 토큰 (인증 메일 실행기는 동기). */
    String subscribeAndGetToken(String email) throws Exception {
        assertThat(postSubscribe(email, true).status()).as("신청 응답").isEqualTo(303);
        List<String> texts = mailSender.sentTo(email).stream()
                .map(m -> m.mail().text())
                .filter(t -> t.contains(VERIFY_URL_PREFIX))
                .toList();
        assertThat(texts).as("인증 메일").isNotEmpty();
        Matcher m = MailLinks.VERIFY_URL.matcher(texts.getLast());
        assertThat(m.find()).as("인증 메일 본문의 인증 주소").isTrue();
        return m.group(1);
    }

    // ── 데이터: 공개된 날 ───────────────────────────────────────────

    /** 순위 n의 레포 이름 ({@link TrendingFixtures#item(int)}와 같음). */
    static String repoOf(int rank) {
        return "owner" + rank + "/repo" + rank;
    }

    /** 순위 n 레포의 W9 앵커. */
    static String anchorOf(int rank) {
        return "owner" + rank + "--repo" + rank;
    }

    /**
     * 공개된 날 하나: Trending 25개 스냅샷 + 1~10위 소개 행. {@code shortRanks}의 순위는 짧은 소개(최종 분량 SHORT),
     * 나머지는 AI 분석을 마친 전체 소개다. 소개 행은 순위와 다른 순서(10위 → 1위)로 저장해, 화면 순서가 저장 순서가 아니라
     * 순위에서 나오는지 본다.
     */
    SnapshotRef publishedDay(LocalDate date, boolean preview, int... shortRanks) {
        SnapshotRef ref = data.successfulSnapshot(date, DailyRunStatus.SENT, TrendingFixtures.normal());
        jdbc.update("update daily_run set preview = ? where id = ?", preview, ref.runId());
        for (int rank = 10; rank >= 1; rank--) {
            if (contains(shortRanks, rank)) {
                shortIntro(ref.runId(), repoOf(rank), rank);
            } else {
                fullIntro(ref.runId(), repoOf(rank), rank, date);
            }
        }
        return ref;
    }

    /** 전체 소개 행. 웹 전용 칸(쉬운 설명·근거·자세한 분석)이 모두 채워지고, 글에 날짜가 들어간다. */
    void fullIntro(long runId, String fullName, int rank, LocalDate date) {
        data.introduction(runId, fullName, rank, IntroVolume.FULL, i -> {
            i.setTop10(rank <= 10);
            i.setFinalVolume(IntroVolume.FULL);
            i.setAnalysisStatus(AnalysisStatus.DONE);
            i.setHook(fullName + " hook " + date);
            i.setOneLiner(fullName + " 한 줄 소개 " + date);
            i.setEasyExplanation(fullName + " 쉬운 설명 " + date);
            i.setReason(fullName + " 주목받는 이유 " + date);
            i.setEvidenceIds("[\"readme\",\"changelog\"]");
            i.setDetail(fullName + " 자세한 분석 " + date);
            i.setAnalyzedAt(clock.instant());
        });
    }

    /** 짧은 소개 행 (AI 실패). 글 칸은 비어 있다. */
    void shortIntro(long runId, String fullName, int rank) {
        data.introduction(runId, fullName, rank, IntroVolume.FULL, i -> {
            i.setTop10(rank <= 10);
            i.setFinalVolume(IntroVolume.SHORT);
            i.setShortReason(ShortReason.AI_FAILED);
            i.setAnalysisStatus(AnalysisStatus.FAILED);
        });
    }

    private static boolean contains(int[] values, int value) {
        for (int v : values) {
            if (v == value) {
                return true;
            }
        }
        return false;
    }
}
