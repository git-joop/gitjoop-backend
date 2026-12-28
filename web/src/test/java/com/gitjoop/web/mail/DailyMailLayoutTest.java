package com.gitjoop.web.mail;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.core.sample.DigestSamples;
import com.gitjoop.core.view.CardKind;
import com.gitjoop.core.view.DigestView;
import com.gitjoop.core.view.RepoCardView;
import com.gitjoop.core.view.SiteView;
import com.gitjoop.core.view.ThemeView;
import com.gitjoop.mail.render.MailContentRenderer;
import com.gitjoop.mail.render.MailTemplateRenderer;
import com.gitjoop.mail.render.RenderedMail;
import com.gitjoop.web.WebSliceTest;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * FE-014 C-5 ①: 메일 템플릿 주석이 말하던 모양을 실제 발송 렌더러({@link MailContentRenderer})로 그려 확인한다
 * (04-ui-design.md §4.1·§4.2, DESIGN.md §2).
 */
@WebSliceTest
class DailyMailLayoutTest {

    @Autowired
    MailTemplateRenderer templateRenderer;

    @Autowired
    SiteView site;

    @Autowired
    ThemeView theme;

    final DigestSamples samples = new DigestSamples("https://gitjoop.test");

    RenderedMail daily(DigestView digest) {
        return new MailContentRenderer(templateRenderer, site, theme).daily(digest, "https://gitjoop.test/u");
    }

    static DigestView empty(DigestView d) {
        return new DigestView(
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
    }

    @Test
    void 본문_표는_640px이고_좁은_화면에서는_폭을_다_쓴다() {
        Document html = Jsoup.parse(daily(samples.digestFull()).html());
        Element body = html.selectFirst("table[width=640]");
        assertThat(body).isNotNull();
        assertThat(body.attr("style")).contains("width:100%;max-width:640px;");
    }

    @Test
    void 레포가_없는_날은_빈_상태_문구이고_탑10_섹션이_없다() {
        RenderedMail mail = daily(empty(samples.digestFull()));
        assertThat(mail.html())
                .contains("오늘은 주울 게 없었어요")
                .doesNotContain("새로 들어온 저장소")
                .doesNotContain("계속 있는 저장소");
        assertThat(mail.text())
                .contains("오늘은 주울 게 없었어요")
                .doesNotContain("새로 들어온 저장소")
                .doesNotContain("계속 있는 저장소");
        assertThat(daily(samples.digestFull()).html()).doesNotContain("오늘은 주울 게 없었어요");
    }

    @Test
    void 섹션_제목은_이모지_없는_새로_들어온_레포와_계속_있는_레포다() {
        Document html = Jsoup.parse(daily(samples.digestFull()).html());
        List<String> titles = html.select("td").stream()
                .filter(td -> td.ownText().contains("탑10") || td.ownText().endsWith("저장소"))
                .map(Element::ownText)
                .toList();
        assertThat(titles).containsExactly("새로 들어온 저장소", "계속 있는 저장소");
    }

    @Test
    void 전체_카드는_hook이_제목이고_레포_이름은_그_아래이며_별_줄은_오늘_총_나이_순이다() {
        DigestView digest = samples.digestFull();
        RepoCardView card = digest.newRepos().stream()
                .filter(c -> c.kind() == CardKind.FULL && c.hook() != null && c.ageLabel() != null)
                .findFirst()
                .orElseThrow();
        Document html = Jsoup.parse(daily(digest).html());
        Element hook = html.select("p").stream()
                .filter(p -> p.ownText().equals(card.hook()))
                .findFirst()
                .orElseThrow();
        Element name = hook.nextElementSibling();
        assertThat(name).isNotNull();
        assertThat(name.text()).isEqualTo(card.fullName());
        assertThat(hook.attr("style")).contains("font-size:22px;", "font-weight:bold;");
        assertThat(name.attr("style")).contains("font-size:15px;");
        Element stars = name.nextElementSibling();
        assertThat(stars).isNotNull();
        assertThat(stars.text().replace("\u00a0", ""))
                .isEqualTo("오늘 " + card.todayStars() + " 총 " + card.totalStars() + " " + card.ageLabel());
    }

    @Test
    void 메일_템플릿이_쓰는_테마_토큰은_theme_yml에_모두_있다() throws IOException {
        Set<String> used = new TreeSet<>();
        for (String path : List.of(
                "templates/mail/daily.html", "templates/mail/fragments/cards.html", "templates/mail/verify.html")) {
            Matcher m = Pattern.compile("theme\\.light\\['([a-z-]+)'\\]").matcher(classpath(path));
            while (m.find()) {
                used.add(m.group(1));
            }
        }
        assertThat(used).isNotEmpty().contains("mail-page", "ink", "accent");
        assertThat(theme.light().keySet()).containsAll(used);
    }

    static String classpath(String path) throws IOException {
        try (InputStream in = DailyMailLayoutTest.class.getClassLoader().getResourceAsStream(path)) {
            assertThat(in).as(path).isNotNull();
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
