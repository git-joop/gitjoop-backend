package com.gitjoop.mail.render;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.core.digest.RepoLinks;
import com.gitjoop.core.sample.DigestSamples;
import com.gitjoop.core.theme.ThemeLoader;
import com.gitjoop.core.view.CardKind;
import com.gitjoop.core.view.DigestView;
import com.gitjoop.core.view.MoleFace;
import com.gitjoop.core.view.RepoCardView;
import com.gitjoop.core.view.SiteView;
import com.gitjoop.core.view.StayLineView;
import com.gitjoop.core.view.ThemeView;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.core.io.ClassPathResource;

/**
 * FE-009 수용 기준: 정기·인증 메일의 디자인(DESIGN.md §8·§8.1). 역할 검사는 토큰마다 값이 다른 테마({@link
 * MailTemplatesTest#theme(String)})로, 형식 검사(6자리 색 등)는 실제 {@code theme.yml}로 그린다.
 */
class MailDesignTest {

    static final String BASE = MailTemplatesTest.BASE;
    static final String PNG = BASE + "/brand/png/";
    static final String UNSUBSCRIBE_URL = MailTemplatesTest.UNSUBSCRIBE_URL;
    static final String VERIFY_URL = MailTemplatesTest.VERIFY_URL;
    static final SiteView SITE = MailTemplatesTest.SITE;
    static final ThemeView ROLES = MailTemplatesTest.theme("#a00001");
    static final ThemeView REAL = ThemeLoader.load(new ClassPathResource("theme/theme.yml"));
    static final LocalDate DATE = LocalDate.of(2026, 11, 25);
    static final Pattern FONT_SIZE = Pattern.compile("font-size:\\s*(\\d+)px");
    static final Pattern HASH = Pattern.compile("#[0-9A-Za-z]*");
    static final Map<MoleFace, String> FACE_ALT = Map.of(
            MoleFace.CHEERING,
            "오늘의 1위",
            MoleFace.SURPRISED,
            "처음 들어온 저장소",
            MoleFace.RELIEVED,
            "다시 돌아온 저장소",
            MoleFace.EMPTY_HANDED,
            "오늘은 빈손이에요");

    final MailTemplateRenderer renderer = new MailTemplateRenderer();
    final DigestSamples samples = new DigestSamples(BASE);

    String daily(DigestView digest, ThemeView theme) {
        return renderer.render(
                "mail/daily.html",
                Map.of("digest", digest, "unsubscribeUrl", UNSUBSCRIBE_URL, "site", SITE, "theme", theme));
    }

    String verify(ThemeView theme) {
        return renderer.render("mail/verify.html", Map.of("verifyUrl", VERIFY_URL, "site", SITE, "theme", theme));
    }

    static String c(String token) {
        return ROLES.light().get(token);
    }

    /** DESIGN.md §8.1 "모양"의 style. */
    static String imageStyle(int width, int height, ThemeView theme) {
        return "display:block;border:0;outline:none;text-decoration:none;width:" + width + "px;height:" + height
                + "px;font-family:" + theme.fontMail() + ";font-size:13px;line-height:16px;color:"
                + theme.light().get("text-soft") + ";";
    }

    /** 메일마다 한 장인 땅굴 그림(DESIGN.md §8.1): 640×196, 좁은 화면에서 폭에 맞춰 줄어든다. */
    static Element scene(Document doc, String file, String alt, ThemeView theme) {
        Elements scenes = doc.select("img[src*=scene-mail-]");
        assertThat(scenes).as("땅굴 그림").hasSize(1);
        Element img = scenes.getFirst();
        assertThat(img.attr("src")).isEqualTo(PNG + file + ".png");
        assertThat(img.attr("alt")).isEqualTo(alt);
        assertThat(img.attr("width")).isEqualTo("640");
        assertThat(img.attr("height")).isEqualTo("196");
        assertThat(img.attr("style"))
                .isEqualTo("display:block;border:0;outline:none;text-decoration:none;width:100%;max-width:640px;"
                        + "height:auto;font-family:" + theme.fontMail() + ";font-size:13px;line-height:16px;color:"
                        + theme.light().get("text-soft") + ";");
        return img;
    }

