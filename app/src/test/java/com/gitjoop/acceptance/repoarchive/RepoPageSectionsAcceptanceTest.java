package com.gitjoop.acceptance.repoarchive;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.entry;

import com.gitjoop.acceptance.support.FakeRepoInfoClient;
import com.gitjoop.core.describe.DescriptionCategory;
import com.gitjoop.core.port.RepoDescriptionRegenerateResult;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.Test;

/**
 * 레포 상세 W10 구역 인수 테스트 (TE-017·FE-054·FE-055, F-013): 구역 순서(머리 → 쉽게 설명하면 → 왜 주목받나요? →
 * 깃줍 소개 기록 → 레포 정보 → 소개한 날 → 비슷한 레포)와, 레포 설명이 없는 레포에서 분류를 숨기는 것. 레포 설명의 내용과 판
 * 목록은 W10에 없고 관리 화면 A7에 있다(DEC-52). 레포 설명은 실제 레포 설명 작업을 가짜 AI 응답으로 돌려 만들고, 토픽은 가짜 GraphQL 레포 정보 갱신으로 받는다.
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
        assertThat(sections(page)).containsExactly("쉽게 설명하면", "왜 주목받나요?", "깃줍 소개 기록", "저장소 정보", "소개한 날", "비슷한 저장소");
        Element main = page.doc().selectFirst("main");
        assertThat(main.select("h1").text()).isEqualTo("sec/main hook " + DAY_2);
        assertThat(main.select(".repo-head__name").text()).isEqualTo("sec/main");
        assertThat(main.select("h1, h2").first().tagName()).as("머리(h1)가 맨 위").isEqualTo("h1");
        assertThat(page.mainText())
                .as("레포 설명의 내용은 W10에 없다")
                .doesNotContain("기본 기능 하나", "무엇을 하는지 적은 문단", "어떻게 동작하는지 적은 문단", "누구에게 맞는지 적은 문단");
        assertThat(adminDescription("sec/main"))
                .as("A7에는 레포 설명의 모든 칸이 있다")
                .containsExactly(
                        entry("분류", List.of("개발 도구")),
                        entry("한 문장", List.of("구역을 보는 레포")),
                        entry("주요 기능", List.of("기본 기능 하나", "기본 기능 둘", "기본 기능 셋")),
                        entry("무엇", List.of("무엇을 하는지 적은 문단")),
                        entry("어떻게", List.of("어떻게 동작하는지 적은 문단")),
                        entry("흐름", List.of()),
                        entry("누구", List.of("누구에게 맞는지 적은 문단")));
        assertThat(page.doc().selectFirst("meta[name=description]").attr("content"))
                .isEqualTo("구역을 보는 레포");
        assertThat(page.doc().selectFirst(".repo-head__tag").text()).isEqualTo("개발 도구");
        assertThat(adminVersions("sec/main")).containsExactly(VersionRow.first("11/21"));
        assertThat(page.doc().select(".similar-list a").stream().map(a -> a.attr("href")))
                .containsExactly("/repos/sec/peer");
        assertThat(page.doc().select(".intro-log__day").stream().map(a -> a.attr("href")))
                .as("깃줍 소개 기록 최신순")
                .containsExactly("/archive/2026-11-21#sec--main", "/archive/2026-11-20#sec--main");
        assertThat(page.doc().selectFirst(".repo-intro__note").text()).isEqualTo("11월 21일에 쓴 글이에요. 그날 소개 보기");
    }

    @Test
    void F013_전체_소개가_없고_레포_설명이_있는_레포는_한_문장_설명이_큰_제목이고_소개_기록부터_나온다() throws Exception {
        publishDay(DAY_1, "short/described", "short/bare");
        assertThat(jdbc.update("update introduction set volume = 'SHORT', final_volume = 'SHORT'"))
                .isEqualTo(2);
        givenDescription("short/described", Description.of("짧게만 소개한 레포", DescriptionCategory.DEV_TOOLS));
        clock.set(DAY_1, LocalTime.of(8, 30));
        assertThat(describeJob(DAY_1).run().orElseThrow().created()).isEqualTo(1);

        Page page = open("/repos/short/described");

        assertThat(page.status()).isEqualTo(200);
        assertThat(page.doc().select("main h1").text()).isEqualTo("짧게만 소개한 레포");
        assertThat(page.doc().select(".repo-body__about")).isEmpty();
        assertThat(sections(page).subList(0, 2)).containsExactly("깃줍 소개 기록", "저장소 정보");
        assertThat(page.doc()
                        .selectFirst(".repo-body")
                        .child(0)
                        .selectFirst("h2")
                        .text())
                .as("본문의 첫 구역")
                .isEqualTo("깃줍 소개 기록");
        assertThat(adminVersions("short/described")).containsExactly(VersionRow.first("11/20"));

        Page bare = open("/repos/short/bare");
        assertThat(bare.doc().select("main h1").text()).as("대조군: 레포 설명도 없음").isEqualTo("short/bare");
        assertThat(bare.doc().select(".repo-body__about")).isEmpty();
        assertThat(adminVersions("short/bare")).isEmpty();
    }

    @Test
    void F013_레포_설명이_여러_판이어도_W10에는_변경_내역이_없고_A7에_모든_판이_있다() throws Exception {
        String repo = "sec/versions";
        publishDay(DAY_1, repo);
        givenDescription(repo, Description.of("처음 쓴 한 문장", DescriptionCategory.DEV_TOOLS));
        clock.set(DAY_1, LocalTime.of(8, 30));
        assertThat(describeJob(DAY_1).run().orElseThrow().created()).isEqualTo(1);
        long day2 = publishDay(DAY_2, repo).runId();
        changeReadme(day2, repo, readme(repo).replace("README line 5 of " + repo, "Now has --fix"));
        givenJudgement(repo, true);
        givenDescription(
                repo, Description.of("고쳐 쓴 한 문장", DescriptionCategory.DEV_TOOLS).withChangeNote("`--fix`가 **추가**됐어요"));
        clock.set(DAY_2, LocalTime.of(8, 30));
        assertThat(describeJob(DAY_1).run().orElseThrow().rewritten()).isEqualTo(1);
        givenDescription(repo, Description.of("관리자가 다시 만든 한 문장", DescriptionCategory.DEV_TOOLS));
        clock.set(DAY_2.plusDays(1), LocalTime.of(9, 0));
        assertThat(describeJob(DAY_1).regenerate(repo)).isEqualTo(RepoDescriptionRegenerateResult.DONE);

        Page page = open("/repos/" + repo);

        assertThat(page.status()).isEqualTo(200);
        assertThat(page.doc().selectFirst("meta[name=description]").attr("content"))
                .as("현재 판")
                .isEqualTo("관리자가 다시 만든 한 문장");
        assertThat(sections(page)).containsExactly("쉽게 설명하면", "왜 주목받나요?", "깃줍 소개 기록", "저장소 정보", "소개한 날");
        assertThat(page.mainText()).doesNotContain("설명 변경 내역", "설명 고친 날", "처음 썼어요", "다시 썼어요", "추가", "11월 22일");
        assertThat(adminVersions(repo))
                .as("A7은 저장된 변경 한 줄을 그대로 보인다")
                .containsExactly(
                        new VersionRow("11/22", "관리자 다시 만들기", "", true),
                        new VersionRow("11/21", "고쳐 쓰기", "`--fix`가 **추가**됐어요", false),
                        new VersionRow("11/20", "새로 만들기", "", false));
    }

    @Test
    void F013_레포_설명이_없는_레포는_분류를_숨긴다() throws Exception {
        publishDay(DAY_1, "bare/repo");

        Page page = open("/repos/bare/repo");

        assertThat(page.status()).isEqualTo(200);
        assertThat(sections(page)).containsExactly("쉽게 설명하면", "왜 주목받나요?", "깃줍 소개 기록", "저장소 정보");
        assertThat(page.doc().select(".repo-head__tag")).as("분류 없음").isEmpty();
        assertThat(adminVersions("bare/repo")).isEmpty();
        assertThat(hasInfoRow(page, "처음 소개")).isTrue();
        assertThat(page.doc().selectFirst("meta[name=description]").attr("content"))
                .as("한 문장 설명은 최근 전체 소개의 한 줄 소개")
                .isEqualTo("bare/repo 한 줄 소개 " + DAY_1);
    }
}
