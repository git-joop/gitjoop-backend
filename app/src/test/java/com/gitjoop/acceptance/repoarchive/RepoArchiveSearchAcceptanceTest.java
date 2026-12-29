package com.gitjoop.acceptance.repoarchive;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.acceptance.support.FakeRepoInfoClient;
import com.gitjoop.core.describe.DescriptionCategory;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

/**
 * 레포 아카이브 W13 검색 인수 테스트 (TE-017, F-047): 이름·한 문장 설명 밖 칸(레포 설명·토픽·소개 기록·GitHub 설명)의
 * 단어로 찾으면 그 레포가 나오고, 걸린 곳 한 줄(칸 이름 + 잘린 글)과 {@code <mark>}가 있다. 두 단어는 AND. 결과 없음 문구.
 */
class RepoArchiveSearchAcceptanceTest extends RepoArchiveAcceptanceSupport {

    private static final LocalDate SINCE = LocalDate.of(2026, 11, 20);

    /**
     * photo/keeper(주요 기능에 "사진 자동 백업"), snap/gallery(한 문장 설명에 "사진"), text/ninja(레포 설명 문단에 "마크다운"),
     * tool/box(토픽 "rustlang-cli"), fast/lane(소개 기록 한 줄에 "번개처럼"), zoo/render(GitHub 설명에 "zebra").
     * 검색어+거르기용: mix/alpha(AI·LLM, Go)·mix/beta(문서·글, Go)·mix/gamma(문서·글, Python) 모두 주요 기능에 "번역".
     */
    @BeforeEach
    void searchableRepos() throws Exception {
        publishDay(SINCE, "photo/keeper", "snap/gallery", "text/ninja");
        publishDay(SINCE.plusDays(1), "tool/box", "fast/lane", "zoo/render", "mix/alpha", "mix/beta", "mix/gamma");
        jdbc.update("update introduction set reason = ? where repo_id = ?", "번개처럼 빠르게 별이 늘었어요", repoId("fast/lane"));

        givenDescription(
                "photo/keeper",
                Description.of("추억을 모아 두는 도구", DescriptionCategory.MEDIA)
                        .withFeatures(List.of("휴대폰 사진 자동 백업", "날짜별 정리", "중복 찾기")));
        givenDescription("snap/gallery", Description.of("사진 갤러리를 만드는 도구", DescriptionCategory.MEDIA));
        givenDescription(
                "text/ninja", Description.of("문서 변환기", DescriptionCategory.DOCS).withWhat("PDF 파일을 마크다운 문서로 바꿔 줘요."));
        givenDescription("tool/box", Description.of("도구 상자", DescriptionCategory.DEV_TOOLS));
        givenDescription("fast/lane", Description.of("빠른 길", DescriptionCategory.OTHER));
        givenDescription("zoo/render", Description.of("그림 그리기", DescriptionCategory.MEDIA));
        givenDescription(
                "mix/alpha",
                Description.of("말을 옮기는 도우미", DescriptionCategory.AI_LLM)
                        .withFeatures(List.of("대화 자동 번역", "요약", "질문 답하기")));
        givenDescription(
                "mix/beta",
                Description.of("문서를 옮기는 도구", DescriptionCategory.DOCS)
                        .withFeatures(List.of("문서 번역", "목차 만들기", "표 정리")));
        givenDescription(
                "mix/gamma",
                Description.of("용어집 도구", DescriptionCategory.DOCS).withFeatures(List.of("번역 메모리", "용어 찾기", "내보내기")));
        repoInfo.givenRepo("mix/alpha");
        repoInfo.givenRepo("mix/beta");
        repoInfo.givenRepo(
                "mix/gamma", FakeRepoInfoClient.Response.of("mix/gamma").withLanguage("Python"));
        for (String name : List.of("photo/keeper", "snap/gallery", "text/ninja", "fast/lane")) {
            repoInfo.givenRepo(name);
        }
        repoInfo.givenRepo(
                "tool/box", FakeRepoInfoClient.Response.of("tool/box").withTopics(List.of("rustlang-cli", "shell")));
        repoInfo.givenRepo(
                "zoo/render",
                FakeRepoInfoClient.Response.of("zoo/render").withDescription("A tiny zebra-striped canvas renderer"));
        clock.set(SINCE.plusDays(1), LocalTime.of(8, 30));
        assertThat(describeJob(SINCE).run()).isPresent();
    }

