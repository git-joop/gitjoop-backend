package com.gitjoop.acceptance.home;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.gitjoop.acceptance.design.DesignAcceptanceSupport;
import com.gitjoop.acceptance.support.MailLinks;
import com.gitjoop.acceptance.support.TrendingFixtures;
import com.gitjoop.batch.collect.TrendingItem;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * TE-014 기준 9: 첫 화면(W1)의 구역 순서·메일 모양 틀의 표정·두 구독 폼·머리 링크 (F-029, DEC-32, DEC-33, 04-ui-design.md §7.0·§7.2·§8.3).
 *
 * <p>소개 문구·1~3위 hook 순서·전체 보기 링크 모양·공개된 날이 없을 때 미리보기 문구가 없다는 확인은 {@code acceptance/web/HomeAcceptanceTest}
 * (FE-011)에 있고, 여기서는 겹치지 않는 확인(구역 순서 전체, 표정, 두 폼 신청, 링크가 가는 화면)만 한다. 공개된 날은 실제 하루 배치로 만든다.
 */
class HomeDesignAcceptanceTest extends DesignAcceptanceSupport {

    private static final LocalDate DAY1 = LocalDate.of(2026, 11, 25);
    private static final LocalDate DAY2 = LocalDate.of(2026, 11, 26);

    /** 04 §7.2 ①~⑤ 구역 제목(①은 h1, 나머지 h2) 순서. ③은 공개된 날이 있을 때만. */
    private static final String HERO = "매일 아침 8시, GitHub 탑10을 깃줍이 주워 드려요";

    private static final String STEPS = "이렇게 받아요";
    private static final String PREVIEW = "최근 메일 미리보기";
    private static final String FAQ = "자주 묻는 질문";
    private static final String CTA = "내일 아침 8시에 만나요";

    @Test
    void 기준9_공개된_날이_있으면_첫_화면은_04_7_2_순서다() throws Exception {
        publishTwoDays();

        Page page = open("/");

        assertThat(page.status()).isEqualTo(200);
        Element main = page.doc().selectFirst("main");
        assertThat(main).isNotNull();
        assertThat(main.select("h1, h2"))
                .as("[기준9] 구역 제목 순서 ①~⑤")
                .extracting(Element::text)
                .satisfiesExactly(
                        t -> assertThat(t).isEqualTo(HERO),
                        t -> assertThat(t).isEqualTo(STEPS),
                        t -> assertThat(t).isEqualTo(PREVIEW + " 11월 26일 (목)"),
                        t -> assertThat(t).isEqualTo(FAQ),
                        t -> assertThat(t).isEqualTo(CTA));
        assertThat(main.text())
                .as("[기준9] ① 첫머리 안 순서: 제목 → 보조 문장 → 안내 → 폼, ⑤ 제목 → 보조 문장 → 폼")
                .containsSubsequence(
                        HERO,
                        "무슨 레포인지, 왜 지금 주목받는지 쉬운 한국어로 풀어 보내 드려요.",
                        "구독하면 가장 최근 메일을 바로 보내 드려요.",
                        "무료로 구독하기",
                        STEPS,
                        PREVIEW,
                        FAQ,
                        CTA,
                        "구독을 마치면 가장 최근 메일이 담긴 환영 메일을 바로 보내 드려요.",
                        "무료로 구독하기");
        Elements forms = main.select("form");
        assertThat(forms).as("[기준9] 폼은 ①과 ⑤ 두 개").hasSize(2);
        assertThat(forms.get(0).closest("section.hero"))
                .as("[기준9] 첫 폼은 ① 첫머리 안")
                .isNotNull();
        assertThat(forms.get(1).closest("section.home-cta"))
                .as("[기준9] 둘째 폼은 ⑤ 맨 아래 구역 안")
                .isNotNull();
    }

    @Test
    void 기준9_공개된_날이_없으면_미리보기_구역_없이_나머지_순서는_같다() throws Exception {
        Page page = open("/");

        Element main = page.doc().selectFirst("main");
        assertThat(main).isNotNull();
        assertThat(main.select("#latest-mail")).as("[기준9] ③ 미리보기 구역 없음").isEmpty();
        assertThat(main.select("h1, h2"))
                .as("[기준9] 구역 제목 순서 ①②④⑤")
                .extracting(Element::text)
                .containsExactly(HERO, STEPS, FAQ, CTA);
    }

    @Test
    void 기준9_메일_모양_틀은_가장_최근_공개된_날의_1_3위를_순위순으로_보이고_표정은_메일과_같은_규칙이다() throws Exception {
        List<TrendingItem> day2 = publishTwoDays();

        Page page = open("/");

        Element preview = page.doc().selectFirst("#latest-mail");
        assertThat(preview).as("[기준9] ③ 미리보기 구역").isNotNull();
        Element head = preview.selectFirst(".mail-frame__head");
        assertThat(head).as("[기준9] 메일 모양 틀 머리").isNotNull();
        assertThat(head.select("img"))
                .as("[기준9] 머리: 로고 + 졸린 얼굴")
                .extracting(e -> e.attr("src") + " " + e.attr("alt"))
                .containsExactly("/brand/svg/logo-horizontal.svg 깃줍", "/brand/svg/mole-04-sleepy.svg 좋은 아침이에요");
        Elements items = preview.select("li");
        assertThat(items).as("[기준9] 항목 3개").hasSize(3);
        String[][] expected = {
            {"1", "mole-09-cheering.svg", "오늘의 1위"},
            {"2", "mole-03-surprised.svg", "처음 들어온 레포"},
            {"3", "mole-03-surprised.svg", "처음 들어온 레포"},
        };
        for (int i = 0; i < 3; i++) {
            Element item = items.get(i);
            String repo = day2.get(i).fullName();
            Element face = item.selectFirst("img");
            assertThat(face).as("[기준9] %s위 표정", expected[i][0]).isNotNull();
            assertThat(face.attr("src"))
                    .as("[기준9] %s위 %s 표정 그림", expected[i][0], repo)
                    .isEqualTo("/brand/svg/" + expected[i][1]);
            assertThat(face.attr("alt"))
                    .as("[기준9] %s위 %s 표정 대체 글", expected[i][0], repo)
                    .isEqualTo(expected[i][2]);
            assertThat(item.select(".rank-chip__num").text())
                    .as("[기준9] %d번째 항목 순위", i + 1)
                    .isEqualTo(expected[i][0]);
            Element title = item.selectFirst("a[href]");
            assertThat(title).isNotNull();
            assertThat(title.text()).as("[기준9] %s위 제목 = hook", expected[i][0]).isEqualTo(hookOf(repo));
            assertThat(title.attr("href"))
                    .as("[기준9] %s위 제목은 그날 W9로", expected[i][0])
                    .startsWith(MailLinks.BASE_URL + "/archive/" + DAY2);
        }
    }

