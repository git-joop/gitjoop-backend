package com.gitjoop.mail.render;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.core.sample.DigestSamples;
import com.gitjoop.core.view.CardKind;
import com.gitjoop.core.view.DigestView;
import com.gitjoop.core.view.RepoCardView;
import com.gitjoop.core.view.StayLineView;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.Test;

/** FE-027 수용 기준: 정기·환영 메일의 새로 들어온 레포·계속 있는 레포·빈손 안내·글자 태그 (04 §4.1·§4.5·§4.6·§4.7). */
class NewEntriesMailTest {

    static final String BASE = MailTemplatesTest.BASE;
    static final String EMPTY_TITLE = "오늘은 탑10에 새로 들어온 레포가 없어요";
    static final String EMPTY_BODY = "탑10이 어제와 비슷해요. 계속 있는 레포만 아래에 모았어요.";

    final MailTemplateRenderer renderer = new MailTemplateRenderer();
    final DigestSamples samples = new DigestSamples(BASE);

    String render(String template, DigestView digest) {
        Map<String, Object> model = new HashMap<>();
        model.put("digest", digest);
        model.put("unsubscribeUrl", MailTemplatesTest.UNSUBSCRIBE_URL);
        model.put("previewMode", false);
        model.put("site", MailTemplatesTest.SITE);
        model.put("theme", MailTemplatesTest.THEME);
        return renderer.render(template, model);
    }

    static Element stayRow(Document doc, StayLineView l) {
        Element a = doc.selectFirst("a[href=\"" + l.githubUrl() + "\"]");
        assertThat(a).as(l.fullName()).isNotNull();
        return a.closest("td");
    }

    @Test
    void full_메일은_머리말과_새로_들어온_레포_4개와_계속_있는_레포_6줄이_순위순이다() {
        DigestView d = samples.digestFull();
        String html = render("mail/daily.html", d);
        String text = render("mail/daily.txt", d);
        for (String body : List.of(html, text)) {
            assertThat(body).contains("오늘 주운 레포 4개");
            assertThat(body.indexOf("새로 들어온 레포")).isLessThan(body.indexOf("계속 있는 레포"));
            int at = body.indexOf("새로 들어온 레포");
            for (RepoCardView c : d.newRepos()) {
                int next = body.indexOf(c.fullName(), at);
                assertThat(next).as(c.fullName()).isGreaterThan(at);
                at = next;
            }
            assertThat(at).isLessThan(body.indexOf("계속 있는 레포"));
            for (StayLineView l : d.stayRepos()) {
                int next = body.indexOf(l.fullName(), at);
                assertThat(next).as(l.fullName()).isGreaterThan(at);
                at = next;
            }
        }
        assertThat(d.newRepos()).extracting(RepoCardView::rank).containsExactly(1, 3, 5, 8);
        assertThat(d.stayRepos()).hasSize(6);
    }

    @Test
    void 다시_돌아온_카드는_돌아온_안내가_보이고_hook이_없으면_이름_줄이_한_번만_나온다() {
        DigestView d = samples.digestFull();
        String html = render("mail/daily.html", d);
        String text = render("mail/daily.txt", d);
        List<RepoCardView> returned =
                d.newRepos().stream().filter(c -> c.kind() == CardKind.RETURN).toList();
        assertThat(returned).anyMatch(c -> c.hook() == null);
        for (RepoCardView c : returned) {
            assertThat(html).contains(c.returnNote());
            assertThat(text).contains(c.returnNote());
            assertThat(MailTemplatesTest.count(html, ">" + c.fullName() + "</a>"))
                    .as(c.fullName())
                    .isEqualTo(1);
            assertThat(MailTemplatesTest.count(text, "\n" + c.fullName() + " " + c.githubUrl()))
                    .as(c.fullName())
                    .isEqualTo(1);
        }
    }

    @Test
    void 계속_있는_레포_줄은_점으로_이어지고_표정이_없고_이름은_GitHub로_가고_제목과_레포_상세_링크가_이어진다() {
        DigestView d = samples.digestFull();
        Document doc = Jsoup.parse(render("mail/daily.html", d));
        String text = render("mail/daily.txt", d);
        for (StayLineView l : d.stayRepos()) {
            assertThat(l.githubUrl()).isEqualTo("https://github.com/" + l.fullName());
            Element row = stayRow(doc, l);
            assertThat(row.select("img")).isEmpty();
            String meta = l.dayLabel()
                    + (l.rankMove() == null ? "" : " · " + l.rankMove())
                    + (l.releaseLabel() == null ? "" : " · " + l.releaseLabel());
            assertThat(row.text().replace('\u00a0', ' ').replaceAll(" +", " "))
                    .isEqualTo(l.rankLabel() + " " + l.fullName() + " " + meta
                            + (l.title() == null ? "" : " " + l.title())
                            + " " + l.repoLink().label());
            assertThat(text)
                    .contains(l.rankLabel() + " " + l.fullName() + " " + meta
                            + (l.title() == null ? "" : "\n  " + l.title())
                            + "\n  " + l.repoLink().label() + ": "
                            + l.repoLink().url() + "\n");
        }
        assertThat(d.stayRepos())
                .anyMatch(l -> l.title() == null)
                .anyMatch(l -> l.title() != null)
                .anyMatch(l -> l.rankMove() == null)
                .anyMatch(l -> l.releaseLabel() == null)
                .anyMatch(l -> l.releaseLabel() != null);
    }