    /** 검색칸에 {@code q}를 넣고 보낸 요청 (브라우저가 하듯 한 번만 인코딩). */
    private Page search(String q) throws Exception {
        return Page.of(mvc.perform(MockMvcRequestBuilders.get("/archive").param("q", q))
                .andReturn());
    }

    /** 걸린 곳 한 줄(칸 이름, 글 전체). 없으면 null. "없어야 한다"를 볼 때만 쓴다. */
    private static String[] hitOrNull(Element row) {
        Element hit = row.selectFirst(".repo-row__hit");
        if (hit == null) {
            return null;
        }
        return new String[] {hit.selectFirst(".repo-row__hit-label").text(), hit.text()};
    }

    /** 걸린 곳 한 줄(칸 이름, 글 전체). 없으면 {@code {레포} 걸린 곳 한 줄} 메시지로 실패한다. */
    private static String[] hit(Element row) {
        String[] hit = hitOrNull(row);
        assertThat(hit)
                .as("%s 걸린 곳 한 줄", row.attr("href").substring("/repos/".length()))
                .isNotNull();
        return hit;
    }

    @Test
    void F047_주요_기능의_단어로_찾으면_그_레포와_레포_설명_한_줄에_mark가_있다() throws Exception {
        Page page = search("백업");

        assertThat(page.rowNames()).containsExactly("photo/keeper");
        Element row = page.row("photo/keeper");
        assertThat(hit(row)[0]).isEqualTo("저장소 설명");
        assertThat(hit(row)[1]).contains("휴대폰 사진 자동 백업");
        assertThat(Page.marks(row.selectFirst(".repo-row__hit"))).containsExactly("백업");
    }

    @Test
    void F047_레포_설명_문단의_단어로_찾으면_레포_설명_한_줄이_나온다() throws Exception {
        Page page = search("마크다운");

        assertThat(page.rowNames()).containsExactly("text/ninja");
        Element row = page.row("text/ninja");
        assertThat(hit(row)[0]).isEqualTo("저장소 설명");
        assertThat(hit(row)[1]).contains("PDF 파일을 마크다운 문서로 바꿔 줘요.");
        assertThat(Page.marks(row)).containsExactly("마크다운");
    }

    @Test
    void F047_토픽의_단어로_찾으면_토픽_한_줄이_나온다() throws Exception {
        Page page = search("RUSTLANG");

        assertThat(page.rowNames()).as("대소문자를 가리지 않는다").containsExactly("tool/box");
        Element row = page.row("tool/box");
        assertThat(hit(row)[0]).isEqualTo("토픽");
        assertThat(Page.marks(row)).containsExactly("rustlang");
    }

    @Test
    void F047_소개_기록_한_줄의_단어로_찾으면_소개_기록_한_줄이_나온다() throws Exception {
        Page page = search("번개처럼");

        assertThat(page.rowNames()).containsExactly("fast/lane");
        Element row = page.row("fast/lane");
        assertThat(hit(row)[0]).isEqualTo("소개 기록");
        assertThat(hit(row)[1]).contains("번개처럼 빠르게 별이 늘었어요");
        assertThat(Page.marks(row)).containsExactly("번개처럼");
    }

    @Test
    void F047_GitHub_설명의_단어로_찾으면_GitHub_설명_한_줄이_나온다() throws Exception {
        Page page = search("zebra");

        assertThat(page.rowNames()).containsExactly("zoo/render");
        Element row = page.row("zoo/render");
        assertThat(hit(row)[0]).isEqualTo("GitHub 설명");
        assertThat(hit(row)[1]).contains("A tiny zebra-striped canvas renderer");
        assertThat(Page.marks(row)).containsExactly("zebra");
    }

    @Test
    void F047_이름_한_문장_설명에서_걸리면_걸린_곳_한_줄_없이_이름_설명에_mark가_있다() throws Exception {
        Page page = search("keeper 추억");

        assertThat(page.rowNames()).containsExactly("photo/keeper");
        Element row = page.row("photo/keeper");
        assertThat(hitOrNull(row)).as("이름·한 문장 설명 안에서 모두 걸리면 걸린 곳 한 줄이 없다").isNull();
        assertThat(Page.marks(row)).containsExactly("keeper", "추억");
    }

