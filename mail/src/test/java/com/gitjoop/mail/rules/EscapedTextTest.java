package com.gitjoop.mail.rules;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.core.sample.DigestSamples;
import com.gitjoop.core.theme.ThemeLoader;
import com.gitjoop.core.view.DigestView;
import com.gitjoop.core.view.RepoCardView;
import com.gitjoop.core.view.RepoLinkView;
import com.gitjoop.core.view.SiteView;
import com.gitjoop.core.view.StayLineView;
import com.gitjoop.mail.render.MailContentRenderer;
import com.gitjoop.mail.render.MailTemplateRenderer;
import com.gitjoop.mail.render.RenderedMail;
import com.gitjoop.mail.support.MailTestSupport;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.web.util.HtmlUtils;

/**
 * R-10 이스케이프 시나리오의 정기 메일 HTML과 정기·환영·인증 메일 텍스트 (06-code-rules.md §4 R-10). 카드 한 줄 소개에 표지 글자를 넣은 모델을 이 테스트 안에서 만들어(공용 샘플은
 * 그대로) 실제 렌더러로 그리고, 그 자리의 보이는 글자에 표지 글자가 그대로 있으며 결과 전체에 src 없는 script·on… 속성이 없음을 본다.
 */
class EscapedTextTest {

    static final String MARKER = "<script>gitjoop-r10</script><img src=x onerror=gitjoopR10()>";
    static final String PLAIN = "it's \"R&D\" <b> &amp; &#39;";

    final SiteView site = MailTestSupport.site();
    final DigestSamples samples = new DigestSamples(site.baseUrl());

    static RepoCardView withOneLiner(RepoCardView c, String oneLiner) {
        return new RepoCardView(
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
                c.face(),
                null,
                c.todayStars(),
                c.totalStars(),
                c.ageLabel(),
                c.hook(),
                c.label(),
                oneLiner,
                null,
                c.easyExplanation(),
                c.reason(),
                c.evidenceText(),
                c.detail(),
                c.detailView());
    }

    /** 자리(카드 한 줄 소개 {@code <p>})의 보이는 글자가 표지 글자 그대로이고, 결과 전체에 표지에서 생긴 요소가 없다. */
    static List<String> violations(String name, String html) {
        List<String> out = new ArrayList<>(RenderedMailsTest.escaped(name, html));
        boolean shown =
                Jsoup.parse(html).select("p").stream().map(Element::text).anyMatch(MARKER::equals);
        if (!shown) {
            out.add(RenderedMailsTest.message("R-10", name, "카드 한 줄 소개에 바깥 글자가 글자 그대로 보이지 않습니다", "th:text로 내세요"));
        }
        return out;
    }

