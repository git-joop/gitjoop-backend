package com.gitjoop.mail.send;

import static com.gitjoop.mail.support.MailTestSupport.BASE_URL;
import static com.gitjoop.mail.support.MailTestSupport.OPERATOR;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.gitjoop.core.sample.DigestSamples;
import com.gitjoop.core.subscription.Subscriber;
import com.gitjoop.core.subscription.SubscriberRepository;
import com.gitjoop.core.view.DigestView;
import com.gitjoop.mail.support.MailTestSupport;
import java.time.Instant;
import java.util.Iterator;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;

/** 수용 기준: 미리보기 메일의 수신 거부 토큰은 어떤 구독자 토큰과도 같지 않다. */
class DailyMailServiceTest {

    private final DigestView preview = new DigestSamples(BASE_URL).digestPreview();
    private final SubscriberRepository subscribers = mock(SubscriberRepository.class);
    private final MailSender unused = mail -> {
        throw new AssertionError("compose만 확인한다");
    };

    private DailyMailService service(Supplier<String> generator) {
        return new DailyMailService(
                MailTestSupport.contents(), unused, MailTestSupport.properties(), subscribers, generator);
    }

    private static String tokenOf(OutgoingMail mail) {
        String header = mail.headers().get(DailyMailService.LIST_UNSUBSCRIBE);
        String prefix = "<" + BASE_URL + "/unsubscribe/one-click?token=";
        assertThat(header).startsWith(prefix).endsWith(">");
        return header.substring(prefix.length(), header.length() - 1);
    }

    @Test
    void 미리보기_토큰은_구독자_토큰과_겹치면_다시_만든다() {
        when(subscribers.findByUnsubscribeToken(anyString())).thenReturn(Optional.empty());
        when(subscribers.findByUnsubscribeToken("taken"))
                .thenReturn(Optional.of(new Subscriber("a@example.com", "taken", Instant.EPOCH)));
        Iterator<String> candidates = List.of("taken", "fresh").iterator();

        OutgoingMail mail = service(candidates::next).composePreview(preview);

        assertThat(tokenOf(mail)).isEqualTo("fresh");
        assertThat(mail.to()).isEqualTo(OPERATOR);
    }

    @Test
    void 미리보기_토큰은_어떤_구독자_토큰과도_같지_않다() {
        Set<String> subscriberTokens = Set.of("sub-token-1", "sub-token-2", "preview-x");
        when(subscribers.findByUnsubscribeToken(anyString()))
                .thenAnswer(inv -> subscriberTokens.contains(inv.<String>getArgument(0))
                        ? Optional.of(new Subscriber("a@example.com", inv.getArgument(0), Instant.EPOCH))
                        : Optional.empty());
        DailyMailService service =
                new DailyMailService(MailTestSupport.contents(), unused, MailTestSupport.properties(), subscribers);

        OutgoingMail first = service.composePreview(preview);
        OutgoingMail second = service.composePreview(preview);

        assertThat(tokenOf(first)).startsWith("preview-").isNotIn(subscriberTokens);
        assertThat(tokenOf(second)).isNotEqualTo(tokenOf(first));
    }

    @Test
    void 겹치지_않는_토큰을_만들지_못하면_보내지_않는다() {
        when(subscribers.findByUnsubscribeToken(anyString()))
                .thenReturn(Optional.of(new Subscriber("a@example.com", "same", Instant.EPOCH)));

        assertThatThrownBy(() -> service(() -> "same").composePreview(preview))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void 구독자_메일은_그_구독자의_토큰으로_링크와_헤더를_만든다() {
        OutgoingMail mail = service(() -> "unused").composeForSubscriber(preview, "reader@example.com", "a+b/c");

        assertThat(mail.to()).isEqualTo("reader@example.com");
        assertThat(tokenOf(mail)).isEqualTo("a%2Bb%2Fc"); // 주소에 넣을 때 인코딩
        assertThat(mail.headers()).containsEntry(DailyMailService.LIST_UNSUBSCRIBE_POST, "List-Unsubscribe=One-Click");
    }
}