    @Test
    void F047_두_단어는_AND로_모두_든_레포만_남는다() throws Exception {
        assertThat(search("사진").rowNames())
                .as("한 단어: 주요 기능에 든 레포와 한 문장 설명에 든 레포 둘 다")
                .containsExactlyInAnyOrder("photo/keeper", "snap/gallery");
        assertThat(search("사진 백업").rowNames()).as("두 단어 AND").containsExactly("photo/keeper");
        assertThat(search("갤러리 백업").rowNames()).as("두 단어가 서로 다른 레포에만 있으면 없음").isEmpty();
    }

    @Test
    void F047_소개_글_본문의_단어로_찾으면_소개_글_한_줄이_나오고_저장_형식과_고정_소제목의_말로는_나오지_않는다() throws Exception {
        jdbc.update(
                "update introduction set easy_explanation = ?, detail_doc = ? where repo_id = ?",
                "등대지기처럼 길을 비춰 줘요.\n\n둘째문단은 레포 상세에 없어요.",
                """
                {"version":2,"sections":[
                  {"title":"어떤 프로젝트인가요","blocks":[{"type":"paragraph","text":"**나침반**처럼 써요"}]},
                  {"title":"길 찾기","blocks":[{"type":"code","text":"$ lane --turbo"}]}]}""",
                repoId("fast/lane"));

        for (String word : List.of("등대지기", "나침반", "turbo")) {
            Page page = search(word);
            assertThat(page.rowNames()).as(word).containsExactly("fast/lane");
            Element row = page.row("fast/lane");
            assertThat(hit(row)[0]).as(word).isEqualTo("소개 글");
            assertThat(Page.marks(row)).as(word).containsExactly(word);
            assertThat(open("/repos/fast/lane").mainText()).as("레포 상세에 보이는 글").contains(word);
        }
        for (String word : List.of("둘째문단", "paragraph", "blocks", "프로젝트인가요")) {
            assertThat(search(word).rowNames()).as(word).isEmpty();
        }
        assertThat(open("/repos/fast/lane").mainText()).doesNotContain("둘째문단");
    }

    /** 정렬 선택지 {@code 값=글자}, 고른 것은 뒤에 {@code *}. */
    private static List<String> sortOptions(Page page) {
        return page.doc().select("select[name=sort] option").stream()
                .map(o -> o.attr("value") + "=" + o.text() + (o.hasAttr("selected") ? "*" : ""))
                .toList();
    }

    @Test
    void F047_검색어가_있으면_관련도순이_기본이고_고른_최근_소개순은_링크에_남는다() throws Exception {
        List<String> byRelevance = List.of("snap/gallery", "photo/keeper", "fast/lane");
        List<String> byRecent = List.of("fast/lane", "photo/keeper", "snap/gallery");
        jdbc.update(
                "update introduction set easy_explanation = ? where repo_id = ?", "사진도 빠르게 옮겨요.", repoId("fast/lane"));

        for (String sort : List.of("", "&sort=", "&sort=relevance")) {
            Page page = open("/archive?q=사진" + sort);
            assertThat(page.rowNames()).as(sort).isEqualTo(byRelevance);
            assertThat(sortOptions(page))
                    .as(sort)
                    .containsExactly("=관련도순*", "recent=최근 소개순", "stars=별 많은 순", "name=이름순");
            assertThat(page.doc().select("nav.chips a").eachAttr("href"))
                    .as(sort)
                    .isNotEmpty()
                    .noneMatch(href -> href.contains("sort="));
        }
        Page recent = open("/archive?q=사진&sort=recent");
        assertThat(recent.rowNames()).isEqualTo(byRecent);
        assertThat(sortOptions(recent)).containsExactly("=관련도순", "recent=최근 소개순*", "stars=별 많은 순", "name=이름순");
        assertThat(recent.doc().select("nav.chips a").eachAttr("href"))
                .isNotEmpty()
                .allMatch(href -> href.contains("sort=recent"));

        for (String path : List.of("/archive", "/archive?sort=relevance", "/archive?q= &sort=relevance")) {
            assertThat(sortOptions(open(path))).as(path).containsExactly("=최근 소개순*", "stars=별 많은 순", "name=이름순");
        }
    }

