package com.gitjoop.acceptance.repoarchive;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.acceptance.support.FakeRepoImageClient;
import com.gitjoop.acceptance.support.FakeRepoInfoClient;
import com.gitjoop.batch.repoinfo.RepoImageClient;
import com.gitjoop.batch.repoinfo.RepoInfoClient;
import com.gitjoop.core.port.AlertType;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

/**
 * 레포 정보 갱신 인수 테스트 (TE-017, F-050): 관리 실행 {@code POST /admin/repo-info/refresh}(BE-070)로 갱신하면 W10 별 수·기준일이
 * 바뀌고, 레포 이미지가 있으면 W10에 {@code <img>}가 나온다. 관리에서 이미지를 숨기면 공개 이미지 주소는 404이고 W10 머리에는
 * 그림도 글자 타일도 없다. 운영자 알림은 모든 레포를 받지 못한 날만 간다. GitHub GraphQL·이미지 호스트는 가짜이고 실제 클라이언트 빈은 없다.
 */
class RepoInfoRefreshAcceptanceTest extends RepoArchiveAcceptanceSupport {

    private static final String REPO = "star/repo";
    private static final String IMAGE_URL = FakeRepoImageClient.HOST + "123456/abcdef";

    @Autowired
    ConfigurableApplicationContext context;

    private void refreshOn(LocalDate day) throws Exception {
        clock.set(day, LocalTime.of(3, 30));
        assertThat(refreshRepoInfo()).isEqualTo("/admin/repos?notice=REPO_INFO_STARTED");
    }

    private static String stars(Page repoPage) {
        Element row = repoPage.doc().select("dl.info-list .info-list__row").stream()
                .filter(r -> r.selectFirst("dt").text().equals("별"))
                .findFirst()
                .orElseThrow();
        return row.selectFirst("dd").text();
    }

    @Test
    void 인수_테스트_컨텍스트에는_실제_GraphQL_레포_정보와_이미지_클라이언트_빈이_없다() throws Exception {
        assertThat(context.getBeansOfType(RepoInfoClient.class)).containsOnlyKeys("fakeRepoInfoClient");
        assertThat(context.getBeansOfType(RepoImageClient.class)).containsOnlyKeys("fakeRepoImageClient");
        assertThat(context.getBeanFactory().containsBeanDefinition("repoInfoClient"))
                .as("GraphQlRepoInfoClient 빈 정의(RepoInfoClientConfiguration)는 지워졌다")
                .isFalse();
        assertThat(context.getBeanFactory().containsBeanDefinition("restRepoImageClient"))
                .as("RestRepoImageClient 빈 정의는 지워졌다")
                .isFalse();

        publishDay(LocalDate.of(2026, 11, 20), REPO);
        repoInfo.givenRepo(REPO, FakeRepoInfoClient.Response.of(REPO).withImage(IMAGE_URL));
        repoImages.givenImage(IMAGE_URL, 1280, 640);
        refreshOn(LocalDate.of(2026, 11, 25));

        assertThat(repoInfo.calls()).as("갱신은 가짜 GraphQL을 부른다").isNotEmpty();
        assertThat(repoImages.calls()).as("이미지 받기는 가짜 이미지 호스트를 부른다").hasSize(1);
        // 실제 api.github.com·이미지 호스트로 나간 요청이 없다는 것은 NoExternalNetworkExtension이 테스트마다 확인한다
    }

    @Test
    void F050_레포_정보를_갱신하면_W10_별_수와_기준일이_바뀐다() throws Exception {
        publishDay(LocalDate.of(2026, 11, 20), REPO);
        repoInfo.givenRepo(
                REPO, FakeRepoInfoClient.Response.of(REPO).withStars(213_894).withTopics(List.of("cli", "linter")));

        refreshOn(LocalDate.of(2026, 11, 25));

        Page page = open("/repos/" + REPO);
        assertThat(stars(page)).isEqualTo("213,894 2026년 11월 25일 기준");
        assertThat(page.doc().select(".repo-head__topic").stream().map(Element::text))
                .containsExactly("#cli", "#linter");

        repoInfo.givenRepo(REPO, FakeRepoInfoClient.Response.of(REPO).withStars(214_000));
        refreshOn(LocalDate.of(2026, 11, 26));

        assertThat(stars(open("/repos/" + REPO))).isEqualTo("214,000 2026년 11월 26일 기준");
        assertThat(repoInfo.calls().stream().map(FakeRepoInfoClient.Call::method))
                .as("처음은 이름으로, 받은 node id가 생긴 뒤에는 id로 묻는다")
                .containsExactly("fetchByNames", "fetchByIds");
    }

