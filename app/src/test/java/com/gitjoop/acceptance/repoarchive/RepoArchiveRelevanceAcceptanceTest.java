package com.gitjoop.acceptance.repoarchive;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.acceptance.support.FakeRepoInfoClient;
import com.gitjoop.batch.describe.DescribeJob;
import com.gitjoop.core.describe.DescriptionCategory;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import org.jsoup.Connection;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.FormElement;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

/**
 * 레포 아카이브 W13의 소개 글 본문 검색과 관련도순 인수 테스트 (TE-042, F-046, F-047, DEC-61): 앞선 소개와 README는 찾지 않음,
 * 관련도 단계와 여러 단어, 고른 정렬, JS 없는 폼과 링크, 거르기·쪽 이동과 함께 쓰기.
 *
 * <p>본문의 말로 찾은 줄의 모양, 레포 상세에 없는 쉬운 설명 둘째 문단, 저장 형식의 칸 이름, 정렬 선택지 전체는
 * {@link RepoArchiveSearchAcceptanceTest}가 본다.
 */
class RepoArchiveRelevanceAcceptanceTest extends RepoArchiveAcceptanceSupport {

    private static final LocalDate DAY_1 = LocalDate.of(2026, 11, 1);

    /** 레포 이름에도 넣을 수 있는 검색어. */
    private static final String WORD = "lantern";

    private static final String BY_RELEVANCE = "관련도순";
    private static final String BY_RECENT = "최근 소개순";

    // ── 데이터 ─────────────────────────────────────────────────────

    /** {@code DAY_1}부터 {@code n}번째 날. */
    private static LocalDate day(int n) {
        return DAY_1.plusDays(n - 1);
    }

    /** 그날 소개의 쉬운 설명(한 문단)과 자세한 분석(문단 하나)을 바꾼다. */
    private void body(String fullName, LocalDate date, String easy, String detail) {
        int updated = jdbc.update(
                "update introduction set easy_explanation = ?, detail_doc = ? where repo_id = ?"
                        + " and run_id = (select id from daily_run where run_date = ?)",
                easy,
                "{\"version\":2,\"sections\":[{\"title\":\"쓰임새\",\"blocks\":[{\"type\":\"paragraph\",\"text\":\""
                        + detail + "\"}]}]}",
                repoId(fullName),
                date);
        assertThat(updated).as("%s %s 소개", fullName, date).isEqualTo(1);
    }

    private void info(String fullName, String language, int stars, String... topics) {
        repoInfo.givenRepo(
                fullName,
                FakeRepoInfoClient.Response.of(fullName)
                        .withLanguage(language)
                        .withStars(stars)
                        .withTopics(List.of(topics)));
    }

    /** {@code last}날 아침에 레포 정보를 받고 레포 설명을 쓴다. */
    private void describeAll(LocalDate last, int repoCount) {
        clock.set(last, LocalTime.of(8, 30));
        assertThat(describeJob(DAY_1).run()).contains(new DescribeJob.Summary(repoCount, 0, 0, 0, 0));
    }

    /**
     * {@link #WORD}가 이름, 토픽, 주요 기능, 본문에 하나씩 든 레포와 본문에 든 레포 하나 더, 어디에도 없는 레포. 이름에 든 레포가 가장
     * 먼저 소개됐고, 관련도·최근 소개·별·이름 순서가 모두 다르다.
     */
    private void oneRepoPerLevel() {
        publishDay(day(1), "mid/lantern");
        publishDay(day(2), "zoo/topic");
        publishDay(day(3), "ant/feature");
        publishDay(day(4), "bee/body-old");
        publishDay(day(5), "yak/body-new");
        publishDay(day(6), "owl/none");
        body("bee/body-old", day(4), "쉬운 글", "어두운 길의 lantern 같아요");
        body("yak/body-new", day(5), "lantern처럼 비춰 줘요", "자세한 글");
        info("mid/lantern", "Go", 2_000);
        info("zoo/topic", "Go", 4_000, "shell", WORD);
        info("ant/feature", "Go", 1_000);
        info("bee/body-old", "Go", 5_000);
        info("yak/body-new", "Go", 3_000);
        info("owl/none", "Go", 6_000);
        for (String name : List.of("mid/lantern", "zoo/topic", "bee/body-old", "yak/body-new", "owl/none")) {
            givenDescription(name, Description.of("도구", DescriptionCategory.OTHER));
        }
        givenDescription(
                "ant/feature",
                Description.of("도구", DescriptionCategory.OTHER).withFeatures(List.of("lantern 켜기", "끄기", "예약")));
        describeAll(day(6), 6);
    }

