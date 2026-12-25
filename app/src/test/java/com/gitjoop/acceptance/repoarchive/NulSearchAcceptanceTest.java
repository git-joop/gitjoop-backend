package com.gitjoop.acceptance.repoarchive;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.acceptance.support.RealServerClient;
import com.gitjoop.acceptance.support.RealServerTest;
import com.gitjoop.core.describe.DescriptionCategory;
import com.gitjoop.web.admin.access.AdminConnector;
import java.net.URLEncoder;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import org.jsoup.Jsoup;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;

/**
 * TE-034: NUL 문자({@code %00})가 든 검색어 (F-047, 02-architecture.md §4.4 "요청 값의 NUL 문자", BE-115). 실제 서버의 일반 포트
 * {@code /archive}와 관리 포트 {@code /admin/repos}에 보낸다.
 */
@RealServerTest
class NulSearchAcceptanceTest extends RepoArchiveAcceptanceSupport {

    private static final LocalDate DAY = LocalDate.of(2026, 11, 20);

    @LocalServerPort
    private int port;

    @Autowired
    private AdminConnector adminConnector;

    /** "사진"은 photo/keeper·snap/gallery에만, "사"는 text/ninja에도 있다. */
    @BeforeEach
    void searchableRepos() {
        publishDay(DAY, "photo/keeper", "snap/gallery", "text/ninja");
        givenDescription("photo/keeper", Description.of("사진을 백업하는 도구", DescriptionCategory.MEDIA));
        givenDescription("snap/gallery", Description.of("사진 갤러리를 만드는 도구", DescriptionCategory.MEDIA));
        givenDescription("text/ninja", Description.of("사전을 만드는 도구", DescriptionCategory.DOCS));
        clock.set(DAY, LocalTime.of(8, 30));
        assertThat(describeJob(DAY).run())
                .hasValueSatisfying(s -> assertThat(s.created()).isEqualTo(3));
    }

    private static Page page(int port, String path) throws Exception {
        HttpResponse<String> response = new RealServerClient(port).get(path);
        return new Page(response.statusCode(), response.body(), Jsoup.parse(response.body()));
    }

    private Page archive(String query) throws Exception {
        return page(port, "/archive" + query);
    }

    private List<String> adminRepos(String query) throws Exception {
        Page page = page(adminConnector.localPort().orElseThrow(), "/admin/repos" + query);
        assertThat(page.status()).as("/admin/repos%s", query).isEqualTo(200);
        return page.doc().select("table.repo-list tbody a").eachText();
    }

    private static String encode(String q) {
        return URLEncoder.encode(q, StandardCharsets.UTF_8);
    }

    @Test
    void F047_검색어가_NUL뿐이면_200이고_검색어가_없을_때와_같은_레포가_나온다() throws Exception {
        Page nul = archive("?q=%00");

        assertThat(nul.status()).isEqualTo(200);
        assertThat(nul.rowNames())
                .containsExactlyInAnyOrder("photo/keeper", "snap/gallery", "text/ninja")
                .containsExactlyElementsOf(archive("").rowNames());
    }

    @Test
    void F047_검색어_가운데의_NUL은_없는_것과_같다() throws Exception {
        String withNul = encode("사\0진");
        assertThat(withNul).isEqualTo("%EC%82%AC%00%EC%A7%84");

        Page nul = archive("?q=" + withNul);
        Page plain = archive("?q=" + encode("사진"));

        assertThat(nul.status()).isEqualTo(200);
        assertThat(plain.rowNames()).containsExactlyInAnyOrder("photo/keeper", "snap/gallery");
        assertThat(nul.rowNames()).isEqualTo(plain.rowNames());
        assertThat(archive("?q=" + encode("사")).rowNames())
                .as("NUL 앞까지만 찾으면 셋 다 나온다")
                .hasSize(3);
    }

    @Test
    void 관리_페이지_레포_검색도_NUL이_없는_것과_같다() throws Exception {
        assertThat(adminRepos("?q=%00"))
                .containsExactlyInAnyOrder("photo/keeper", "snap/gallery", "text/ninja")
                .containsExactlyElementsOf(adminRepos(""));
        assertThat(adminRepos("?q=kee%00per")).containsExactly("photo/keeper").isEqualTo(adminRepos("?q=keeper"));
    }
}