    /** 정기·환영 메일의 글자 링크: 머리의 수신 거부(첫 링크)는 {@code text-soft}, 나머지는 {@code ink-link}, 모두 밑줄. */
    static void assertLinkColors(Document doc) {
        Elements links = doc.select("a");
        assertThat(links).hasSizeGreaterThan(10);
        assertThat(links.getFirst().text()).isEqualTo("수신 거부");
        for (Element a : links) {
            String token = a.equals(links.getFirst()) ? "text-soft" : "ink-link";
            assertThat(a.attr("style")).as(a.text()).contains("color:" + c(token) + ";", "text-decoration:underline;");
        }
    }

    /** 모든 {@code <img>}: {@code {base}/brand/png/…png}, 비지 않은 alt, width·height 속성. svg·data:·cid: 주소 없음. */
    static void assertImagesFollowRules(String html, String base) {
        Elements images = Jsoup.parse(html).select("img");
        for (Element img : images) {
            assertThat(img.attr("src")).startsWith(base + "/brand/png/").endsWith(".png");
            assertThat(img.attr("alt")).as(img.attr("src") + " alt").isNotBlank();
            assertThat(img.hasAttr("width") && img.hasAttr("height"))
                    .as(img.attr("src") + " width·height")
                    .isTrue();
            assertThat(img.hasAttr("srcset")).isFalse();
            assertThat(img.parent().tagName()).as("그림을 링크로 감싸지 않는다").isNotEqualTo("a");
        }
        assertThat(html).doesNotContainPattern("(?i)\\.svg\\b|data:|cid:|background-image");
    }

    /** 순위 표시: 자기 글자가 {@code rankLabel}인 {@code <span>}. */
    static Element chip(Document doc, RepoCardView card) {
        Elements chips = doc.select("span:matchesOwn(^" + card.rankLabel() + "$)");
        assertThat(chips).as(card.rankLabel() + " 칩").hasSize(1);
        return chips.getFirst();
    }

    /** 카드(전체 소개·짧은 소개)의 칸: 순위 줄 표를 품은 바깥 {@code <td>}. */
    static Element item(Document doc, RepoCardView card) {
        return chip(doc, card).closest("table").closest("td");
    }

    /** 계속 있는 레포 한 줄의 칸: 이름 링크({@code githubUrl})가 든 {@code <td>}. */
    static Element stayRow(Document doc, StayLineView line) {
        return doc.selectFirst("a[href=\"" + line.githubUrl() + "\"]").closest("td");
    }

    /** 표정 없는 digest: 새로 들어온 레포의 {@code face}만 null로 바꾼다. */
    static DigestView withoutFaces(DigestView d) {
        List<RepoCardView> cards = d.newRepos().stream()
                .map(c -> new RepoCardView(
                        c.kind(),
                        c.fullName(),
                        c.githubUrl(),
                        c.anchorId(),
                        c.detailUrl(),
                        c.repoLink(),
                        c.rank(),
                        c.rankLabel(),
                        c.rankChange(),
                        c.trend(),
                        null,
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
                d.stayRepos(),
                d.emptyHandedFace(),
                d.archiveUrl(),
                d.pageUrl());
    }

    /** 계속 있는 레포마다 릴리스 태그가 {@code label}인 digest. */
    static DigestView withRelease(DigestView d, String label) {
        List<StayLineView> lines = d.stayRepos().stream()
                .map(l -> new StayLineView(
                        l.fullName(),
                        l.githubUrl(),
                        l.anchorId(),
                        l.detailUrl(),
                        l.repoLink(),
                        l.rank(),
                        l.rankLabel(),
                        l.dayLabel(),
                        l.rankMove(),
                        label,
                        l.title()))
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
                d.newRepos(),
                lines,
                d.emptyHandedFace(),
                d.archiveUrl(),
                d.pageUrl());
    }

