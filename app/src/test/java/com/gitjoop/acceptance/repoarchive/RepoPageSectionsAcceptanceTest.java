package com.gitjoop.acceptance.repoarchive;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.acceptance.support.FakeRepoInfoClient;
import com.gitjoop.core.describe.DescriptionCategory;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.Test;

/**
 * 레포 상세 W10 구역 인수 테스트 (TE-017, F-013): 구역 순서(머리 → 쉽게 설명하면 → 왜 주목받나요? → 주요 기능 → 어떤
 * 레포인가요 → 레포 정보·소개한 날·설명 변경 내역 → 깃줍 소개 기록 → 비슷한 레포)와, 레포 설명이 없는 레포에서 분류·주요 기능·어떤 레포인가요·설명 변경 내역·"설명 고친 날"을
 * 숨기는 것. 레포 설명은 실제 레포 설명 작업을 가짜 AI 응답으로 돌려 만들고, 토픽은 가짜 GraphQL 레포 정보 갱신으로 받는다.
 */
class RepoPageSectionsAcceptanceTest extends RepoArchiveAcceptanceSupport {

    private static final LocalDate DAY_1 = LocalDate.of(2026, 11, 20);
    private static final LocalDate DAY_2 = LocalDate.of(2026, 11, 21);

    /** 제목 글자에서 옆 작은 글자({@code · …})를 뺀 W10 구역 제목, 나온 순서대로. */
    private static List<String> sections(Page page) {
        return page.sectionTitles().stream()
                .map(t -> t.contains(" · ") ? t.substring(0, t.indexOf(" · ")) : t)
                .toList();
    }

    private static boolean hasInfoRow(Page page, String label) {
        return page.doc().select("dl.info-list .info-list__row dt").stream()
                .map(Element::text)
                .anyMatch(label::equals);
    }

    @Test
    void F013_레포_설명이_있는_레포의_W10_구역은_정한_순서로_나온다() throws Exception {
        publishDay(DAY_1, "sec/main", "sec/peer");
        publishDay(DAY_2, "sec/main");
        givenDescription("sec/main", Description.of("구역을 보는 레포", DescriptionCategory.DEV_TOOLS));
        givenDescription("sec/peer", Description.of("이웃 레포", DescriptionCategory.DEV_TOOLS));
        repoInfo.givenRepo(
                "sec/main", FakeRepoInfoClient.Response.of("sec/main").withTopics(List.of("cli")));
        repoInfo.givenRepo(
                "sec/peer", FakeRepoInfoClient.Response.of("sec/peer").withTopics(List.of("cli")));
        clock.set(DAY_2, LocalTime.of(8, 30));
        assertThat(describeJob(DAY_1).run().orElseThrow().created()).isEqualTo(2);

        Page page = open("/repos/sec/main");

        assertThat(page.status()).isEqualTo(200);
        assertThat(sections(page))
                .containsExactly(
                        "쉽게 설명하면", "왜 주목받나요?", "주요 기능", "어떤 레포인가요", "레포 정보", "소개한 날", "설명 변경 내역", "깃줍 소개 기록", "비슷한 레포");
        Element main = page.doc().selectFirst("main");
        assertThat(main.select("h1").text()).isEqualTo("sec/main hook " + DAY_2);
        assertThat(main.select(".repo-head__name").text()).isEqualTo("sec/main");
        assertThat(main.select("h1, h2").first().tagName()).as("머리(h1)가 맨 위").isEqualTo("h1");
        assertThat(main.select(".repo-about h3").stream().map(Element::text))
                .containsExactly("무엇을 하나요", "어떻게 동작하나요", "누구에게 맞나요");
        assertThat(page.doc().selectFirst("meta[name=description]").attr("content"))
                .isEqualTo("구역을 보는 레포");
        assertThat(page.doc().selectFirst(".repo-head__tag").text()).isEqualTo("개발 도구");
        assertThat(hasInfoRow(page, "설명 고친 날")).isTrue();
        assertThat(page.doc().select(".similar-list a").stream().map(a -> a.attr("href")))
                .containsExactly("/repos/sec/peer");
        assertThat(page.doc().select(".intro-log__day").stream().map(a -> a.attr("href")))
                .as("깃줍 소개 기록 최신순")
                .containsExactly("/archive/2026-11-21#sec--main", "/archive/2026-11-20#sec--main");
        assertThat(page.doc().selectFirst(".repo-intro__note").text()).isEqualTo("11월 21일에 쓴 글이에요. 그날 소개 보기");
    }

    @Test
    void F013_레포_설명이_없는_레포는_분류_주요_기능_어떤_레포인가요_설명_변경_내역_설명_고친_날을_숨긴다() throws Exception {
        publishDay(DAY_1, "bare/repo");

        Page page = open("/repos/bare/repo");

        assertThat(page.status()).isEqualTo(200);
        assertThat(sections(page)).containsExactly("쉽게 설명하면", "왜 주목받나요?", "레포 정보", "깃줍 소개 기록");
        assertThat(page.doc().select(".repo-head__tag")).as("분류 없음").isEmpty();
        assertThat(page.doc().select("ul.repo-features, .repo-about, ul.change-list"))
                .isEmpty();
        assertThat(hasInfoRow(page, "설명 고친 날")).isFalse();
        assertThat(hasInfoRow(page, "처음 소개")).isTrue();
        assertThat(page.doc().selectFirst("meta[name=description]").attr("content"))
                .as("한 문장 설명은 최근 전체 소개의 한 줄 소개")
                .isEqualTo("bare/repo 한 줄 소개 " + DAY_1);
    }
}