    @Test
    void 정기_메일_HTML_카드_한_줄_소개() {
        DigestView d = samples.digestFull();
        List<RepoCardView> cards = new ArrayList<>(d.newRepos());
        cards.set(0, withOneLiner(cards.getFirst(), MARKER));
        DigestView marked = new DigestView(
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
        String html = new MailContentRenderer(
                        new MailTemplateRenderer(), site, ThemeLoader.load(new ClassPathResource("theme/theme.yml")))
                .daily(marked, site.baseUrl() + "/unsubscribe?token=sample")
                .html();

        assertThat(violations("정기 메일 HTML", html)).isEmpty();
    }

    /** 계속 있는 레포의 제목과 레포 상세 링크(글자·주소)에 표지 글자가 들어도 글자·주소 값 그대로다 (FE-045). */
    @Test
    void 정기_메일_HTML_계속_있는_레포의_제목과_레포_상세_링크() {
        DigestView d = samples.digestFull();
        String url = site.baseUrl() + "/repos/o/r?a=1&b=\"" + MARKER;
        RepoLinkView link = new RepoLinkView(MARKER, url);
        List<RepoCardView> cards = new ArrayList<>(d.newRepos());
        cards.set(0, withRepoLink(cards.getFirst(), link));
        cards.set(3, withRepoLink(cards.get(3), link));
        List<StayLineView> stays = new ArrayList<>(d.stayRepos());
        StayLineView l = stays.getFirst();
        stays.set(
                0,
                new StayLineView(
                        l.fullName(),
                        l.githubUrl(),
                        l.anchorId(),
                        l.detailUrl(),
                        link,
                        l.rank(),
                        l.rankLabel(),
                        l.dayLabel(),
                        l.rankMove(),
                        l.releaseLabel(),
                        MARKER));
        DigestView marked = new DigestView(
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
        String html = new MailContentRenderer(
                        new MailTemplateRenderer(), site, ThemeLoader.load(new ClassPathResource("theme/theme.yml")))
                .daily(marked, site.baseUrl() + "/unsubscribe?token=sample")
                .html();

        assertThat(RenderedMailsTest.escaped("정기 메일 HTML", html)).isEmpty();
        List<Element> links = Jsoup.parse(html).select("a").stream()
                .filter(a -> a.text().equals(MARKER))
                .toList();
        assertThat(links)
                .as("전체 소개·짧은 소개·계속 있는 레포")
                .hasSize(3)
                .allSatisfy(a -> assertThat(a.attr("href")).isEqualTo(url));
        assertThat(Jsoup.parse(html).select("p").stream()
                        .filter(p -> p.ownText().equals(MARKER)))
                .as("계속 있는 레포의 제목")
                .hasSize(1);
    }

    static RepoCardView withRepoLink(RepoCardView c, RepoLinkView link) {
        return new RepoCardView(
                c.kind(),
                c.fullName(),
                c.githubUrl(),
                c.anchorId(),
                c.detailUrl(),
                link,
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
                c.detailView());
    }

    /** 새로 들어온 레포의 제목(hook)·한 줄 소개·이유와 계속 있는 레포의 제목을 모두 이 값으로 바꾼 digest. */
    static DigestView withValues(DigestView d, String value) {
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
                        c.face(),
                        c.entryTag(),
                        c.todayStars(),
                        c.totalStars(),
                        c.ageLabel(),
                        value,
                        c.label(),
                        value,
                        c.returnNote(),
                        c.easyExplanation(),
                        value,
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
                        l.repoLink(),
                        l.rank(),
                        l.rankLabel(),
                        l.dayLabel(),
                        l.rankMove(),
                        l.releaseLabel(),
                        value))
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

    RenderedMail mail(String name, DigestView digest, String unsubscribeUrl) {
        MailContentRenderer contents = new MailContentRenderer(
                new MailTemplateRenderer(), site, ThemeLoader.load(new ClassPathResource("theme/theme.yml")));
        return name.equals("daily")
                ? contents.daily(digest, unsubscribeUrl)
                : contents.welcome(digest, unsubscribeUrl, false);
    }

    static Stream<Arguments> 메일과_값() {
        return Stream.of("daily", "welcome")
                .flatMap(mail -> Stream.of(MARKER, PLAIN, "&amp;amp; &lt;b&gt; &nbsp; &#x27; &quot;")
                        .map(value -> Arguments.of(mail, value)));
    }

    /** FE-048: 텍스트 메일에는 넣은 글자 그대로 나가고(덜 되돌리거나 두 번 되돌리면 실패), 같은 모델의 HTML은 이스케이프된 채다. */
    @ParameterizedTest
    @MethodSource("메일과_값")
    void 텍스트_메일은_넣은_글자_그대로이고_같은_모델의_HTML은_이스케이프된다(String name, String value) {
        DigestView digest = withValues(samples.digestFull(), value);
        long intros =
                digest.newRepos().stream().filter(c -> c.full() || c.returned()).count();
        long returned =
                digest.newRepos().stream().filter(RepoCardView::returned).count();
        int stays = digest.stayRepos().size();
        assertThat(returned).as("다시 온 레포").isPositive();
        assertThat(intros).as("처음 온 레포").isGreaterThan(returned);
        assertThat(stays).as("계속 있는 레포").isPositive();

        RenderedMail mail = mail(name, digest, site.baseUrl() + "/unsubscribe?token=sample");

        List<String> lines = mail.text().lines().toList();
        assertThat(lines.stream().filter(value::equals)).as("제목과 한 줄 소개").hasSize((int) intros * 2);
        assertThat(lines.stream().filter(("왜 주목받나요? " + value)::equals))
                .as("이유")
                .hasSize((int) (intros - returned));
        assertThat(lines.stream().filter(("그동안 바뀐 점 " + value)::equals))
                .as("그동안 바뀐 점")
                .hasSize((int) returned);
        assertThat(lines.stream().filter(("  " + value)::equals))
                .as("계속 있는 레포의 제목")
                .hasSize(stays);

        assertThat(RenderedMailsTest.escaped(name, mail.html())).isEmpty();
        String escaped = HtmlUtils.htmlEscape(value);
        assertThat(mail.html()).doesNotContain(">" + value + "<");
        assertThat(mail.html().split(Pattern.quote(">" + escaped + "<"), -1))
                .as("HTML의 이스케이프된 자리")
                .hasSize((int) intros * 3 + stays + 1);
    }

    /** FE-048: 주소의 앰퍼샌드는 텍스트 메일에서 그대로이고, HTML에서는 이스케이프된 같은 주소다. */
    @ParameterizedTest
    @ValueSource(strings = {"daily", "welcome"})
    void 주소의_앰퍼샌드는_텍스트_메일에_그대로_나온다(String name) {
        String unsubscribeUrl = site.baseUrl() + "/unsubscribe?token=a-_1&lt=2&amp=3";
        String repoUrl = site.baseUrl() + "/repos/o/r?date=2026-11-25&b='2'";
        DigestView d = samples.digestFull();
        List<RepoCardView> cards = new ArrayList<>(d.newRepos());
        cards.set(0, withRepoLink(cards.getFirst(), new RepoLinkView("자세한 분석 보기", repoUrl)));
        DigestView linked = new DigestView(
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

        RenderedMail mail = mail(name, linked, unsubscribeUrl);

        assertThat(mail.text().lines().filter(("수신 거부: " + unsubscribeUrl)::equals))
                .hasSize(2);
        assertThat(mail.text().lines()).contains("자세한 분석 보기: " + repoUrl);
        assertThat(mail.html()).doesNotContain(unsubscribeUrl, repoUrl);
        List<String> hrefs = Jsoup.parse(mail.html()).select("a").eachAttr("href");
        assertThat(hrefs).contains(repoUrl);
        assertThat(hrefs.stream().filter(unsubscribeUrl::equals)).hasSize(2);
    }

    @Test
    void 인증_주소의_앰퍼샌드는_텍스트_메일에_그대로_나온다() {
        String verifyUrl = site.baseUrl() + "/subscribe/verify?token=a-_1&lt=2&amp=3";

        RenderedMail mail = MailTestSupport.contents().verification(verifyUrl);

        assertThat(mail.text().lines()).contains(verifyUrl);
        assertThat(mail.html()).doesNotContain(verifyUrl);
        assertThat(Jsoup.parse(mail.html()).select("a").eachAttr("href")).containsExactly(verifyUrl, verifyUrl);
    }

    /** 어긴 예시(06 §6-3): 표지 글자가 이스케이프되지 않은 메일 HTML은 R-10 메시지로 실패한다. */
    @Test
    void 어긴_예시_표지_글자가_그대로_든_HTML은_실패한다() {
        assertThat(violations("mail/example", "<html lang=\"ko\"><body><p>" + MARKER + "</p></body></html>"))
                .isNotEmpty()
                .allSatisfy(v ->
                        assertThat(v).startsWith("[R-10] mail/example: ").endsWith("(design/06-code-rules.md R-10)"))
                .anySatisfy(v -> assertThat(v).contains("<script>가 생겼습니다"))
                .anySatisfy(v -> assertThat(v).contains("<img onerror>가 생겼습니다"));
    }
}
