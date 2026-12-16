package com.gitjoop.mail.rules;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.core.sample.DigestSamples;
import com.gitjoop.core.theme.ThemeLoader;
import com.gitjoop.core.view.DigestView;
import com.gitjoop.core.view.RepoCardView;
import com.gitjoop.core.view.SiteView;
import com.gitjoop.mail.render.MailContentRenderer;
import com.gitjoop.mail.render.MailTemplateRenderer;
import com.gitjoop.mail.support.MailTestSupport;
import java.util.ArrayList;
import java.util.List;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

/**
 * R-10 이스케이프 시나리오의 정기 메일 HTML (06-code-rules.md §4 R-10). 카드 한 줄 소개에 표지 글자를 넣은 모델을 이 테스트 안에서 만들어(공용 샘플은
 * 그대로) 실제 렌더러로 그리고, 그 자리의 보이는 글자에 표지 글자가 그대로 있으며 결과 전체에 src 없는 script·on… 속성이 없음을 본다.
 */
class EscapedTextTest {

    static final String MARKER = "<script>gitjoop-r10</script><img src=x onerror=gitjoopR10()>";

    final SiteView site = MailTestSupport.site();
    final DigestSamples samples = new DigestSamples(site.baseUrl());

    static RepoCardView withOneLiner(RepoCardView c, String oneLiner) {
        return new RepoCardView(
                c.kind(),
                c.fullName(),
                c.githubUrl(),
                c.anchorId(),
                c.detailUrl(),
                c.repoPageUrl(),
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
        List<RepoCardView> cards = new ArrayList<>(d.top10());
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
                d.newRepos(),
                d.stayRepos(),
                d.emptyHandedFace(),
                d.archiveUrl(),
                d.pageUrl(),
                d.totalCount(),
                cards);
        String html = new MailContentRenderer(
                        new MailTemplateRenderer(), site, ThemeLoader.load(new ClassPathResource("theme/theme.yml")))
                .daily(marked, site.baseUrl() + "/unsubscribe?token=sample")
                .html();

        assertThat(violations("정기 메일 HTML", html)).isEmpty();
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
