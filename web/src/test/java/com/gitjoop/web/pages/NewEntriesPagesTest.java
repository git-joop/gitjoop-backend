package com.gitjoop.web.pages;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.gitjoop.core.sample.ArchiveSamples;
import com.gitjoop.core.sample.DigestSamples;
import com.gitjoop.core.sample.RepoPageSamples;
import com.gitjoop.core.view.CardKind;
import com.gitjoop.core.view.DigestView;
import com.gitjoop.core.view.RepoCardView;
import com.gitjoop.core.view.StayLineView;
import com.gitjoop.web.WebSliceTest;
import com.gitjoop.web.rules.RenderedCss;
import java.util.List;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;

/** FE-027 수용 기준: W9 두 구역·다시 돌아온 카드·계속 있는 레포 한 줄·빈손 안내, W1 태그, W8 개수 문구, W10 돌아온 안내 줄 (04 §7.6). */
@WebSliceTest
class NewEntriesPagesTest {

    @Autowired
    MockMvc mvc;

    final DigestSamples samples = new DigestSamples("https://gitjoop.test");
    final ArchiveSamples archives = new ArchiveSamples("https://gitjoop.test");
    final RepoPageSamples repoPages = new RepoPageSamples("https://gitjoop.test");

    Document render(String page, String scenario) throws Exception {
        return Jsoup.parse(
                mvc.perform(get(ArchivePageProbeController.PATH + page).param("scenario", scenario))
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse()
                        .getContentAsString());
    }

    static Element item(Document doc, String anchorId) {
        Element li = doc.getElementById(anchorId);
        assertThat(li).as(anchorId).isNotNull();
        return li;
    }

    @Test
    void W9_full은_머리말과_새로_들어온_레포_4개와_계속_있는_레포_6줄이_순위순이다() throws Exception {
        Document doc = render("archive-detail", "full");
        DigestView d = samples.digestFull();
        assertThat(doc.select("section.digest").text()).contains("오늘 주운 레포 4개");
        assertThat(doc.select("section.digest__new > h2").text()).isEqualTo("새로 들어온 레포");
        assertThat(doc.select("section.digest__new li.rank-item .rank-chip").eachText())
                .containsExactly("1위", "3위", "5위", "8위");
        assertThat(doc.select("section.digest__stay > h2").text()).isEqualTo("계속 있는 레포");
        assertThat(doc.select("section.digest__stay li.rank-item--stay")).hasSize(6);
        assertThat(doc.select("section.digest__stay li.rank-item--stay").eachAttr("id"))
                .containsExactlyElementsOf(
                        d.stayRepos().stream().map(StayLineView::anchorId).toList());
        assertThat(doc.select("section.digest__stay img")).isEmpty();
    }

    @Test
    void W9_다시_돌아온_카드는_돌아온_안내와_그동안_바뀐_점과_한_문장_설명이_있고_hook이_없으면_이름이_한_번만_나온다() throws Exception {
        Document doc = render("archive-detail", "full");
        List<RepoCardView> returned = samples.digestFull().newRepos().stream()
                .filter(c -> c.kind() == CardKind.RETURN)
                .toList();
        assertThat(returned).anyMatch(c -> c.hook() == null).anyMatch(c -> c.hook() != null);
        for (RepoCardView c : returned) {
            Element li = item(doc, c.anchorId());
            assertThat(li.text()).contains(c.returnNote(), c.oneLiner()).doesNotContain("왜 주목받나요?", "지난 소개");
            assertThat(li.select(".tag").eachText()).containsExactly("다시 왔어요");
            assertThat(li.select("img")).isEmpty(); // 표정은 1위에만 (DESIGN §5.2)
            assertThat(li.select("details, .detail-body")).isEmpty();
            if (c.reason() != null) {
                assertThat(li.select(".intro-reason h4").text()).isEqualTo("그동안 바뀐 점");
            }
            assertThat(li.select("a.repo-link").eachText()).containsExactly(c.fullName());
            if (c.hook() == null) {
                assertThat(li.select("h3").eachText()).containsExactly(c.fullName());
            }
        }
        RepoCardView first = samples.digestFull().newRepos().getFirst();
        assertThat(item(doc, first.anchorId()).select(".tag")).isEmpty();
    }

    @Test
    void W9_계속_있는_레포_줄은_n일째_순위_변화_릴리스가_점으로_이어지고_이름은_GitHub로_간다() throws Exception {
        Document doc = render("archive-detail", "full");
        for (StayLineView l : samples.digestFull().stayRepos()) {
            Element li = item(doc, l.anchorId());
            assertThat(li.select("a.card__name").attr("href")).isEqualTo("https://github.com/" + l.fullName());
            String meta = l.dayLabel()
                    + (l.rankMove() == null ? "" : " · " + l.rankMove())
                    + (l.releaseLabel() == null ? "" : " · " + l.releaseLabel());
            assertThat(li.select(".stay-row__meta").text()).isEqualTo(meta);
            assertThat(li.select(".tag").eachText())
                    .containsExactlyElementsOf(l.releaseLabel() == null ? List.of() : List.of(l.releaseLabel()));
        }
    }