    /** 표정이 있는 카드 수(1위만, DEC-43). */
    static int faceCount(DigestView digest) {
        return (int) digest.newRepos().stream().filter(c -> c.face() != null).count();
    }

    /** 10개 모두 전체 소개인 표본: 짧은 소개·계속 있는 레포를 같은 순위의 전체 소개 카드로 바꾼 digest full. */
    static DigestView allFull(DigestView d) {
        RepoCardView model = d.newRepos().getFirst();
        List<RepoCardView> cards = new ArrayList<>();
        for (RepoCardView x : d.newRepos()) {
            cards.add(asFull(model, x, x.fullName(), x.rank(), x.face()));
        }
        for (StayLineView x : d.stayRepos()) {
            cards.add(asFull(model, null, x.fullName(), x.rank(), null));
        }
        cards.sort(Comparator.comparingInt(RepoCardView::rank));
        return new DigestView(
                d.date(),
                d.dateLabel(),
                d.shortDateLabel(),
                d.preview(),
                d.subject(),
                d.preheader(),
                cards.size(),
                d.countLabel(),
                List.copyOf(cards),
                List.of(),
                null,
                d.archiveUrl(),
                d.pageUrl());
    }

    private static RepoCardView asFull(
            RepoCardView model, @Nullable RepoCardView x, String fullName, int rank, @Nullable MoleFace face) {
        if (x != null && x.kind() == CardKind.FULL) {
            return x;
        }
        String anchorId = fullName.replace("/", "--");
        return new RepoCardView(
                CardKind.FULL,
                fullName,
                "https://github.com/" + fullName,
                anchorId,
                model.detailUrl().substring(0, model.detailUrl().indexOf('#') + 1) + anchorId,
                RepoLinks.of(BASE, fullName, DATE),
                rank,
                rank + "위",
                x == null ? null : x.rankChange(),
                x == null ? null : x.trend(),
                face,
                null,
                model.todayStars(),
                model.totalStars(),
                model.ageLabel(),
                model.hook(),
                model.label(),
                model.oneLiner(),
                null,
                model.easyExplanation(),
                model.reason(),
                model.evidenceText(),
                model.detail(),
                model.detailView());
    }

    @Test
    void 정기_메일의_글자_링크는_머리의_수신_거부만_text_soft이고_나머지는_ink_link_색_밑줄이다() {
        Document doc = Jsoup.parse(daily(samples.digestFull(), ROLES));
        assertLinkColors(doc);
        assertThat(doc.html()).doesNotContain(c("accent"));
    }

    @Test
    void 인증_메일의_버튼은_accent_배경에_on_accent_글자이고_주소_링크는_ink_link다() {
        Document doc = Jsoup.parse(verify(ROLES));
        Element button = doc.selectFirst("a:matchesOwn(^구독 확인하러 가기$)");
        assertThat(button).isNotNull();
        assertThat(button.attr("style")).contains("color:" + c("on-accent") + ";", "padding:13px 24px;");
        Element cell = button.parent();
        assertThat(cell.tagName()).isEqualTo("td");
        assertThat(cell.attr("bgcolor")).isEqualTo(c("accent"));
        assertThat(cell.attr("style")).contains("border-radius:12px;", "background-color:" + c("accent") + ";");
        Element address = doc.selectFirst("a:matchesOwn(^" + Pattern.quote(VERIFY_URL) + "$)");
        assertThat(address.attr("style")).contains("color:" + c("ink-link") + ";");
        assertThat(address.attr("href")).isEqualTo(VERIFY_URL);
    }