    @Test
    void 기준9_전체_보기_링크는_그날_W9_화면으로_간다() throws Exception {
        List<TrendingItem> day2 = publishTwoDays();

        Page page = open("/");

        Element more = page.doc().selectFirst("#latest-mail a:containsOwn(메일 전체 보기)");
        assertThat(more).as("[기준9] 전체 보기 링크").isNotNull();
        String href = more.attr("href");
        assertThat(href).isEqualTo(MailLinks.BASE_URL + "/archive/" + DAY2);
        Page w9 = open(href.substring(MailLinks.BASE_URL.length()));
        assertThat(w9.status()).as("[기준9] 링크가 가는 화면").isEqualTo(200);
        assertThat(w9.view()).isEqualTo("pages/archive-detail");
        assertThat(w9.doc().select("main").text())
                .contains(hookOf(day2.getFirst().fullName()));
    }

    @Test
    void 기준9_위_아래_두_폼으로_각각_신청하면_W3로_간다() throws Exception {
        Page home = open("/");
        Elements forms = home.doc().select("main form");
        assertThat(forms).as("[기준9] 폼 두 개").hasSize(2);
        String[] emails = {"top-form@example.com", "bottom-form@example.com"};

        for (int i = 0; i < 2; i++) {
            Element form = forms.get(i);
            String which = i == 0 ? "위(① 첫머리)" : "아래(⑤ 맨 아래)";
            assertThat(form.attr("method")).as("[기준9] %s 폼 method", which).isEqualToIgnoringCase("post");
            MockHttpServletRequestBuilder request = post(form.attr("action"));
            Element email = form.selectFirst("input[type=email]");
            Element consent = form.selectFirst("input[type=checkbox]");
            assertThat(email).as("[기준9] %s 폼 이메일 칸", which).isNotNull();
            assertThat(consent).as("[기준9] %s 폼 동의 칸", which).isNotNull();
            request.param(email.attr("name"), emails[i]).param(consent.attr("name"), consent.attr("value"));

            var result = mvc.perform(request).andReturn();

            assertThat(result.getResponse().getStatus())
                    .as("[기준9] %s 폼 신청 응답", which)
                    .isEqualTo(303);
            String location = result.getResponse().getRedirectedUrl();
            assertThat(location).as("[기준9] %s 폼 신청 뒤 W3로", which).isEqualTo("/subscribe/sent");
            Page w3 = open(location);
            assertThat(w3.view()).as("[기준9] %s 폼 → W3 화면", which).isEqualTo("pages/subscribe-sent");
            assertThat(mailSender.sentTo(emails[i]))
                    .as("[기준9] %s 폼 신청 → 인증 메일", which)
                    .hasSize(1);
        }
    }

    @Test
    void 기준9_머리에_아카이브_링크가_있다() throws Exception {
        Page page = open("/");

        Element header = page.doc().selectFirst("header.site-header");
        assertThat(header).as("[기준9] 머리").isNotNull();
        assertThat(header.select("a[href=/archive]")).as("[기준9] 머리의 아카이브 링크").isNotEmpty();
        Page archive = open("/archive");
        assertThat(archive.status()).isEqualTo(200);
    }

    // ── 도우미 ──────────────────────────────────────────────────

    /**
     * 첫날과 둘째 날(3위만 직전 수집에 없던 새 레포)을 실제 하루 배치로 공개한다. 둘째 날 목록을 돌려준다. 첫날 탑10은 둘째 날과 겹치지
     * 않는 레포이고 둘째 날 레포는 첫날 11위 아래에 있어, 둘째 날 탑10은 직전 순위가 있어도 모두 처음 들어온 레포(전체 소개)다(BE-079).
     */
    private List<TrendingItem> publishTwoDays() {
        data.activeSubscriber(SUBSCRIBER);
        runDay(DAY1, dayBelowTop10());
        List<TrendingItem> day2 = dayWithNewRepos(3);
        runDay(DAY2, day2);
        return day2;
    }

    /** 1~10위는 {@code earlier{n}/repo{n}}, 11~25위는 기본 목록의 1~15위 레포({@code owner{n}/repo{n}})인 목록. */
    private static List<TrendingItem> dayBelowTop10() {
        List<TrendingItem> items = new ArrayList<>(TrendingFixtures.items(10, "earlier"));
        for (int rank = 11; rank <= TrendingFixtures.NORMAL_SIZE; rank++) {
            items.add(
                    TrendingFixtures.item(rank, TrendingFixtures.item(rank - 10).fullName()));
        }
        return List.copyOf(items);
    }
}