    /**
     * {@link #WORD}가 든 레포 18개와 없는 레포 1개. 이름에 든 {@code list/lantern}이 가장 먼저 소개됐고, 본문에만 든
     * {@code list/b01}~{@code list/b16}이 하루에 하나씩, 본문에만 든 {@code pic/media}가 그다음이다. {@code pic/media}만 사진·미디어이고
     * 나머지는 문서·글, {@code list/b01}과 {@code pic/media}만 Python이고 나머지는 Go다.
     */
    private void twoPages() {
        List<String> names = new ArrayList<>(List.of("list/lantern"));
        names.addAll(bodies(1, 16));
        names.addAll(List.of("pic/media", "list/none"));
        for (int i = 0; i < names.size(); i++) {
            String name = names.get(i);
            LocalDate date = day(i + 1);
            publishDay(date, name);
            if (name.startsWith("list/b") || name.equals("pic/media")) {
                body(name, date, "쉬운 글", "어두운 길의 lantern 같아요");
            }
            info(name, List.of("list/b01", "pic/media").contains(name) ? "Python" : "Go", 1_000);
            givenDescription(
                    name,
                    Description.of(
                            "도구", name.equals("pic/media") ? DescriptionCategory.MEDIA : DescriptionCategory.DOCS));
        }
        describeAll(day(names.size()), names.size());
    }

    /** {@code list/b{from}}부터 {@code list/b{to}}까지. {@code from}이 더 크면 거꾸로(최근 소개순). */
    private static List<String> bodies(int from, int to) {
        List<String> names = new ArrayList<>();
        int step = from <= to ? 1 : -1;
        for (int i = from; i != to + step; i += step) {
            names.add(String.format("list/b%02d", i));
        }
        return names;
    }

    private static List<String> join(List<String> first, List<String> second) {
        List<String> all = new ArrayList<>(first);
        all.addAll(second);
        return all;
    }

    // ── 화면 ───────────────────────────────────────────────────────

    private static String selectedSort(Page page) {
        return page.doc().select("select[name=sort] option[selected]").text();
    }

    private static void assertRows(Page page, String sort, List<String> rows) {
        assertThat(page.status()).isEqualTo(200);
        assertThat(page.rowNames()).isEqualTo(rows);
        assertThat(selectedSort(page)).as("골라져 있는 정렬").isEqualTo(sort);
    }

    /** 폼에 지금 든 값을 모두 그대로 보낸다 (JS 없는 브라우저). */
    private Page submit(FormElement form) throws Exception {
        assertThat(form.attr("method")).isEqualTo("get");
        MockHttpServletRequestBuilder request = MockMvcRequestBuilders.get(form.attr("action"));
        for (Connection.KeyVal field : form.formData()) {
            request.param(field.key(), field.value());
        }
        return Page.of(mvc.perform(request).andReturn());
    }

    private static FormElement form(Page page) {
        return page.doc().expectForm("form.archive-search");
    }

    /** 이 화면의 폼에 검색어만 넣어 보낸다. */
    private Page submitQuery(Page page, String query) throws Exception {
        FormElement form = form(page);
        form.expectFirst("input[name=q]").val(query);
        return submit(form);
    }

    /** 이 화면의 폼에서 정렬만 바꿔 보낸다. */
    private Page submitSort(Page page, String label) throws Exception {
        FormElement form = form(page);
        form.select("select[name=sort] option").removeAttr("selected");
        form.expectFirst("select[name=sort] option:containsOwn(" + label + ")").attr("selected", "");
        return submit(form);
    }

    private Page follow(Page page, String linkSelector) throws Exception {
        Element link = page.doc().selectFirst(linkSelector);
        assertThat(link).as(linkSelector).isNotNull();
        return open(link.attr("href"));
    }

    private Page nextPage(Page page) throws Exception {
        return follow(page, "nav.pager a[aria-label=다음 페이지]");
    }

    // ── 찾지 않는 곳 ───────────────────────────────────────────────

    @Test
    void F047_앞선_소개의_본문과_README에만_있는_말로는_찾지_않는다() throws Exception {
        publishDay(day(1), "two/times");
        long lastRun = publishDay(day(5), "two/times").runId();
        body("two/times", day(1), "앞선쉬운말", "앞선분석말");
        body("two/times", day(5), "지금쉬운말", "지금분석말");
        changeReadme(lastRun, "two/times", "# two/times\n\n리드미말\n");

        for (String word : List.of("지금쉬운말", "지금분석말")) {
            assertThat(open("/archive?q=" + word).rowNames()).as(word).containsExactly("two/times");
        }
        assertThat(open("/repos/two/times?date=" + day(1)).mainText())
                .as("앞선 소개는 저장돼 있다")
                .contains("앞선쉬운말", "앞선분석말");
        assertThat(jdbc.queryForObject(
                        "select count(*) from repo_detail_snapshot where readme like '%리드미말%'", Integer.class))
                .as("README는 저장돼 있다")
                .isEqualTo(1);
        for (String word : List.of("앞선쉬운말", "앞선분석말", "리드미말")) {
            assertThat(open("/archive?q=" + word).rowNames()).as(word).isEmpty();
        }
    }

