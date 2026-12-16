package com.gitjoop.mail.send;

import static com.gitjoop.mail.support.MailTestSupport.BASE_URL;
import static com.gitjoop.mail.support.MailTestSupport.OPERATOR;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.gitjoop.core.archive.ArchiveQueryService;
import com.gitjoop.core.config.GitjoopProperties;
import com.gitjoop.core.port.MailDeliveryException;
import com.gitjoop.core.sample.DigestSamples;
import com.gitjoop.core.sample.SampleCommon;
import com.gitjoop.core.subscription.SubscriberRepository;
import com.gitjoop.core.testsupport.TestGitjoopProperties;
import com.gitjoop.core.theme.ThemeLoader;
import com.gitjoop.core.view.DigestView;
import com.gitjoop.core.view.RepoCardView;
import com.gitjoop.core.view.StayLineView;
import com.gitjoop.mail.render.MailContentRenderer;
import com.gitjoop.mail.render.MailTemplateRenderer;
import com.gitjoop.mail.support.MailTestSupport;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;
import org.springframework.core.io.ClassPathResource;

/**
 * BE-047 수용 기준 (F-042, F-009, DEC-32, 02-architecture.md §4.4·§5.1·§6.4, 04-ui-design.md §4.6·§8.3): 환영 메일의 받는 사람·제목·원클릭
 * 헤더·본문 문장, 미리보기 모드, 실패 계약, 금지 요소와 크기.
 */
class WelcomeMailSenderTest {

    static final String EMAIL = "reader@example.com";
    static final String TOKEN = "unsub-token-1";
    static final LocalDate DATE = SampleCommon.DATE;
    static final String UNSUBSCRIBE_URL = BASE_URL + "/unsubscribe?token=" + TOKEN;
    static final String PREVIEW_SENTENCE = "지금은 준비 기간이라, 정기 메일은 정식 발송이 시작되면 보내드려요.";

    final DigestSamples samples = new DigestSamples(BASE_URL);
    final ArchiveQueryService archive = mock(ArchiveQueryService.class);
    final List<OutgoingMail> sent = new ArrayList<>();
    final MailSender recording = mail -> {
        sent.add(mail);
        return new MailSendResult("msg-1");
    };

    static GitjoopProperties properties(boolean previewMode) {
        Map<String, String> values = TestGitjoopProperties.asMap(TestGitjoopProperties.required());
        values.put("gitjoop.mail.preview-mode", String.valueOf(previewMode));
        return new Binder(new MapConfigurationPropertySource(values))
                .bind("gitjoop", GitjoopProperties.class)
                .get();
    }

    static MailContentRenderer realContents() {
        return new MailContentRenderer(
                new MailTemplateRenderer(),
                MailTestSupport.site(),
                ThemeLoader.load(new ClassPathResource("theme/theme.yml")));
    }

    WelcomeMailSender sender(boolean previewMode, MailSender mailSender) {
        return new WelcomeMailSender(archive, realContents(), mailSender, properties(previewMode));
    }

    OutgoingMail send(boolean previewMode, LocalDate date) {
        sender(previewMode, recording).sendWelcomeMail(EMAIL, TOKEN, date);
        assertThat(sent).hasSize(1);
        return sent.getFirst();
    }

    static int count(String haystack, String needle) {
        int n = 0;
        for (int i = haystack.indexOf(needle); i >= 0; i = haystack.indexOf(needle, i + needle.length())) {
            n++;
        }
        return n;
    }