    @Test
    void F047_맞는_레포가_없으면_결과_없음_문구가_나온다() throws Exception {
        Page page = search("없는말xyz");

        assertThat(page.status()).isEqualTo(200);
        assertThat(page.rowNames()).isEmpty();
        assertThat(page.doc().selectFirst("[data-archive-count]").text()).isEqualTo("저장소 0개");
        Element empty = page.doc().selectFirst(".archive-results .empty-state");
        assertThat(empty).as("결과 없음 상자").isNotNull();
        assertThat(empty.text()).contains("맞는 저장소가 없어요", "다른 말로 찾거나 분류를 ‘전체’로 바꿔 보세요.");
        assertThat(page.doc().selectFirst("input[name=q]").attr("value")).isEqualTo("없는말xyz");
    }

    @Test
    void F047_검색어와_분류_거르기를_함께_쓰면_검색어가_든_레포_중_그_분류만_나오고_걸린_곳_한_줄은_검색만_할_때와_같다() throws Exception {
        Page searchOnly = search("번역");
        assertThat(searchOnly.rowNames())
                .as("검색만: 분류·언어가 다른 세 레포 모두")
                .containsExactlyInAnyOrder("mix/alpha", "mix/beta", "mix/gamma");

        Page aiOnly = open("/archive?q=번역&cat=ai-llm");
        assertThat(aiOnly.rowNames()).as("검색어 + 분류 AI·LLM").containsExactly("mix/alpha");
        assertThat(open("/archive?q=번역&cat=docs").rowNames())
                .as("검색어 + 분류 문서·글")
                .containsExactlyInAnyOrder("mix/beta", "mix/gamma");

        Element filteredRow = aiOnly.row("mix/alpha");
        Element searchRow = searchOnly.row("mix/alpha");
        assertThat(hit(filteredRow)).as("걸린 곳 한 줄은 검색만 할 때와 같다").containsExactly(hit(searchRow));
        assertThat(hit(filteredRow)[0]).isEqualTo("저장소 설명");
        assertThat(hit(filteredRow)[1]).contains("대화 자동 번역");
        assertThat(Page.marks(filteredRow.selectFirst(".repo-row__hit")))
                .as("<mark>는 검색만 할 때와 같다")
                .containsExactlyElementsOf(Page.marks(searchRow.selectFirst(".repo-row__hit")))
                .containsExactly("번역");
    }

    @Test
    void F047_검색어와_언어_거르기를_함께_쓰면_검색어가_든_레포_중_그_언어만_나온다() throws Exception {
        assertThat(open("/archive?q=번역&lang=Python").rowNames())
                .as("검색어 + 언어 Python")
                .containsExactly("mix/gamma");
        assertThat(open("/archive?q=번역&lang=Go").rowNames())
                .as("검색어 + 언어 Go")
                .containsExactlyInAnyOrder("mix/alpha", "mix/beta");
    }

    @Test
    void DEC38_JS_없이_폼이_보내는_주소로도_검색어와_거르기가_함께_된다() throws Exception {
        assertThat(open("/archive?cat=docs&q=번역&lang=&sort=").rowNames())
                .as("폼 제출 모양: 검색어 + 분류")
                .containsExactlyInAnyOrder("mix/beta", "mix/gamma");
        assertThat(open("/archive?cat=&q=번역&lang=Python&sort=").rowNames())
                .as("폼 제출 모양: 검색어 + 언어")
                .containsExactly("mix/gamma");
        assertThat(open("/archive?cat=docs&q=번역&lang=Go&sort=").rowNames())
                .as("폼 제출 모양: 검색어 + 분류 + 언어")
                .containsExactly("mix/beta");
    }

    @Test
    void F047_검색어는_맞지만_거르기에서_모두_빠지면_결과_없음_문구가_나온다() throws Exception {
        Page page = open("/archive?cat=security&q=번역&lang=&sort=");

        assertThat(page.status()).isEqualTo(200);
        assertThat(page.rowNames()).as("번역이 든 레포 중 보안 분류는 없다").isEmpty();
        assertThat(page.doc().selectFirst("[data-archive-count]").text()).isEqualTo("저장소 0개");
        Element empty = page.doc().selectFirst(".archive-results .empty-state");
        assertThat(empty).as("결과 없음 상자").isNotNull();
        assertThat(empty.text()).contains("맞는 저장소가 없어요");
        assertThat(page.doc().selectFirst("input[name=q]").attr("value")).isEqualTo("번역");
    }
}
