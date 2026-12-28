package com.gitjoop.mail.render;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.core.sample.DigestSamples;
import com.gitjoop.core.view.DigestView;
import com.gitjoop.core.view.RepoCardView;
import com.gitjoop.core.view.RepoLinkView;
import com.gitjoop.core.view.StayLineView;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** FE-045 수용 기준: 정기·환영 메일의 레포마다 레포 상세 링크, 계속 있는 레포의 제목 (F-012, F-042, DEC-50, 04 §4.1~§4.6). */
class RepoLinkMailTest {

    static final String BASE = MailTemplatesTest.BASE;
    static final String LINK_LABELS = "a:matchesOwn(^(자세한 분석 보기|저장소 보기)$)";

    final MailTemplateRenderer renderer = new MailTemplateRenderer();
    final DigestSamples samples = new DigestSamples(BASE);

    /** 한 항목(카드 또는 계속 있는 레포 한 줄)에서 이 테스트가 보는 값. */
    record Item(
            String fullName,
            String githubUrl,
            @Nullable RepoLinkView link,
            @Nullable String title) {}

    static List<Item> items(DigestView d) {
        return Stream.concat(
                        d.newRepos().stream().map(c -> new Item(c.fullName(), c.githubUrl(), c.repoLink(), null)),
                        d.stayRepos().stream().map(l -> new Item(l.fullName(), l.githubUrl(), l.repoLink(), l.title())))
                .toList();
    }

    String render(String mail, String ext, DigestView digest) {
        Map<String, Object> model = new HashMap<>();
        model.put("digest", digest);
        model.put("unsubscribeUrl", MailTemplatesTest.UNSUBSCRIBE_URL);
        model.put("previewMode", false);
        model.put("site", MailTemplatesTest.SITE);
        model.put("theme", MailTemplatesTest.THEME);
        return renderer.render("mail/" + mail + "." + ext, model);
    }

    /** 이름 링크로 찾은 그 항목의 칸. */
    static Element cell(Document doc, Item item) {
        Elements names = doc.select("a[href=\"" + item.githubUrl() + "\"]");
        assertThat(names).as(item.fullName() + " 이름 링크").hasSize(1);
        assertThat(names.getFirst().text()).isEqualTo(item.fullName());
        return names.getFirst().closest("td");
    }

    /** 새로 들어온 레포와 계속 있는 레포 모두의 링크와 제목을 뺀 digest. */
    static DigestView withoutLinksAndTitles(DigestView d) {
        List<RepoCardView> cards = d.newRepos().stream()
                .map(c -> new RepoCardView(
                        c.kind(),
                        c.fullName(),
                        c.githubUrl(),
                        c.anchorId(),
                        c.detailUrl(),
                        null,
                        c.rank(),
                        c.rankLabel(),
                        c.rankChange(),
                        c.trend(),
                        c.face(),
                        c.entryTag(),
                        c.todayStars(),
                        c.totalStars(),
                        c.ageLabel(),
                        c.hook(),
                        c.label(),
                        c.oneLiner(),
                        c.returnNote(),
                        c.easyExplanation(),
                        c.reason(),
                        c.evidenceText(),
                        c.detail(),
                        c.detailView()))
                .toList();
        List<StayLineView> stays = d.stayRepos().stream()
                .map(l -> new StayLineView(
                        l.fullName(),
                        l.githubUrl(),
                        l.anchorId(),
                        l.detailUrl(),
                        null,
                        l.rank(),
                        l.rankLabel(),
                        l.dayLabel(),
                        l.rankMove(),
                        l.releaseLabel(),
                        null))
                .toList();
        return new DigestView(
                d.date(),
                d.dateLabel(),
                d.shortDateLabel(),
                d.preview(),
                d.subject(),
                d.preheader(),
                d.newCount(),
                d.countLabel(),
                cards,
                stays,
                d.emptyHandedFace(),
                d.archiveUrl(),
                d.pageUrl());
    }

    @ParameterizedTest
    @CsvSource({
        "daily,full", "daily,small", "daily,preview", "daily,empty-handed",
        "welcome,full", "welcome,small", "welcome,preview", "welcome,empty-handed"
    })
    void repoLink가_있는_항목마다_그_글자와_주소의_링크가_하나_있고_null인_항목에는_없다(String mail, String scenario) {
        DigestView digest = samples.digest(scenario);
        Document doc = Jsoup.parse(render(mail, "html", digest));
        String text = render(mail, "txt", digest);
        List<Item> items = items(digest);
        long linked = items.stream().filter(i -> i.link() != null).count();
        for (Item item : items) {
            Elements links = cell(doc, item).select(LINK_LABELS);
            if (item.link() == null) {
                assertThat(links).as(item.fullName()).isEmpty();
                assertThat(text).as(item.fullName()).doesNotContain(BASE + "/repos/" + item.fullName());
                continue;
            }
            assertThat(links).as(item.fullName()).hasSize(1);
            assertThat(links.getFirst().text()).isEqualTo(item.link().label());
            assertThat(links.getFirst().attr("href")).isEqualTo(item.link().url());
            String line = item.link().label() + ": " + item.link().url();
            assertThat(text.lines().filter(l -> l.strip().equals(line)))
                    .as(item.fullName())
                    .hasSize(1);
        }
        assertThat(doc.select(LINK_LABELS)).hasSize((int) linked);
        assertThat(text.lines().filter(l -> l.contains(" 보기: " + BASE + "/repos/")))
                .hasSize((int) linked);
    }