    @Test
    void 표정_대체_글은_face_그대로이고_face가_없으면_그림이_없으며_다시_돌아온_카드와_짧은_한_줄에_다시_왔어요_태그가_있다() {
        for (DigestView d : List.of(samples.digestFull(), samples.digestSmall())) {
            Document doc = Jsoup.parse(render("mail/daily.html", d));
            String text = render("mail/daily.txt", d);
            for (RepoCardView c : d.newRepos()) {
                Element link = doc.selectFirst("a[href=\"" + c.githubUrl() + "\"]");
                Element row = link.closest("td");
                if (c.face() == null) {
                    assertThat(row.select("img")).as(c.rankLabel()).isEmpty();
                } else {
                    assertThat(row.select("img[alt]").eachAttr("alt"))
                            .contains(c.face().alt());
                    assertThat(c.face().alt()).isNotEqualTo("짧은 소개");
                }
                if (c.entryTag() != null) {
                    assertThat(row.text()).contains(c.entryTag());
                    String afterRank =
                            c.rankLabel() + (c.rankChange() == null ? "" : " " + c.rankChange()) + " " + c.entryTag();
                    assertThat(text).contains("\n" + afterRank);
                } else {
                    assertThat(row.text()).doesNotContain("다시 왔어요");
                }
            }
        }
        List<RepoCardView> smallShorts = samples.digestSmall().newRepos().stream()
                .filter(c -> c.kind() == CardKind.SHORT)
                .toList();
        assertThat(smallShorts).anyMatch(c -> c.entryTag() != null).anyMatch(c -> c.entryTag() == null);
    }

    @Test
    void 빈손인_날은_빈손_그림과_안내_두_문장과_계속_있는_레포_10줄이다() {
        DigestView d = samples.digest("empty-handed");
        String html = render("mail/daily.html", d);
        Document doc = Jsoup.parse(html);
        Element img = doc.selectFirst("img[src=\"" + BASE + "/brand/png/mole-12-empty-wide.png\"]");
        assertThat(img).isNotNull();
        assertThat(img.attr("alt")).isEqualTo("오늘은 빈손이에요");
        assertThat(img.attr("width")).isEqualTo("160");
        assertThat(img.attr("height")).isEqualTo("90");
        assertThat(img.attr("style")).contains("width:160px;height:90px;");
        assertThat(img.closest("table").attr("align")).isEqualTo("center");
        assertThat(img.closest("table").closest("td").attr("align")).isEqualTo("center");
        assertThat(doc.text()).contains(EMPTY_TITLE, EMPTY_BODY).doesNotContain("오늘은 주울 게 없었어요");
        assertThat(doc.select("td").eachText()).doesNotContain("새로 들어온 레포").contains("계속 있는 레포");
        assertThat(d.stayRepos()).hasSize(10);
        for (StayLineView l : d.stayRepos()) {
            assertThat(stayRow(doc, l).select("img")).isEmpty();
        }
        String text = render("mail/daily.txt", d);
        assertThat(text)
                .contains(EMPTY_TITLE + "\n" + EMPTY_BODY, "━━ 계속 있는 레포 ━━")
                .doesNotContain("━━ 새로 들어온 레포 ━━");
        assertThat(MailTemplatesTest.count(text, " 보기: " + BASE + "/repos/")).isEqualTo(10);
        assertThat(render("mail/daily.html", samples.digestFull())).doesNotContain(EMPTY_TITLE, "mole-12-empty");
    }

    @Test
    void 빈손인_날_1위인_계속_있는_레포_줄의_순위_칩은_보통_칩이다() {
        DigestView d = samples.digest("empty-handed");
        Document doc = Jsoup.parse(render("mail/daily.html", d));
        String star = MailTemplatesTest.THEME.light().get("star");
        String ink = MailTemplatesTest.THEME.light().get("ink");
        StayLineView first = d.stayRepos().getFirst();
        assertThat(first.rank()).isEqualTo(1);
        for (StayLineView l : d.stayRepos()) {
            Element chip = stayRow(doc, l).selectFirst("span[style*=border-radius]");
            assertThat(chip).as(l.rankLabel()).isNotNull();
            assertThat(chip.attr("style"))
                    .as(l.rankLabel())
                    .doesNotContain(star)
                    .contains("background-color:" + ink + ";");
        }
        Document full = Jsoup.parse(render("mail/daily.html", samples.digestFull()));
        assertThat(full.select("span[style*=" + star + "]")).isNotEmpty();
    }

    @Test
    void 환영_메일은_안내_3이_그날_메일이고_빈손인_날을_담아도_빈손_안내가_보인다() {
        DigestView d = samples.digest("empty-handed");
        String html = render("mail/welcome.html", d);
        String text = render("mail/welcome.txt", d);
        assertThat(Jsoup.parse(html).text()).contains("아래는 " + d.dateLabel() + " 메일이에요.", EMPTY_TITLE, EMPTY_BODY);
        assertThat(html).contains(BASE + "/brand/png/mole-12-empty-wide.png");
        assertThat(text).contains("아래는 " + d.dateLabel() + " 메일이에요.", EMPTY_TITLE);
    }
}