    @Test
    void F050_레포_이미지가_있으면_W10_머리에_img가_나오고_공개_주소로_받을_수_있다() throws Exception {
        publishDay(LocalDate.of(2026, 11, 20), REPO);
        repoInfo.givenRepo(REPO, FakeRepoInfoClient.Response.of(REPO).withImage(IMAGE_URL));
        repoImages.givenImage(IMAGE_URL, 1280, 640);

        refreshOn(LocalDate.of(2026, 11, 25));

        Page page = open("/repos/" + REPO);
        Element img = page.doc().selectFirst("main img.repo-image");
        assertThat(img).as("W10 레포 이미지").isNotNull();
        assertThat(img.attr("src")).matches("/repo-images/[0-9]+-[0-9a-f]{8}\\.jpg");
        assertThat(img.attr("alt")).isEqualTo(REPO + " 저장소 이미지");
        assertThat(img.attr("width")).isEqualTo("1280");
        assertThat(img.attr("height")).isEqualTo("640");
        assertThat(page.doc().select("main .repo-head .tile"))
                .as("이미지가 있으면 글자 타일이 없다")
                .isEmpty();

        MvcResult image =
                mvc.perform(MockMvcRequestBuilders.get(img.attr("src"))).andReturn();
        assertThat(image.getResponse().getStatus()).isEqualTo(200);
        assertThat(image.getResponse().getContentType()).isEqualTo("image/jpeg");
        assertThat(image.getResponse().getContentAsByteArray()).isNotEmpty();

        refreshOn(LocalDate.of(2026, 11, 26));
        assertThat(repoImages.calls()).as("이미지 주소가 같으면 다시 받지 않는다").hasSize(1);
    }

    /** TE-040 (F-013, DEC-58): 이미지는 큰 제목 바로 다음이고 GitHub 버튼은 그다음이다. 이미지가 없으면 두 자리만 있다. */
    @Test
    void F013_이미지는_큰_제목과_GitHub에서_보기_사이에_있고_이미지가_없는_레포도_열린다() throws Exception {
        publishDay(LocalDate.of(2026, 11, 20), REPO, "plain/repo", "unknown/repo");
        repoInfo.givenRepo(REPO, FakeRepoInfoClient.Response.of(REPO).withImage(IMAGE_URL));
        repoInfo.givenRepo("plain/repo");
        repoImages.givenImage(IMAGE_URL, 1280, 640);
        refreshOn(LocalDate.of(2026, 11, 25));

        Page withImage = open("/repos/" + REPO);
        assertThat(headOrder(withImage))
                .containsExactly("h1 " + REPO + " hook 2026-11-20", "img " + REPO + " 저장소 이미지", "a GitHub에서 보기");
        assertThat(withImage.doc().select("main h1 + img.repo-image"))
                .as("큰 제목 바로 다음 요소")
                .hasSize(1);
        for (String repo : List.of("plain/repo", "unknown/repo")) {
            Page page = open("/repos/" + repo);
            assertThat(page.status()).as(repo).isEqualTo(200);
            assertThat(headOrder(page)).as(repo).containsExactly("h1 " + repo + " hook 2026-11-20", "a GitHub에서 보기");
        }
    }

    /** 큰 제목, 그림, 버튼을 문서에 나온 순서대로. */
    private static List<String> headOrder(Page page) {
        return page.doc().select("main h1, main .repo-head img, main a.button").stream()
                .map(e -> e.tagName() + " " + (e.tagName().equals("img") ? e.attr("alt") : e.text()))
                .toList();
    }

