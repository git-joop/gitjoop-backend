package com.gitjoop.mail.render;

import static com.gitjoop.mail.support.MailTestSupport.BASE_URL;
import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.core.sample.DigestSamples;
import com.gitjoop.core.view.DigestView;
import com.gitjoop.mail.support.MailTestSupport;
import org.jsoup.Jsoup;
import org.junit.jupiter.api.Test;

/** BE-071 수용 기준 (gitjoop-docs#195): 정기·환영 메일 꼬리말 "지난 메일 모아 보기" 링크가 html·txt 모두 {@code {base}/archive/dates}다. */
class ArchiveDatesLinkTest {

    private static final String DATES = BASE_URL + "/archive/dates";

    private final DigestSamples samples = new DigestSamples(BASE_URL);
    private final MailContentRenderer contents = MailTestSupport.contents();

    private static String htmlLink(String html) {
        return Jsoup.parse(html).selectFirst("a:matchesOwn(^지난 메일 모아 보기)").attr("href");
    }

    @Test
    void 정기_메일() {
        RenderedMail mail = contents.daily(samples.digestFull(), BASE_URL + "/unsubscribe?token=t");

        assertThat(htmlLink(mail.html())).isEqualTo(DATES);
        assertThat(mail.text()).contains("지난 메일 모아 보기 → " + DATES + "\n");
    }

    @Test
    void 환영_메일은_담을_날이_있든_없든() {
        for (var digest : new DigestView[] {samples.digestFull(), null}) {
            RenderedMail mail = contents.welcome(digest, BASE_URL + "/unsubscribe?token=t", false);

            assertThat(htmlLink(mail.html())).isEqualTo(DATES);
            assertThat(mail.text()).contains("지난 메일 모아 보기 → " + DATES + "\n");
        }
    }
}