    @ParameterizedTest
    @ValueSource(strings = {"full", "small"})
    void 일위_표시는_star_배경에_on_star_글자_나머지는_ink_배경에_card_글자이고_모두_테두리_없는_14px_알약이며_숫자는_본문_글꼴이다(String scenario) {
        DigestView digest = samples.digest(scenario);
        Document doc = Jsoup.parse(daily(digest, ROLES));
        String body = "font-family:" + ROLES.fontMail() + ";";
        assertThat(doc.html()).as("고정폭 숫자 없음").doesNotContain(ROLES.fontMailMono());
        for (RepoCardView card : digest.newRepos()) {
            String style = chip(doc, card).attr("style");
            assertThat(style)
                    .as(card.rankLabel() + " 표시")
                    .contains(body, "border-radius:999px;", "padding:4px 12px;", "font-size:14px;", "font-weight:bold;")
                    .doesNotContain("border:");
            if (card.rank() == 1) {
                assertThat(style).contains("background-color:" + c("star") + ";", "color:" + c("on-star") + ";");
            } else {
                assertThat(style)
                        .contains("background-color:" + c("ink") + ";", "color:" + c("card") + ";")
                        .doesNotContain(c("star"));
            }
            Element row = item(doc, card);
            if (card.rankChange() != null) {
                Element change = row.selectFirst("span:matchesOwn(^" + Pattern.quote(card.rankChange()) + "$)");
                assertThat(change.attr("style")).as(card.rankLabel() + " 순위 변화").contains(body);
            }
            Element stars = row.selectFirst("p:matchesOwn(^오늘 )");
            assertThat(stars.attr("style"))
                    .as(card.rankLabel() + " 스타 줄")
                    .contains(body, "font-size:13px;", "color:" + c("text-soft") + ";");
            assertThat(stars.children().eachText())
                    .as(card.rankLabel() + " 스타 수")
                    .containsExactly(card.todayStars(), card.totalStars());
            assertThat(stars.text()).doesNotContain("·").doesNotContain("★");
        }
    }

    @Test
    void 정기_메일은_로고와_졸린_땅굴_그림_인증_메일은_로고와_기본_땅굴_그림으로_시작한다() {
        Document daily = Jsoup.parse(daily(samples.digestFull(), ROLES));
        Element logo = daily.selectFirst("img[src=" + PNG + "logo-horizontal-2x.png]");
        assertThat(logo).isNotNull();
        assertThat(logo.attr("alt")).isEqualTo("깃줍");
        assertThat(logo.attr("width")).isEqualTo("105");
        assertThat(logo.attr("height")).isEqualTo("40");
        assertThat(logo.attr("style")).isEqualTo(imageStyle(105, 40, ROLES));
        Element sleepy = scene(daily, "scene-mail-sleepy", "좋은 아침이에요", ROLES);
        Element head = logo.closest("td[bgcolor]");
        assertThat(head.attr("bgcolor")).isEqualTo(c("sky-read"));
        assertThat(head.select("img")).containsExactly(logo);
        assertThat(daily.select("img").subList(0, 2)).containsExactly(logo, sleepy);

        Document verify = Jsoup.parse(verify(ROLES));
        Element basic = scene(verify, "scene-mail-basic", "반가워요", ROLES);
        assertThat(verify.select("img")).hasSize(2).last().isEqualTo(basic);
        assertThat(verify.select("img")).first().satisfies(img -> {
            assertThat(img.attr("src")).isEqualTo(PNG + "logo-horizontal-2x.png");
            assertThat(img.attr("alt")).isEqualTo("깃줍");
            assertThat(img.attr("style")).isEqualTo(imageStyle(105, 40, ROLES));
            assertThat(img.closest("td[bgcolor]").attr("bgcolor")).isEqualTo(c("sky-read"));
        });
    }