    /** FE-050: 릴리스 태그만 태그 안에서 줄을 바꾸고, 글자는 줄이지 않는다. */
    @Test
    void W9_릴리스_태그에만_줄이_바뀌는_규칙이_걸리고_다시_왔어요_태그는_nowrap이다() throws Exception {
        Document doc = render("archive-detail", "long-release");
        assertThat(doc.select("section.digest__stay .tag")).hasSize(6).allSatisfy(tag -> {
            assertThat(tag.hasClass("tag--release")).isTrue();
            assertThat(tag.text()).isEqualTo(ArchivePageProbeController.LONG_RELEASE);
        });
        assertThat(doc.select("section.digest__new .tag")).isNotEmpty().allSatisfy(tag -> {
            assertThat(tag.text()).isEqualTo("다시 왔어요");
            assertThat(tag.classNames()).containsExactly("tag");
        });

        String css = RenderedCss.withoutComments(RenderedCss.publicPage(mvc));
        assertThat(RenderedCss.declaration(css, ".tag", "white-space")).isEqualTo("nowrap");
        assertThat(RenderedCss.rule(css, ".tag")).doesNotContain("overflow-wrap", "word-break");
        assertThat(RenderedCss.rule(css, ".tag--release").strip().split("\\s*;\\s*"))
                .containsExactlyInAnyOrder("white-space: normal", "overflow-wrap: anywhere");
        assertThat(css.indexOf("\n.tag--release {"))
                .as("같은 우선순위라 .tag 뒤에 있어야 이긴다")
                .isGreaterThan(css.indexOf("\n.tag {"));
        assertThat(css).doesNotContainPattern("\\.tag[^{]*\\{[^}]*text-overflow");
    }

    @Test
    void W9_짧은_소개로_바뀐_다시_돌아온_레포에는_태그가_있고_처음_들어온_레포에는_없다() throws Exception {
        Document doc = render("archive-detail", "small");
        List<RepoCardView> shorts = samples.digestSmall().newRepos().stream()
                .filter(c -> c.kind() == CardKind.SHORT)
                .toList();
        assertThat(shorts).anyMatch(c -> c.entryTag() != null).anyMatch(c -> c.entryTag() == null);
        for (RepoCardView c : shorts) {
            Element li = item(doc, c.anchorId());
            assertThat(li.select(".tag").eachText())
                    .containsExactlyElementsOf(c.entryTag() == null ? List.of() : List.of(c.entryTag()));
            assertThat(li.select("img")).isEmpty();
            if (c.entryTag() != null && c.rankChange() != null) {
                assertThat(li.select(".rank-change + .tag")).hasSize(1);
            }
        }
    }

    @Test
    void W9_빈손인_날은_88px_빈손_얼굴과_안내_두_문장과_계속_있는_레포_10줄이다() throws Exception {
        Document doc = render("archive-detail", "empty-handed");
        Element section = doc.selectFirst(".empty-handed");
        assertThat(section).isNotNull();
        Element face = section.selectFirst("img");
        assertThat(face.attr("src")).isEqualTo("/brand/svg/mole-12-empty.svg");
        assertThat(face.attr("alt")).isEmpty();
        assertThat(face.attr("width")).isEqualTo("88");
        assertThat(face.attr("height")).isEqualTo("88");
        assertThat(section.text()).contains("오늘은 탑10에 새로 들어온 레포가 없어요", "탑10이 어제와 비슷해요. 계속 있는 레포만 아래에 모았어요.");
        assertThat(doc.select("section.digest__new")).isEmpty();
        assertThat(doc.select("section.digest__stay li.rank-item--stay")).hasSize(10);
        assertThat(doc.text()).doesNotContain("오늘은 주울 게 없었어요");
        // 계속 있는 레포 한 줄은 그날 1위여도 보통 칩 (DESIGN §8, gitjoop-docs#257)
        Element first =
                item(doc, samples.digest("empty-handed").stayRepos().getFirst().anchorId());
        assertThat(first.select(".rank-chip").text()).isEqualTo("1위");
        assertThat(doc.select(".rank-chip--lead")).isEmpty();
        assertThat(render("archive-detail", "full").select(".empty-handed")).isEmpty();
    }

    @Test
    void W1_소개_글의_다시_돌아온_레포는_상자_라벨이_그동안_바뀐_점이다() throws Exception {
        assertThat(render("home", "returned").select(".home-story__why h4").text())
                .isEqualTo("그동안 바뀐 점");
        assertThat(render("home", "latest").select(".home-story__why h4").text())
                .isEqualTo("왜 주목받나요?");
    }

    @Test
    void W8_줄의_개수는_countLabel이다() throws Exception {
        Document doc = render("archive-list", "list");
        String text = doc.select("main").text();
        assertThat(text).contains("새 레포 4개", "새 레포 없음");
        for (var month : archives.archiveList().months()) {
            for (var item : month.items()) {
                assertThat(text).contains(item.countLabel());
            }
        }
    }

    @Test
    void W10_소개_기록에_다시_돌아온_안내_줄이_나온다() throws Exception {
        Document doc = render("repo", "repo");
        assertThat(doc.select(".intro-log__line").eachText()).contains("11/10 이후 2번째로 탑10에 돌아왔어요.");
        assertThat(repoPages.repoPage("repo").log()).anyMatch(l -> "11/10 이후 2번째로 탑10에 돌아왔어요.".equals(l.line()));
    }
}