    // ── 관련도순 ──────────────────────────────────────────────────

    @Test
    void F047_관련도순은_이름_토픽_주요_기능_본문_순서이고_같은_단계는_최근_소개순이다() throws Exception {
        oneRepoPerLevel();

        assertRows(
                open("/archive?q=" + WORD),
                BY_RELEVANCE,
                List.of("mid/lantern", "zoo/topic", "ant/feature", "yak/body-new", "bee/body-old"));
    }

    @Test
    void F046_검색어가_있어도_고른_정렬이_있으면_그_순서로_나온다() throws Exception {
        oneRepoPerLevel();

        assertRows(
                open("/archive"),
                BY_RECENT,
                List.of("owl/none", "yak/body-new", "bee/body-old", "ant/feature", "zoo/topic", "mid/lantern"));
        Page found = open("/archive?q=" + WORD);
        assertRows(
                submitSort(found, BY_RECENT),
                BY_RECENT,
                List.of("yak/body-new", "bee/body-old", "ant/feature", "zoo/topic", "mid/lantern"));
        assertRows(
                submitSort(found, "별 많은 순"),
                "별 많은 순",
                List.of("bee/body-old", "zoo/topic", "yak/body-new", "mid/lantern", "ant/feature"));
        assertRows(
                submitSort(found, "이름순"),
                "이름순",
                List.of("ant/feature", "bee/body-old", "mid/lantern", "yak/body-new", "zoo/topic"));
    }

    @Test
    void F047_한_단어가_본문에만_있으면_이름에_다른_단어가_있어도_한_문장_설명에_모두_든_레포보다_아래다() throws Exception {
        publishDay(day(1), "ant/summary");
        publishDay(day(2), "mid/lantern");
        jdbc.update(
                "update introduction set one_liner = ? where repo_id = ?", "오프라인 lantern 도구", repoId("ant/summary"));
        body("mid/lantern", day(2), "오프라인에서도 돼요", "자세한 글");

        assertThat(open("/archive?q=" + WORD).rowNames())
                .as("한 단어면 이름에 든 레포가 위")
                .containsExactly("mid/lantern", "ant/summary");
        assertRows(open("/archive?q=lantern 오프라인"), BY_RELEVANCE, List.of("ant/summary", "mid/lantern"));
        assertRows(open("/archive?q=오프라인 lantern"), BY_RELEVANCE, List.of("ant/summary", "mid/lantern"));
    }

    // ── JS 없는 폼과 링크 ─────────────────────────────────────────

    @Test
    void DEC38_폼에_검색어만_넣어_보내면_관련도순이고_고른_최근_소개순은_분류와_페이지_링크에_남는다() throws Exception {
        twoPages();
        Page start = open("/archive");
        assertThat(selectedSort(start)).isEqualTo(BY_RECENT);

        Page found = submitQuery(start, WORD);
        assertRows(found, BY_RELEVANCE, join(List.of("list/lantern", "pic/media"), bodies(16, 4)));

        Page recent = submitSort(found, BY_RECENT);
        assertRows(recent, BY_RECENT, join(List.of("pic/media"), bodies(16, 3)));
        assertRows(nextPage(recent), BY_RECENT, List.of("list/b02", "list/b01", "list/lantern"));

        Page docs = follow(recent, "nav.chips a.chip:contains(문서·글)");
        assertRows(docs, BY_RECENT, bodies(16, 2));
        assertRows(nextPage(docs), BY_RECENT, List.of("list/b01", "list/lantern"));
    }

    // ── 함께 쓰기 ──────────────────────────────────────────────────

    @Test
    void F047_본문에만_있는_말과_분류_언어_거르기를_함께_쓰고_관련도순이_2쪽까지_이어진다() throws Exception {
        twoPages();

        Page first = open("/archive?q=" + WORD);
        assertRows(first, BY_RELEVANCE, join(List.of("list/lantern", "pic/media"), bodies(16, 4)));
        assertRows(nextPage(first), BY_RELEVANCE, bodies(3, 1));

        Page docs = open("/archive?q=lantern&cat=docs");
        assertRows(docs, BY_RELEVANCE, join(List.of("list/lantern"), bodies(16, 3)));
        assertRows(nextPage(docs), BY_RELEVANCE, bodies(2, 1));

        assertRows(open("/archive?q=lantern&cat=media"), BY_RELEVANCE, List.of("pic/media"));
        assertRows(open("/archive?q=lantern&lang=Python"), BY_RELEVANCE, List.of("pic/media", "list/b01"));
        Page both = open("/archive?q=lantern&cat=docs&lang=Python");
        assertRows(both, BY_RELEVANCE, List.of("list/b01"));
        assertThat(both.row("list/b01").select(".repo-row__hit-label").text())
                .as("본문에서 걸렸다")
                .isEqualTo("소개 글");
    }
}