    @ParameterizedTest
    @ValueSource(strings = {"full", "small", "preview"})
    void face가_있는_1위_항목에만_표정이_40px로_있고_나머지_항목과_계속_있는_레포에는_없다(String scenario) {
        DigestView digest = samples.digest(scenario);
        Document doc = Jsoup.parse(daily(digest, ROLES));
        Elements faces = doc.select("img[width=40]");
        assertThat(faces).hasSize(faceCount(digest)).hasSize(1);
        for (StayLineView line : digest.stayRepos()) {
            assertThat(stayRow(doc, line).select("img")).as(line.rankLabel()).isEmpty();
            assertThat(stayRow(doc, line).select("table"))
                    .as("계속 있는 레포 한 줄은 표정 칸 없이 한 칸")
                    .isEmpty();
        }
        for (RepoCardView card : digest.newRepos()) {
            Elements own = item(doc, card).select("img");
            if (card.face() == null) {
                assertThat(own).as(card.rankLabel()).isEmpty();
                continue;
            }
            assertThat(own).as(card.rankLabel()).hasSize(1);
            Element img = own.getFirst();
            assertThat(img.attr("src")).isEqualTo(PNG + card.face().file() + "-80.png");
            assertThat(img.attr("alt")).isEqualTo(FACE_ALT.get(card.face()));
            assertThat(img.attr("width")).isEqualTo("40");
            assertThat(img.attr("height")).isEqualTo("40");
            assertThat(img.attr("style")).isEqualTo(imageStyle(40, 40, ROLES));
            Element cell = img.parent();
            assertThat(cell.attr("width")).isEqualTo("40");
            assertThat(cell.attr("valign")).isEqualTo("middle");
            assertThat(cell.nextElementSibling())
                    .as("순위 표시 칸 바로 왼쪽")
                    .isEqualTo(chip(doc, card).closest("td"));
        }
    }

