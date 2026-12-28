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
 * TE-014 기준 9: 첫 화면(W1)의 구역 순서·주운 레포의 줍더지·두 구독 폼·머리 링크 (F-029, DEC-32, DEC-33, 04-ui-design.md §7.0·§7.2·§8.3).
 *
 * <p>소개 문구·판의 1~3위 hook 순서와 링크·공개된 날이 없을 때 주운 레포 문구가 없다는 확인은 {@code acceptance/web/HomeAcceptanceTest}
 * (FE-011)에 있고, 여기서는 겹치지 않는 확인(구역 순서 전체, 표정, 두 폼 신청, 링크가 가는 화면)만 한다. 공개된 날은 실제 하루 배치로 만든다.
 */
class HomeDesignAcceptanceTest extends DesignAcceptanceSupport {

    private static final LocalDate DAY1 = LocalDate.of(2026, 11, 25);
    private static final LocalDate DAY2 = LocalDate.of(2026, 11, 26);

    /** 04 §7.2 ①~⑤ 구역 제목(①은 h1, 나머지 h2) 순서. 판·②·③은 공개된 날이 있을 때만. */
    private static final String HERO = "매일 아침 8시, GitHub 탑10을 깃줍이 주워 드려요";

    private static final String BOARD = "오늘 주운 저장소";
    private static final String MORE = "이런 저장소도 주웠어요";
    private static final String STORY = "메일에서는 이렇게 전달해요";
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
                .containsExactly(HERO, BOARD, MORE, STORY, FAQ, CTA);
        assertThat(main.select(".home-board__date").text()).as("[기준9] ① 판 날짜").isEqualTo("11월 26일 (목)");
        assertThat(main.text())
                .as("[기준9] ① 첫머리 안 순서: 제목 → 설명·안내 → 폼 → 판, ⑤ 제목 → 폼")
                .containsSubsequence(
                        HERO,
                        "탑10에 새로 올라온 저장소가 뭘 하는 건지, 왜 뜨는지 한국어로 풀어 드려요.",
                        "구독하면 가장 최근 메일부터 바로 보내 드려요.",
                        "무료로 구독하기",
                        BOARD,
                        MORE,
                        STORY,
                        FAQ,
                        CTA,
                        "무료로 구독하기");
        assertThat(main.text())
                .as("[기준9] 환영 메일 안내 문장은 첫머리에만 있다")
                .doesNotContain("구독을 마치면 가장 최근 메일이 담긴 환영 메일을 바로 보내 드려요.");
        Elements forms = main.select("form");
        assertThat(forms).as("[기준9] 폼은 ①과 ⑤ 두 개").hasSize(2);
        assertThat(forms.get(0).closest("section.home-hero"))
                .as("[기준9] 첫 폼은 ① 첫머리 안")
                .isNotNull();
        assertThat(forms.get(1).closest("section.home-close"))
                .as("[기준9] 둘째 폼은 ⑤ 맨 아래 구역 안")
                .isNotNull();
    }

    @Test
    void 기준9_공개된_날이_없으면_판과_주운_레포_구역_없이_나머지_순서는_같다() throws Exception {
        Page page = open("/");

        Element main = page.doc().selectFirst("main");
        assertThat(main).isNotNull();
        assertThat(main.select(".home-board, .home-more, .home-story"))
                .as("[기준9] 판·②·③ 없음")
                .isEmpty();
        assertThat(main.select("h1, h2"))
                .as("[기준9] 구역 제목 순서 ①④⑤")
                .extracting(Element::text)
                .containsExactly(HERO, FAQ, CTA);
    }

    @Test
    void 기준9_주운_레포는_가장_최근_공개된_날의_1_10위를_순위순으로_보이고_1위만_대체_글이_있다() throws Exception {
        List<TrendingItem> day2 = publishTwoDays();

        Page page = open("/");

        assertThat(page.doc().select(".home-board li")).as("[기준9] ① 판 항목").hasSize(3);
        Elements items = page.doc().select(".home-board li, .home-more li");
        assertThat(items).as("[기준9] 판 3개 + ② 7개").hasSize(10);
        for (int i = 0; i < 10; i++) {
            Element item = items.get(i);
            String repo = day2.get(i).fullName();
            String rank = String.valueOf(i + 1);
            assertThat(item.select("img"))
                    .as("[기준9] %s위 %s 줍더지(1위만 응원과 대체 글)", rank, repo)
                    .hasSize(1)
                    .allSatisfy(img -> {
                        assertThat(img.attr("src")).startsWith("/brand/svg/mole-");
                        assertThat(img.attr("alt")).isEqualTo(rank.equals("1") ? "오늘의 1위" : "");
                    });
            assertThat(item.select(".seat__rank").text())
                    .as("[기준9] %d번째 항목 순위", i + 1)
                    .isEqualTo(rank + "위");
            Element title = item.selectFirst("h3 a[href]");
            assertThat(title).isNotNull();
            assertThat(title.text()).as("[기준9] %s위 제목 = hook", rank).isEqualTo(hookOf(repo));
            assertThat(title.attr("href"))
                    .as("[기준9] %s위 제목은 그날 W9의 그 레포 자리로", rank)
                    .isEqualTo(MailLinks.BASE_URL + "/archive/" + DAY2 + "#" + repo.replace("/", "--"));
        }
        assertThat(items.getFirst().select("img").attr("src"))
                .as("[기준9] 1위 응원")
                .isEqualTo("/brand/svg/mole-09-cheering.svg");
    }

    @Test
    void 기준9_제목_링크는_그날_W9_화면으로_지난_날짜_보기는_날짜별_소개로_간다() throws Exception {
        List<TrendingItem> day2 = publishTwoDays();

        Page page = open("/");

        Element title = page.doc().selectFirst(".home-board li h3 a");
        assertThat(title).as("[기준9] 1위 제목 링크").isNotNull();
        String href = title.attr("href");
        assertThat(href).startsWith(MailLinks.BASE_URL + "/archive/" + DAY2 + "#");
        Page w9 = open(href.substring(MailLinks.BASE_URL.length(), href.indexOf('#')));
        assertThat(w9.status()).as("[기준9] 링크가 가는 화면").isEqualTo(200);
        assertThat(w9.view()).isEqualTo("pages/archive-detail");
        assertThat(w9.doc().getElementById(href.substring(href.indexOf('#') + 1)))
                .as("[기준9] W9의 그 레포 자리")
                .isNotNull();
        assertThat(w9.doc().select("main").text())
                .contains(hookOf(day2.getFirst().fullName()));

        Element dates = page.doc().selectFirst(".home-more a:containsOwn(지난 날짜 보기)");
        assertThat(dates).as("[기준9] 지난 날짜 보기 링크").isNotNull();
        assertThat(dates.attr("href")).isEqualTo("/archive/dates");
        assertThat(open("/archive/dates").status()).isEqualTo(200);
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