    @Test
    void F050_관리에서_이미지를_숨기면_공개_이미지_주소는_404이고_W10_머리에_그림도_글자_타일도_없다() throws Exception {
        publishDay(LocalDate.of(2026, 11, 20), REPO);
        repoInfo.givenRepo(REPO, FakeRepoInfoClient.Response.of(REPO).withImage(IMAGE_URL));
        repoImages.givenImage(IMAGE_URL, 1280, 640);
        refreshOn(LocalDate.of(2026, 11, 25));
        String src =
                open("/repos/" + REPO).doc().selectFirst("main img.repo-image").attr("src");

        MvcResult hide = postOnAdminPort("/admin/repos/" + REPO + "/image", "hidden", "true");
        assertThat(hide.getResponse().getRedirectedUrl()).isEqualTo("/admin/repos/" + REPO + "?notice=IMAGE_HIDDEN");

        assertThat(open(src).status()).as("숨긴 이미지의 공개 주소").isEqualTo(404);
        Page hidden = open("/repos/" + REPO);
        assertThat(hidden.doc().select("main img.repo-image")).isEmpty();
        assertThat(hidden.doc().select("main .repo-head .tile")).as("글자 타일도 없다").isEmpty();

        postOnAdminPort("/admin/repos/" + REPO + "/image", "hidden", "false");
        assertThat(open("/repos/" + REPO).doc().select("main img.repo-image"))
                .as("다시 보이게 하면 이미지")
                .hasSize(1);
    }

    @Test
    void F050_일부_레포만_받지_못한_날은_알림이_없고_모든_레포를_받지_못한_날만_알림_1통() throws Exception {
        publishDay(LocalDate.of(2026, 11, 20), REPO, "gone/repo");
        repoInfo.givenRepo(REPO, FakeRepoInfoClient.Response.of(REPO).withStars(500));

        int partialDayPausesBefore = pauser.pauses().size();
        refreshOn(LocalDate.of(2026, 11, 25));
        List<Duration> partialDayPauses =
                pauser.pauses().subList(partialDayPausesBefore, pauser.pauses().size());

        assertThat(operatorAlerts.ofType(AlertType.REPO_INFO_FAILED))
                .as("일부만 못 받음 → 알림 없음")
                .isEmpty();
        assertThat(stars(open("/repos/" + REPO))).isEqualTo("500 2026년 11월 25일 기준");

        assertThat(partialDayPauses).as("일부만 못 받은 날 갱신은 다시 보내지 않아 대기 기록이 없다").isEmpty();

        repoInfo.failAll();
        int callsBefore = repoInfo.calls().size();
        int pausesBefore = pauser.pauses().size();
        refreshOn(LocalDate.of(2026, 11, 26));
        List<FakeRepoInfoClient.Call> failedDayCalls =
                repoInfo.calls().subList(callsBefore, repoInfo.calls().size());
        List<Duration> failedDayPauses =
                pauser.pauses().subList(pausesBefore, pauser.pauses().size());

        assertThat(operatorAlerts.ofType(AlertType.REPO_INFO_FAILED))
                .as("모두 못 받음 → 알림 1통")
                .hasSize(1);
        assertThat(operatorAlerts.ofType(AlertType.REPO_INFO_FAILED).getFirst().date())
                .isEqualTo(LocalDate.of(2026, 11, 26));
        assertThat(operatorAlerts.ofType(AlertType.REPO_INFO_FAILED).getFirst().firstLine())
                .as("TE-040: 알림 종류")
                .isEqualTo("[깃줍 운영] 저장소 정보 갱신 실패 11/26");
        assertThat(operatorAlerts.ofType(AlertType.REPO_INFO_FAILED).getFirst().message())
                .as("TE-040: 알림 본문")
                .startsWith("저장소 정보를 하나도 받지 못했습니다. 대상 2개. 첫 실패 이유: ");
        assertThat(failedDayCalls)
                .as("묶음 실패는 같은 묶음을 1번만 다시 보낸다: 묶음마다 처음 1번 + 다시 1번 (2번보다 적으면 다시 보내지 않음, 많으면 2번 이상 다시 보냄)")
                .containsExactlyInAnyOrder(
                        new FakeRepoInfoClient.Call("fetchByIds", List.of(FakeRepoInfoClient.nodeIdOf(REPO))),
                        new FakeRepoInfoClient.Call("fetchByIds", List.of(FakeRepoInfoClient.nodeIdOf(REPO))),
                        new FakeRepoInfoClient.Call("fetchByNames", List.of("gone/repo")),
                        new FakeRepoInfoClient.Call("fetchByNames", List.of("gone/repo")));
        assertThat(failedDayPauses)
                .as("묶음 실패는 30초 뒤 1번만 다시 보낸다: 그 갱신의 대기는 실패한 묶음 수만큼 30초뿐")
                .containsExactly(Duration.ofSeconds(30), Duration.ofSeconds(30));
        assertThat(stars(open("/repos/" + REPO))).as("받지 못한 날은 값·기준일을 그대로 둔다").isEqualTo("500 2026년 11월 25일 기준");
    }
}