    @Test
    void digest_full의_1위만_응원_얼굴이고_3위_5위_8위와_계속_있는_레포에는_그림이_없다() {
        DigestView digest = samples.digestFull();
        assertThat(digest.newRepos().get(3).rankChange()).isNull();
        Document doc = Jsoup.parse(daily(digest, ROLES));
        for (RepoCardView card : digest.newRepos()) {
            Elements images = item(doc, card).select("img");
            if (card.rank() != 1) {
                assertThat(images).as(card.rankLabel()).isEmpty();
                continue;
            }
            assertThat(images).hasSize(1);
            assertThat(images.getFirst().attr("src")).isEqualTo(PNG + "mole-09-cheering-80.png");
            assertThat(images.getFirst().attr("alt")).isEqualTo("오늘의 1위");
        }
        RepoCardView line = digest.newRepos().get(3);
        assertThat(line.kind()).isEqualTo(CardKind.SHORT);
        assertThat(item(doc, line).select("img")).isEmpty();
        StayLineView stay = digest.stayRepos().get(2);
        assertThat(stay.rank()).isEqualTo(6);
        assertThat(stayRow(doc, stay).select("img")).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"full", "small", "preview"})
    void 모든_그림이_메일_그림_규칙을_지킨다(String scenario) {
        assertImagesFollowRules(daily(samples.digest(scenario), REAL), BASE);
        assertImagesFollowRules(verify(REAL), BASE);
    }

    @Test
    void 메일_앱이_지우는_요소가_없고_색은_6자리_글자는_13px_이상이다() {
        DigestView full = allFull(samples.digestFull());
        assertThat(full.newRepos())
                .hasSize(10)
                .allSatisfy(card -> assertThat(card.kind()).isEqualTo(CardKind.FULL));
        for (String html : List.of(daily(full, REAL), daily(samples.digestPreview(), REAL), verify(REAL))) {
            assertThat(html).doesNotContainPattern("(?i)<style|<link|<script|<svg|var\\(|@media|box-shadow|gradient");
            Document doc = Jsoup.parse(html);
            for (Element e : doc.getAllElements()) {
                for (String attribute : List.of("style", "bgcolor")) {
                    Matcher hash = HASH.matcher(e.attr(attribute));
                    while (hash.find()) {
                        assertThat(hash.group())
                                .as(e.tagName() + " " + attribute)
                                .matches("#[0-9a-f]{6}");
                    }
                }
                String style = e.attr("style");
                if (style.startsWith("display:none;")) {
                    continue;
                }
                Matcher size = FONT_SIZE.matcher(style);
                while (size.find()) {
                    assertThat(Integer.parseInt(size.group(1)))
                            .as(e.tagName() + " " + style)
                            .isGreaterThanOrEqualTo(13);
                }
            }
        }
        assertThat(daily(full, REAL).getBytes(StandardCharsets.UTF_8).length).isLessThan(102 * 1024);
    }

    @Test
    void 그림을_모두_지워도_순위_hook_이름_oneLiner_수신_거부_링크가_있다() {
        DigestView digest = samples.digestFull();
        Document doc = Jsoup.parse(daily(digest, REAL));
        doc.select("img").remove();
        assertThat(doc.select("img")).isEmpty();
        String text = doc.text();
        for (StayLineView line : digest.stayRepos()) {
            assertThat(text).contains(line.rankLabel(), line.fullName());
        }
        for (RepoCardView card : digest.newRepos()) {
            assertThat(text).contains(card.rankLabel(), card.fullName());
            if (card.hook() != null) {
                assertThat(text).contains(card.hook());
            }
            if (card.oneLiner() != null) {
                assertThat(text).contains(card.oneLiner());
            }
        }
        assertThat(doc.select("a[href=" + UNSUBSCRIBE_URL + "]"))
                .hasSize(2)
                .allSatisfy(a -> assertThat(a.text()).isEqualTo("수신 거부"));
    }

    @Test
    void 본문_판은_테두리_없이_네_모서리_16px에_머리_sky_read_본문_card이고_왜_주목받나요는_story_상자다() {
        Document doc = Jsoup.parse(daily(samples.digestFull(), ROLES));
        Element frame = doc.selectFirst("table[style*=border-radius:16px;]");
        assertThat(frame.attr("style")).doesNotContain("border:");
        assertThat(frame.attr("bgcolor")).isEqualTo(c("card"));
        assertThat(frame.selectFirst("td").attr("bgcolor")).isEqualTo(c("sky-read"));
        assertThat(doc.selectFirst("body").attr("style")).contains("background-color:" + c("mail-page") + ";");
        Elements why = doc.select("strong:matchesOwn(^왜 주목받나요\\?$)");
        assertThat(why).isNotEmpty();
        for (Element label : why) {
            assertThat(label.attr("style")).contains("color:" + c("ink") + ";", "font-size:14px;");
            Element box = label.closest("table");
            assertThat(box.attr("bgcolor")).isEqualTo(c("story"));
            assertThat(box.attr("style")).contains("background-color:" + c("story") + ";", "border-radius:14px;");
            assertThat(box.outerHtml()).doesNotContain("border-left");
        }
        assertThat(doc.text()).doesNotContain("•");
    }

    /** DEC-44, DESIGN.md §8: 선은 항목 사이의 1px card-line뿐이고 구역의 첫 항목 위와 꼬리말 위에는 없다. */
    @ParameterizedTest
    @ValueSource(strings = {"full", "small", "empty-handed"})
    void 구분선은_항목_사이의_1px_card_line뿐이고_짙은_테두리가_없다(String scenario) {
        DigestView digest = samples.digest(scenario);
        Document doc = Jsoup.parse(daily(digest, ROLES));
        List<Element> news =
                digest.newRepos().stream().map(card -> item(doc, card)).toList();
        List<Element> stays =
                digest.stayRepos().stream().map(line -> stayRow(doc, line)).toList();
        for (List<Element> section : List.of(news, stays)) {
            for (Element item : section) {
                assertThat(item.attr("style"))
                        .contains(
                                "border-top:1px solid " + c("card-line") + ";",
                                "border-top-width:" + (item.equals(section.getFirst()) ? "0" : "1px") + ";");
            }
        }
        assertThat(doc.select("[style*=solid]")).hasSize(news.size() + stays.size());
    }

    /** DESIGN.md §8: 항목은 한 칸이고 맨 윗줄이 순위 줄이다. 순위 표시 앞에는 응원 얼굴(1위)만 온다. face가 없으면 그림도 빈 칸도 없다. */
    @Test
    void 항목은_한_칸이고_순위_표시_앞에는_응원_얼굴만_있으며_face가_없으면_빈_자리도_없다() {
        DigestView digest = samples.digestFull();
        Document doc = Jsoup.parse(daily(digest, ROLES));
        for (RepoCardView card : digest.newRepos()) {
            Element item = item(doc, card);
            Element top = item.child(0);
            assertThat(top.tagName()).isEqualTo("table");
            assertThat(top.select("tr")).hasSize(1);
            Elements topCells = top.select("td");
            assertThat(topCells.get(card.face() == null ? 0 : 1).text()).isEqualTo(card.rankLabel());
            assertThat(topCells.getFirst().select("img")).hasSize(card.face() == null ? 0 : 1);
            assertThat(item.text()).startsWith(card.rankLabel());
            assertThat(top.select("a")).isEmpty();
            assertThat(item.select("a[href=" + card.githubUrl() + "]")).hasSize(1);
        }

        DigestView noFace = withoutFaces(digest);
        Document plain = Jsoup.parse(daily(noFace, ROLES));
        assertThat(plain.select("img[width=40]")).isEmpty();
        for (RepoCardView card : noFace.newRepos()) {
            Element top = item(plain, card).child(0);
            int cells = 1 + (card.rankChange() == null ? 0 : 1) + (card.entryTag() == null ? 0 : 1);
            assertThat(top.select("td"))
                    .as(card.rankLabel())
                    .hasSize(cells)
                    .allSatisfy(td -> assertThat(td.text()).isNotBlank());
        }
    }

    /** FE-030: 글자 태그는 tag 배경·on-tag 글자의 알약이고 13px 700이다(DESIGN.md §8 "라벨·번호·태그"). */
    @Test
    void 다시_왔어요_태그는_tag_배경에_on_tag_글자인_알약이다() {
        DigestView digest = samples.digestFull();
        assertThat(digest.newRepos()).anyMatch(card -> card.entryTag() != null);
        Elements tags = Jsoup.parse(daily(digest, ROLES)).select("span:matchesOwn(^다시 왔어요$)");
        assertThat(tags).isNotEmpty();
        for (Element tag : tags) {
            assertThat(tag.attr("style"))
                    .contains(
                            "background-color:" + c("tag") + ";",
                            "color:" + c("on-tag") + ";",
                            "border-radius:999px;",
                            "font-size:13px;",
                            "font-weight:bold;");
        }
    }

    /** FE-050: 릴리스 태그는 길이를 알 수 없어 태그 안에서 줄을 바꾸고, 다시 왔어요 태그는 끊지 않는다. 나머지 모양은 같다. */
    @Test
    void 릴리스_태그는_break_all로_줄을_바꾸고_글자를_줄이지_않으며_다시_왔어요_태그는_nowrap이다() {
        String label = "a1".repeat(75) + " 릴리스";
        DigestView digest = withRelease(samples.digestFull(), label);
        Document doc = Jsoup.parse(daily(digest, ROLES));
        Elements returned = doc.select("span:matchesOwn(^다시 왔어요$)");
        assertThat(returned)
                .isNotEmpty()
                .allSatisfy(tag -> assertThat(tag.attr("style"))
                        .contains("white-space:nowrap;")
                        .doesNotContain("word-break"));
        String releaseStyle = returned.getFirst().attr("style").replace("white-space:nowrap;", "word-break:break-all;");
        for (StayLineView line : digest.stayRepos()) {
            Elements tags = stayRow(doc, line).select("span:matchesOwn( 릴리스$)");
            assertThat(tags.eachText()).as(line.fullName()).containsExactly(label);
            assertThat(tags.getFirst().attr("style"))
                    .isEqualTo(releaseStyle)
                    .contains("word-break:break-all;")
                    .doesNotContain("white-space");
        }
    }

    /** 실제 theme.yml로 그린 메일의 본문 판·버튼·태그 값(DESIGN.md §8, DEC-44). */
    @Test
    void 실제_테마로_그린_메일은_땅굴_값이다() {
        Document doc = Jsoup.parse(daily(samples.digestFull(), REAL));
        Element frame = doc.selectFirst("table[style*=border-radius:16px;]");
        assertThat(frame).isNotNull();
        assertThat(frame.attr("style")).contains("background-color:#ffffff;").doesNotContain("border:");
        assertThat(frame.selectFirst("td").attr("bgcolor")).isEqualTo("#e3f1f4");
        Element tag = doc.selectFirst("span:matchesOwn(^다시 왔어요$)");
        assertThat(tag).isNotNull();
        assertThat(tag.attr("style")).contains("background-color:#ffd8d2;", "color:#8e2f27;", "font-size:13px;");

        Element button = Jsoup.parse(verify(REAL)).selectFirst("a:matchesOwn(^구독 확인하러 가기$)");
        assertThat(button).isNotNull();
        assertThat(button.attr("style")).contains("color:#fffdf9;");
        Element cell = button.parent();
        assertThat(cell.attr("bgcolor")).isEqualTo("#7a4a2e");
        assertThat(cell.attr("style")).contains("border-radius:12px;", "background-color:#7a4a2e;");
    }

    /** FE-048 수용 기준에서 보는 메일 HTML: 정기(보통·새 레포 없는 날·아무것도 없는 날)·환영(digest 있음·없음)·인증. */
    Map<String, String> htmlMails() {
        Map<String, String> mails = new LinkedHashMap<>();
        MailContentRenderer contents = new MailContentRenderer(renderer, SITE, REAL);
        for (String scenario : List.of("full", "small", "preview", "empty-handed")) {
            DigestView digest = samples.digest(scenario);
            mails.put("정기 " + scenario, contents.daily(digest, UNSUBSCRIBE_URL).html());
            mails.put(
                    "환영 " + scenario,
                    contents.welcome(digest, UNSUBSCRIBE_URL, true).html());
        }
        DigestView d = samples.digestFull();
        DigestView empty = new DigestView(
                d.date(),
                d.dateLabel(),
                d.shortDateLabel(),
                d.preview(),
                d.subject(),
                d.preheader(),
                0,
                d.countLabel(),
                List.of(),
                List.of(),
                null,
                d.archiveUrl(),
                d.pageUrl());
        mails.put("정기 empty", contents.daily(empty, UNSUBSCRIBE_URL).html());
        mails.put("환영 digest 없음", contents.welcome(null, UNSUBSCRIBE_URL, false).html());
        mails.put("인증", contents.verification(VERIFY_URL).html());
        return mails;
    }

    static boolean fullWidth(Element table) {
        return table.attr("width").equals("100%") || table.attr("style").contains("width:100%;");
    }

    static boolean singleColumn(Element table) {
        return table.select("> tbody > tr").stream()
                .allMatch(row -> row.childrenSize() == 1 && !row.child(0).hasAttr("colspan"));
    }

    /** FE-048: 하나라도 빠지면 그 표가 띄어쓰기 없는 긴 글자만큼 넓어진다. 나란한 칸이 있는 표와 폭을 정하지 않은 표는 그대로다. */
    @Test
    void 폭_100퍼센트인_한_칸짜리_표는_모두_table_layout_fixed이고_다른_표에는_없다() {
        htmlMails().forEach((name, html) -> {
            Elements tables = Jsoup.parse(html).select("table");
            assertThat(tables.stream().filter(t -> fullWidth(t) && singleColumn(t)))
                    .as(name + ": 바깥 표·640px 표·판을 포함")
                    .hasSizeGreaterThanOrEqualTo(3);
            assertThat(tables)
                    .allSatisfy(t -> assertThat(t.attr("style").contains("table-layout:fixed;"))
                            .as(name + ": " + t.attr("style"))
                            .isEqualTo(fullWidth(t) && singleColumn(t)));
        });
    }

    @Test
    void 긴_글자는_word_wrap으로_끊고_overflow_wrap은_쓰지_않는다() {
        htmlMails().forEach((name, html) -> {
            assertThat(html).as(name).doesNotContain("overflow-wrap", "anywhere");
            assertThat(Jsoup.parse(html).select("[style*=word-break:keep-all]"))
                    .as(name)
                    .isNotEmpty()
                    .allSatisfy(e -> assertThat(e.attr("style")).contains("word-break:keep-all;word-wrap:break-word;"));
        });
    }
}
