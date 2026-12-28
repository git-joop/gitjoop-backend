package com.gitjoop.acceptance.repoarchive;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.core.describe.DescriptionCategory;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.Test;

/**
 * 레포 아카이브 W13 목록 인수 테스트 (TE-017): F-046 한 레포 한 줄·15개씩 페이지·분류로 거르기·레포 설명 없는 레포는 "전체"에만,
 * DEC-38 JS 없이 HTML 요청(폼 제출·링크)만으로 검색·거르기·페이지가 된다.
 */
class RepoArchiveListAcceptanceTest extends RepoArchiveAcceptanceSupport {

    private static final LocalDate FIRST_DAY = LocalDate.of(2026, 11, 1);

    /** 16개 레포를 11월 1일부터 하루에 하나씩, {@code list/repo01}은 그 뒤 이틀 더 소개한다. */
    private List<String> sixteenRepos() {
        List<String> names = new ArrayList<>();
        for (int i = 1; i <= 16; i++) {
            String name = String.format("list/repo%02d", i);
            names.add(name);
            publishDay(FIRST_DAY.plusDays(i - 1), name);
        }
        publishDay(FIRST_DAY.plusDays(16), "list/repo01");
        publishDay(FIRST_DAY.plusDays(17), "list/repo01");
        return names;
    }

    /** 분류: 레포 설명이 있는 AI·LLM 둘, 문서·글 하나, 설명이 없는 레포 하나(since 앞에만 소개됨). */
    private void categorized() {
        LocalDate since = LocalDate.of(2026, 11, 10);
        publishDay(since.minusDays(5), "plain/old");
        publishDay(since, "docs/writer");
        publishDay(since.plusDays(1), "ai/agent");
        publishDay(since.plusDays(2), "ai/chat", "java/tool");
        givenDescription("docs/writer", Description.of("글을 정리해 주는 도구", DescriptionCategory.DOCS));
        givenDescription("ai/agent", Description.of("일을 대신 하는 에이전트", DescriptionCategory.AI_LLM));
        givenDescription("ai/chat", Description.of("대화형 도우미", DescriptionCategory.AI_LLM));
        givenDescription("java/tool", Description.of("자바 빌드 도구", DescriptionCategory.DEV_TOOLS));
        assertThat(describeJob(since).run()).as("레포 설명 작업이 돌았다").isPresent();
    }

    // ── F-046 ───────────────────────────────────────────────────────

    @Test
    void F046_여러_날_소개된_레포도_한_줄이고_15개가_넘으면_다음_페이지에_나온다() throws Exception {
        List<String> names = sixteenRepos();

        Page first = open("/archive");
        assertThat(first.status()).isEqualTo(200);
        assertThat(first.doc().selectFirst("[data-archive-count]").text()).isEqualTo("저장소 16개");
        List<String> firstRows = first.rowNames();
        assertThat(firstRows).as("1쪽은 15줄, 마지막 소개일 최신순(사흘 소개된 repo01이 맨 위)").hasSize(15);
        assertThat(firstRows.getFirst()).isEqualTo("list/repo01");
        assertThat(firstRows).doesNotHaveDuplicates();
        assertThat(first.row("list/repo01").text()).contains("마지막 소개 2026년 11월 18일");

        Page second = open("/archive?page=2");
        assertThat(second.rowNames()).as("2쪽은 남은 1줄").containsExactly("list/repo02");

        List<String> all = new ArrayList<>(firstRows);
        all.addAll(second.rowNames());
        assertThat(all).as("두 쪽을 합치면 16개 레포가 한 번씩").containsExactlyInAnyOrderElementsOf(names);
    }