    static DigestView allFull(DigestView d) {
        List<RepoCardView> full =
                d.newRepos().stream().filter(RepoCardView::full).toList();
        List<RepoCardView> ten = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            ten.add(full.get(i % full.size()));
        }
        return new DigestView(
                d.date(),
                d.dateLabel(),
                d.shortDateLabel(),
                d.preview(),
                d.subject(),
                d.preheader(),
                10,
                d.countLabel(),
                ten,
                List.of(),
                null,
                d.archiveUrl(),
                d.pageUrl());
    }

    @Test
    void 가장_최근_공개된_날이_있으면_그날_탑10과_안내_문장_수신_거부_링크_2곳_원클릭_헤더를_담아_구독자에게_보낸다() {
        DigestView digest = samples.digestFull();
        when(archive.digest(DATE)).thenReturn(Optional.of(digest));

        OutgoingMail mail = send(false, DATE);

        assertThat(mail.to()).isEqualTo(EMAIL);
        assertThat(mail.from()).isEqualTo(TestGitjoopProperties.FROM_ADDRESS_VALUE);
        assertThat(mail.subject()).isEqualTo("[깃줍] 구독을 환영해요");
        assertThat(mail.headers())
                .containsOnly(
                        Map.entry("List-Unsubscribe", "<" + BASE_URL + "/unsubscribe/one-click?token=" + TOKEN + ">"),
                        Map.entry("List-Unsubscribe-Post", "List-Unsubscribe=One-Click"));
        Document html = Jsoup.parse(mail.html());
        String body = html.body().text();
        assertThat(body)
                .contains(digest.newRepos().getFirst().hook())
                .contains("구독해 주셔서 고마워요.")
                .contains("매일 아침 8시(KST)에 아래와 같은 메일이 와요.")
                .contains("아래는 " + digest.dateLabel() + " 메일이에요.")
                .contains(digest.dateLabel() + " 메일을 담았어요. 매일 아침 8시에 이런 메일이 와요.")
                .doesNotContain("첫 메일이 나가면")
                .doesNotContain(PREVIEW_SENTENCE);
        assertThat(html.select("a[href=" + UNSUBSCRIBE_URL + "]")).hasSize(2);
        for (RepoCardView card : digest.newRepos()) {
            assertThat(body).contains(card.fullName());
        }
        for (StayLineView line : digest.stayRepos()) {
            assertThat(body).contains(line.fullName());
        }
        assertThat(html.title()).isEqualTo("[깃줍] 구독을 환영해요");
        assertThat(mail.text())
                .contains(digest.newRepos().getFirst().hook())
                .contains("아래는 " + digest.dateLabel() + " 메일이에요.");
        assertThat(count(mail.text(), UNSUBSCRIBE_URL)).isEqualTo(2);
    }

    @Test
    void 공개된_날이_없으면_탑10_없이_첫_메일_안내를_담고_보관함을_찾지_않는다() {
        OutgoingMail mail = send(false, null);

        verifyNoInteractions(archive);
        String body = Jsoup.parse(mail.html()).body().text();
        assertThat(body)
                .contains("구독해 주셔서 고마워요.")
                .contains("매일 아침 8시(KST)에 GitHub Trending 탑10을 한국어로 보내 드려요.")
                .contains("첫 메일이 나가면 아침 8시에 보내 드릴게요.")
                .contains("매일 아침 8시에 GitHub Trending 탑10을 보내 드려요.")
                .doesNotContain("메일이에요")
                .doesNotContain(samples.digestFull().newRepos().getFirst().hook());
        assertThat(mail.text()).contains("첫 메일이 나가면 아침 8시에 보내 드릴게요.").doesNotContain("메일이에요");
        assertThat(count(mail.html(), "href=\"" + UNSUBSCRIBE_URL + "\"")).isEqualTo(2);
        assertThat(count(mail.text(), UNSUBSCRIBE_URL)).isEqualTo(2);
        assertThat(mail.headers()).containsKeys("List-Unsubscribe", "List-Unsubscribe-Post");
    }

    @Test
    void 날짜가_있어도_보관함에_그날이_없으면_탑10_없이_보낸다() {
        when(archive.digest(DATE)).thenReturn(Optional.empty());

        OutgoingMail mail = send(false, DATE);

        assertThat(Jsoup.parse(mail.html()).body().text()).contains("첫 메일이 나가면 아침 8시에 보내 드릴게요.");
    }

    @Test
    void 미리보기_모드여도_구독자_주소로_가고_준비_기간_문장이_있으며_미리보기_띠는_없다() {
        DigestView previewDay = samples.digestPreview();
        assertThat(previewDay.preview()).isTrue();
        when(archive.digest(DATE)).thenReturn(Optional.of(previewDay));

        OutgoingMail mail = send(true, DATE);

        assertThat(mail.to()).isEqualTo(EMAIL).isNotEqualTo(OPERATOR);
        String body = Jsoup.parse(mail.html()).body().text();
        assertThat(body).contains(PREVIEW_SENTENCE).doesNotContain("미리보기 메일이에요");
        assertThat(mail.text()).contains(PREVIEW_SENTENCE).doesNotContain("미리보기 메일이에요");
    }

    @Test
    void 미리보기_모드여도_공개된_날이_없으면_준비_기간_문장과_첫_메일_안내가_함께_있다() {
        OutgoingMail mail = send(true, null);

        assertThat(mail.to()).isEqualTo(EMAIL);
        assertThat(Jsoup.parse(mail.html()).body().text())
                .contains(PREVIEW_SENTENCE)
                .contains("첫 메일이 나가면 아침 8시에 보내 드릴게요.");
    }

    @Test
    void 미리보기_모드가_아니면_준비_기간_문장이_없다() {
        when(archive.digest(DATE)).thenReturn(Optional.of(samples.digestPreview()));

        OutgoingMail mail = send(false, DATE);

        assertThat(mail.html()).doesNotContain(PREVIEW_SENTENCE).doesNotContain("미리보기 메일이에요");
        assertThat(mail.text()).doesNotContain(PREVIEW_SENTENCE);
    }

    @ParameterizedTest
    @ValueSource(strings = {TOKEN, "a+b/c=d", "토큰 &x"})
    void 원클릭_헤더와_수신_거부_링크는_정기_메일과_같은_값이다(String token) {
        when(archive.digest(DATE)).thenReturn(Optional.of(samples.digestFull()));
        DailyMailService daily =
                new DailyMailService(realContents(), recording, properties(false), mock(SubscriberRepository.class));
        OutgoingMail regular = daily.composeForSubscriber(samples.digestFull(), EMAIL, token);

        sender(false, recording).sendWelcomeMail(EMAIL, token, DATE);
        OutgoingMail welcome = sent.getLast();

        assertThat(welcome.headers()).isEqualTo(regular.headers());
        assertThat(Jsoup.parse(welcome.html()).select("a:contains(수신 거부)").eachAttr("href"))
                .containsExactlyElementsOf(
                        Jsoup.parse(regular.html()).select("a:contains(수신 거부)").eachAttr("href"));
    }

    @Test
    void 발송_실패는_MailDeliveryException으로_감싼다() {
        MailSender failing = mail -> {
            throw new MailSendException("Resend 오류 " + EMAIL);
        };

        assertThatThrownBy(() -> sender(false, failing).sendWelcomeMail(EMAIL, TOKEN, null))
                .isInstanceOf(MailDeliveryException.class)
                .hasCauseInstanceOf(MailSendException.class);
    }

    @Test
    void 보관함_조회_실패도_MailDeliveryException으로_감싸고_보내지_않는다() {
        when(archive.digest(any())).thenThrow(new IllegalStateException("DB 오류"));

        assertThatThrownBy(() -> sender(false, recording).sendWelcomeMail(EMAIL, TOKEN, DATE))
                .isInstanceOf(MailDeliveryException.class)
                .hasCauseInstanceOf(IllegalStateException.class);
        assertThat(sent).isEmpty();
    }

    @Test
    void MailDeliveryException은_그대로_던진다() {
        MailDeliveryException original = new MailDeliveryException("이미 감쌈");
        MailSender failing = mail -> {
            throw original;
        };

        assertThatThrownBy(() -> sender(false, failing).sendWelcomeMail(EMAIL, TOKEN, null))
                .isSameAs(original);
    }

    /** DESIGN.md §8.1: 모든 {@code <img>}는 {@code {base}/brand/png/…png}, 비지 않은 alt, width·height이고 링크로 감싸지 않는다. */
    static void assertImagesFollowRules(String html) {
        Elements images = Jsoup.parse(html).select("img");
        assertThat(images).isNotEmpty();
        for (Element img : images) {
            assertThat(img.attr("src")).startsWith(BASE_URL + "/brand/png/").endsWith(".png");
            assertThat(img.attr("alt")).as(img.attr("src") + " alt").isNotBlank();
            assertThat(img.hasAttr("width") && img.hasAttr("height"))
                    .as(img.attr("src") + " width·height")
                    .isTrue();
            assertThat(img.hasAttr("srcset")).isFalse();
            assertThat(img.parent().tagName()).as("그림을 링크로 감싸지 않는다").isNotEqualTo("a");
        }
        assertThat(html).doesNotContainPattern("(?i)\\.svg\\b|data:|cid:|background-image");
    }

    @Test
    void HTML에_style_link_script_var_media가_없고_탑10이_모두_전체_소개여도_102KB_미만이다() {
        DigestView full = allFull(samples.digestFull());
        assertThat(full.newRepos())
                .hasSize(10)
                .allSatisfy(c -> assertThat(c.full()).isTrue());
        when(archive.digest(DATE)).thenReturn(Optional.of(full));

        for (boolean previewMode : new boolean[] {false, true}) {
            sent.clear();
            String html = send(previewMode, DATE).html();

            assertThat(html)
                    .doesNotContainIgnoringCase("<style")
                    .doesNotContainIgnoringCase("<link")
                    .doesNotContainIgnoringCase("<script")
                    .doesNotContain("var(")
                    .doesNotContain("@media");
            assertImagesFollowRules(html);
            assertThat(html.getBytes(StandardCharsets.UTF_8).length).isLessThan(102 * 1024);
        }
    }
}