    @ParameterizedTest
    @CsvSource({
        "daily,full", "daily,small", "daily,preview", "daily,empty-handed",
        "welcome,full", "welcome,small", "welcome,preview", "welcome,empty-handed"
    })
    void 옛_문구와_날짜별_상세_주소와_화살표가_없고_꼬리말_주소는_그대로다(String mail, String scenario) {
        DigestView digest = samples.digest(scenario);
        String html = render(mail, "html", digest);
        String text = render(mail, "txt", digest);
        for (String out : List.of(html, text)) {
            assertThat(out).doesNotContain("자세히 보기", "/archive/2026-").contains(BASE + "/archive/dates");
        }
        assertThat(Jsoup.parse(html).select("a"))
                .allSatisfy(a -> assertThat(a.text()).doesNotContainPattern("[→›»➜>]"));
    }

    @ParameterizedTest
    @CsvSource({"daily,full", "daily,small", "daily,empty-handed", "welcome,full", "welcome,small"})
    void 계속_있는_레포의_제목은_이름_아래_링크_위의_한_줄이고_null이면_줄이_없다(String mail, String scenario) {
        DigestView digest = samples.digest(scenario);
        Document doc = Jsoup.parse(render(mail, "html", digest));
        List<String> lines = render(mail, "txt", digest).lines().toList();
        for (StayLineView l : digest.stayRepos()) {
            Element cell = cell(doc, new Item(l.fullName(), l.githubUrl(), l.repoLink(), l.title()));
            List<String> below = cell.children().eachText();
            List<String> expected = Stream.of(
                            l.title(),
                            l.repoLink() == null ? null : l.repoLink().label())
                    .filter(s -> s != null)
                    .toList();
            assertThat(below.subList(1, below.size())).as(l.fullName()).isEqualTo(expected);

            int at = lines.indexOf(lines.stream()
                    .filter(s -> s.startsWith(l.rankLabel() + " " + l.fullName() + " " + l.dayLabel()))
                    .findFirst()
                    .orElseThrow());
            List<String> expectedText = Stream.of(
                            l.title(),
                            l.repoLink() == null
                                    ? null
                                    : l.repoLink().label() + ": " + l.repoLink().url())
                    .filter(s -> s != null)
                    .map(s -> "  " + s)
                    .toList();
            assertThat(lines.subList(at + 1, at + 1 + expectedText.size()))
                    .as(l.fullName())
                    .isEqualTo(expectedText);
            if (!l.equals(digest.stayRepos().getLast())) {
                assertThat(lines.get(at + 1 + expectedText.size()))
                        .as(l.fullName() + " 다음 줄은 다음 레포")
                        .matches("[0-9]+위 .*");
            }
        }
    }

    @ParameterizedTest
    @CsvSource({"daily,full", "daily,small", "daily,empty-handed", "welcome,full"})
    void 링크와_제목이_모두_null이면_그_줄만_빠지고_빈_줄과_빈_요소가_남지_않는다(String mail, String scenario) {
        DigestView digest = samples.digest(scenario);
        DigestView bare = withoutLinksAndTitles(digest);

        List<String> dropped = items(digest).stream()
                .flatMap(i -> Stream.of(
                        i.title(),
                        i.link() == null
                                ? null
                                : i.link().label() + ": " + i.link().url()))
                .filter(s -> s != null)
                .toList();
        List<String> expected = render(mail, "txt", digest)
                .lines()
                .filter(l -> !dropped.contains(l.strip()))
                .toList();
        assertThat(render(mail, "txt", bare).lines().toList()).isEqualTo(expected);

        Document doc = Jsoup.parse(render(mail, "html", bare));
        assertThat(doc.select(LINK_LABELS)).isEmpty();
        assertThat(doc.select("p, a, span"))
                .allSatisfy(e -> assertThat(e.text()).isNotBlank());
        for (Item item : items(bare)) {
            assertThat(cell(doc, item).children())
                    .allSatisfy(e -> assertThat(e.text()).isNotBlank());
        }
    }

    /** DESIGN.md §8: 링크는 700 15px ink-link 밑줄, 위 간격은 소개 16px·짧은 소개 8px·계속 있는 레포 4px. 제목은 ink 15px 400, 위 8px. */
    @Test
    void 링크와_제목의_모양은_DESIGN_8과_같다() {
        DigestView digest = samples.digestFull();
        Document doc = Jsoup.parse(render("daily", "html", digest));
        String ink = MailTemplatesTest.THEME.light().get("ink");
        String inkLink = MailTemplatesTest.THEME.light().get("ink-link");
        assertThat(doc.select(LINK_LABELS).stream().map(a -> a.attr("style")).distinct())
                .singleElement()
                .satisfies(style -> assertThat(style)
                        .contains(
                                "font-size:15px;",
                                "font-weight:bold;",
                                "color:" + inkLink + ";",
                                "text-decoration:underline;"));
        assertThat(doc.select(LINK_LABELS).stream()
                        .map(a -> a.parent().attr("style"))
                        .toList())
                .startsWith("margin:16px 0 0 0;", "margin:16px 0 0 0;", "margin:16px 0 0 0;", "margin:8px 0 0 0;")
                .endsWith("margin:4px 0 0 0;")
                .hasSize(10);
        for (StayLineView l : digest.stayRepos()) {
            if (l.title() == null) {
                continue;
            }
            Element title = cell(doc, new Item(l.fullName(), l.githubUrl(), l.repoLink(), l.title()))
                    .child(1);
            assertThat(title.select("a")).isEmpty();
            assertThat(title.attr("style"))
                    .contains("margin:8px 0 0 0;", "font-size:15px;", "font-weight:normal;", "color:" + ink + ";");
        }
    }
}