    @Test
    void F046_분류로_거르면_그_분류_레포만_나오고_레포_설명_없는_레포는_전체에만_나온다() throws Exception {
        categorized();

        Page all = open("/archive");
        assertThat(all.rowNames()).containsExactly("ai/chat", "java/tool", "ai/agent", "docs/writer", "plain/old");
        assertThat(all.doc().select("nav.chips a.chip").stream().map(Element::text))
                .as("칩: 전체(아카이브 레포 수)와 레포가 있는 분류만, 분류 순서대로")
                .containsExactly("전체 5", "AI·LLM 2", "문서·글 1", "개발 도구 1");
        assertThat(all.row("ai/agent").select(".repo-row__tag").text()).isEqualTo("AI·LLM");
        assertThat(all.row("plain/old").select(".repo-row__tag"))
                .as("레포 설명이 없으면 분류 태그가 없다")
                .isEmpty();

        assertThat(open("/archive?cat=ai-llm").rowNames()).containsExactly("ai/chat", "ai/agent");
        assertThat(open("/archive?cat=docs").rowNames()).containsExactly("docs/writer");
        assertThat(open("/archive?cat=dev-tools").rowNames()).containsExactly("java/tool");
        for (String cat :
                List.of("ai-llm", "docs", "media", "dev-tools", "automation", "security", "collab", "other")) {
            assertThat(open("/archive?cat=" + cat).rowNames())
                    .as("레포 설명 없는 레포는 분류 %s에 나오지 않는다", cat)
                    .doesNotContain("plain/old");
        }
    }

    // ── DEC-38 ──────────────────────────────────────────────────────

    @Test
    void DEC38_검색_폼은_JS_없이_GET_archive로_제출되고_빈_값이_섞인_제출_주소로도_검색_거르기가_된다() throws Exception {
        categorized();

        Page page = open("/archive");
        Element form = page.doc().selectFirst("form.archive-search");
        assertThat(form).isNotNull();
        assertThat(form.attr("method")).isEqualTo("get");
        assertThat(form.attr("action")).isEqualTo("/archive");
        assertThat(form.select("input[name=q], input[name=cat], select[name=lang], select[name=sort]"))
                .as("폼 하나에 검색어·분류·언어·정렬")
                .hasSize(4);
        assertThat(form.select("button[type=submit]").text()).isEqualTo("찾기");
        assertThat(page.doc().select("script:not([src])")).as("인라인 스크립트 없음").isEmpty();

        // 브라우저가 JS 없이 폼을 보내면 빈 칸도 붙는다 (cat=&lang=&sort=recent)
        Page submitted = open("/archive?cat=&q=agent&lang=&sort=recent");
        assertThat(submitted.status()).isEqualTo(200);
        assertThat(submitted.rowNames()).containsExactly("ai/agent");
        assertThat(submitted.doc().selectFirst("input[name=q]").attr("value"))
                .as("결과 화면은 입력값을 그대로 보여 준다")
                .isEqualTo("agent");

        Page filtered = open("/archive?cat=ai-llm&q=&lang=&sort=name");
        assertThat(filtered.rowNames()).as("분류 거르기 + 이름순").containsExactly("ai/agent", "ai/chat");
        assertThat(filtered.doc().selectFirst("input[name=cat]").attr("value")).isEqualTo("ai-llm");
        assertThat(filtered.doc()
                        .selectFirst("select[name=sort] option[selected]")
                        .attr("value"))
                .isEqualTo("name");

        Page java = open("/archive?cat=&q=&lang=Java&sort=recent");
        assertThat(java.rowNames()).as("언어로 거르기(2위 레포만 Java)").containsExactly("java/tool");
    }

    @Test
    void DEC38_분류_칩은_보통_링크라_JS_없이_따라가면_그_분류_결과가_나온다() throws Exception {
        categorized();

        Element aiChip = open("/archive").doc().select("nav.chips a.chip").stream()
                .filter(a -> a.text().startsWith("AI·LLM"))
                .findFirst()
                .orElseThrow();
        Page byChip = open(aiChip.attr("href"));
        assertThat(byChip.rowNames()).containsExactly("ai/chat", "ai/agent");
        assertThat(byChip.doc().select("nav.chips a.chip[aria-current=true]").text())
                .startsWith("AI·LLM");
    }

    @Test
    void DEC38_페이지_링크는_보통_링크라_JS_없이_따라가면_다음_쪽이_나온다() throws Exception {
        sixteenRepos();
        Element next = open("/archive").doc().selectFirst("nav.pager a[aria-label=다음 페이지]");
        assertThat(next).as("다음 페이지 링크").isNotNull();
        Page second = open(next.attr("href"));
        assertThat(second.status()).isEqualTo(200);
        assertThat(second.rowNames()).containsExactly("list/repo02");
        assertThat(second.doc().select("nav.pager a[aria-current=page]").text()).isEqualTo("2");
    }
}
