package com.gitjoop.core.view;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.core.config.RunEnvironment;
import com.gitjoop.core.theme.ThemeLoader;
import com.gitjoop.core.view.admin.AdminAnalysisInputView;
import com.gitjoop.core.view.admin.AdminHeaderView;
import com.gitjoop.core.view.admin.AdminRunDetailView;
import com.gitjoop.core.view.admin.AdminRunListView;
import com.gitjoop.core.view.admin.AdminRunRowView;
import java.time.LocalDate;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.core.io.ClassPathResource;

/** BE-052: 템플릿이 하던 판정·계산을 화면 데이터가 값으로 준다 (06-code-rules.md FS-1). */
class ViewFlagsTest {

    private static final LocalDate DATE = LocalDate.of(2026, 12, 3);

    @Nested
    class 레포_카드 {

        @Test
        void full은_FULL일_때만_참() {
            assertThat(card(CardKind.FULL, null).full()).isTrue();
            assertThat(card(CardKind.SHORT, null).full()).isFalse();
        }

        @ParameterizedTest
        @CsvSource({"FULL, 1, true", "SHORT, 1, true", "FULL, 2, false", "SHORT, 2, false", "FULL, 10, false"})
        void lead는_1위일_때만_참(CardKind kind, int rank, boolean expected) {
            assertThat(card(kind, null, rank).lead()).isEqualTo(expected);
        }

        @ParameterizedTest
        @CsvSource({"UP, rank-change--up", "DOWN, rank-change--down", "SAME, rank-change--same"})
        void trendClass는_추세별_클래스(RankTrend trend, String expected) {
            assertThat(card(CardKind.FULL, trend).trendClass()).isEqualTo(expected);
        }

        @Test
        void trendClass는_추세가_없으면_null() {
            assertThat(card(CardKind.FULL, null).trendClass()).isNull();
        }

        @ParameterizedTest
        @CsvSource({"UP, up", "DOWN, down", "SAME, text-soft"})
        void trendToken은_추세별_테마_토큰(RankTrend trend, String expected) {
            assertThat(card(CardKind.SHORT, trend).trendToken()).isEqualTo(expected);
        }

        @Test
        void trendToken은_추세가_없으면_text_soft() {
            assertThat(card(CardKind.SHORT, null).trendToken()).isEqualTo("text-soft");
        }

        @ParameterizedTest
        @EnumSource(RankTrend.class)
        void trendToken은_테마에_있는_토큰_이름(RankTrend trend) {
            assertThat(List.of("up", "down", "text-soft"))
                    .contains(card(CardKind.FULL, trend).trendToken());
        }
    }

    /** BE-103 (02 §6.3 목차 이름과 쉬운 설명 문단). */
    @Nested
    class 목차와_쉬운_설명 {

        @Test
        void contentsLabel은_label이고_없으면_레포_이름() {
            assertThat(card("말로 만드는 편집기", null, null).contentsLabel()).isEqualTo("말로 만드는 편집기");
            assertThat(card(null, null, null).contentsLabel()).isEqualTo("owner/name");
        }

        /** FE-035 (gitjoop-docs#314): 레포 이름에서 name만 굵게 그리려고 나눈다. */
        @Test
        void owner와_name은_fullName을_빗금에서_나눈_값() {
            RepoCardView card = named("openai/plugins");
            assertThat(card.owner()).isEqualTo("openai");
            assertThat(card.name()).isEqualTo("plugins");
        }

        static Stream<Arguments> easy() {
            return Stream.of(
                    Arguments.of("가\n\n나", List.of("가", "나")),
                    Arguments.of("가\n \n\n나\n", List.of("가", "나")),
                    Arguments.of("가\r\n\r\n나", List.of("가", "나")),
                    Arguments.of("\n\n가", List.of("가")),
                    Arguments.of("가", List.of("가")),
                    Arguments.of("가\n나", List.of("가\n나")),
                    Arguments.of(null, List.of()));
        }

        @ParameterizedTest
        @MethodSource("easy")
        void easyParagraphs는_빈_줄에서_나누고_빈_조각을_버린다(String easy, List<String> expected) {
            assertThat(card(null, null, easy).easyParagraphs()).isEqualTo(expected);
        }

        @Test
        void showOneLiner는_한_문장이_있고_쉬운_설명이_없을_때만_참() {
            assertThat(card(null, "한 문장", null).showOneLiner()).isTrue();
            assertThat(card(null, "한 문장", "쉽게").showOneLiner()).isFalse();
            assertThat(card(null, null, null).showOneLiner()).isFalse();
        }

        private static RepoCardView named(String fullName) {
            return new RepoCardView(
                    CardKind.SHORT,
                    fullName,
                    "https://github.com/" + fullName,
                    fullName.replace("/", "--"),
                    "https://gitjoop.example/archive/2026-12-03",
                    null,
                    1,
                    "1위",
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null);
        }

        private static RepoCardView card(String label, String oneLiner, String easy) {
            return ViewFlagsTest.card(CardKind.FULL, null, 1, label, oneLiner, easy, null);
        }
    }

    @Nested
    class 다이제스트 {

        @Test
        void hasContents는_새로_들어온_레포가_2개_이상일_때만_참이고_계속_있는_레포는_세지_않는다() {
            StayLineView stay = new StayLineView(
                    "o/stay", "https://github.com/o/stay", "o--stay", "/d", null, 2, "2위", "2일째", null, null, null);
            RepoCardView full = card(CardKind.FULL, null, 1);
            RepoCardView shortCard = card(CardKind.SHORT, null, 3);

            assertThat(digest(List.of(), List.of(stay, stay)).hasContents()).isFalse();
            assertThat(digest(List.of(full), List.of(stay, stay)).hasContents()).isFalse();
            assertThat(digest(List.of(full, shortCard), List.of()).hasContents())
                    .isTrue();
        }

        @Test
        void empty는_실린_레포가_0개일_때만_참() {
            assertThat(digest(0).empty()).isTrue();
            assertThat(digest(1).empty()).isFalse();
            assertThat(digest(10).empty()).isFalse();
        }
    }

    @Nested
    class 테마 {

        static Stream<Arguments> fonts() {
            return Stream.of(
                    Arguments.of("Pretendard, -apple-system, sans-serif", "Pretendard"),
                    Arguments.of("  Noto Sans KR  ,sans-serif", "Noto Sans KR"),
                    Arguments.of("'Pretendard Variable', sans-serif", "'Pretendard Variable'"),
                    Arguments.of("Pretendard", "Pretendard"),
                    Arguments.of("  Pretendard  ", "Pretendard"));
        }

        @ParameterizedTest
        @MethodSource("fonts")
        void webFace는_fontWeb의_맨_앞_글꼴을_공백_없이(String fontWeb, String expected) {
            assertThat(theme(fontWeb).webFace()).isEqualTo(expected);
        }

        @Test
        void webFace는_fontWeb이_없으면_null() {
            assertThat(theme(null).webFace()).isNull();
        }

        @ParameterizedTest
        @MethodSource("fonts")
        void displayFace는_fontDisplay의_맨_앞_글꼴을_공백_없이(String fontDisplay, String expected) {
            assertThat(theme(null, fontDisplay, null).displayFace()).isEqualTo(expected);
        }

        @Test
        void displayFace는_fontDisplay가_없으면_null() {
            assertThat(theme(null, null, null).displayFace()).isNull();
        }

        @ParameterizedTest
        @MethodSource("fonts")
        void monoFace는_fontMono의_맨_앞_글꼴을_공백_없이(String fontMono, String expected) {
            assertThat(theme(null, null, fontMono).monoFace()).isEqualTo(expected);
        }

        @Test
        void monoFace는_fontMono가_없으면_null() {
            assertThat(theme(null, null, null).monoFace()).isNull();
        }

        @Test
        void theme_yml의_큰_제목은_Jua_고정폭은_JetBrains_Mono() {
            ThemeView theme = ThemeLoader.load(new ClassPathResource("theme/theme.yml"));
            assertThat(theme.displayFace()).isEqualTo("Jua");
            assertThat(theme.monoFace()).isEqualTo("'JetBrains Mono'");
        }
    }

    @Nested
    class 구독_폼 {

        @Test
        void 기존_2인자_생성자와_blank는_오류가_없다() {
            assertThat(new SubscribeForm("me@example.com", true).errors()).isEmpty();
            assertThat(SubscribeForm.blank().errors()).isEmpty();
            assertThat(SubscribeForm.blank().emailError()).isFalse();
            assertThat(SubscribeForm.blank().consentError()).isFalse();
        }

        @Test
        void 오류가_null이면_빈_오류() {
            assertThat(new SubscribeForm("", false, null).errors()).isEmpty();
        }

        @ParameterizedTest
        @CsvSource({
            "INVALID_EMAIL, true, false",
            "CONSENT_REQUIRED, false, true",
        })
        void 오류_하나면_그_종류만_참(SubscribeError error, boolean emailError, boolean consentError) {
            SubscribeForm form = new SubscribeForm("x", false, Set.of(error));
            assertThat(form.emailError()).isEqualTo(emailError);
            assertThat(form.consentError()).isEqualTo(consentError);
        }

        @Test
        void 오류_둘이면_둘_다_참() {
            SubscribeForm form = new SubscribeForm(
                    "bad", false, Set.of(SubscribeError.INVALID_EMAIL, SubscribeError.CONSENT_REQUIRED));
            assertThat(form.emailError()).isTrue();
            assertThat(form.consentError()).isTrue();
        }

        @Test
        void 오류는_바꿀_수_없는_사본() {
            EnumSet<SubscribeError> source = EnumSet.of(SubscribeError.INVALID_EMAIL);
            SubscribeForm form = new SubscribeForm("x", true, source);
            source.add(SubscribeError.CONSENT_REQUIRED);
            assertThat(form.consentError()).isFalse();
        }
    }

    /** BE-148: 문구는 04-ui-design.md §7.10, 모양은 02 §6.3. */
    @Nested
    class 문의_폼 {

        @Test
        void 빈_폼은_오류_신고가_골라져_있고_내용과_오류가_없다() {
            InquiryForm form = InquiryForm.blank();
            assertThat(form.kinds())
                    .containsExactly(
                            new InquiryKindView("bug", "오류 신고", "어느 화면에서 무엇이 이상했는지 적어 주세요.", true),
                            new InquiryKindView("opinion", "의견", "있으면 좋겠는 기능이나 아쉬운 점을 적어 주세요.", false),
                            new InquiryKindView("other", "기타", "하고 싶은 말을 적어 주세요.", false));
            assertThat(form.placeholder()).isEqualTo("어느 화면에서 무엇이 이상했는지 적어 주세요.");
            assertThat(form.content()).isEmpty();
            assertThat(form.error()).isNull();
            assertThat(form.contentError() || form.limitError()).isFalse();
        }

        @ParameterizedTest
        @EnumSource(InquiryKind.class)
        void 고른_종류_하나만_골라져_있고_안내_글이_그_종류를_따른다(InquiryKind kind) {
            InquiryForm form = InquiryForm.of(kind, "글", null);
            assertThat(form.kinds())
                    .filteredOn(InquiryKindView::checked)
                    .extracting(InquiryKindView::value)
                    .containsExactly(kind.value());
            assertThat(form.placeholder()).isEqualTo(kind.placeholder());
        }

        @ParameterizedTest
        @CsvSource({
            "EMPTY, true, false, false, true",
            "TOO_LONG, false, true, false, true",
            "LIMIT, false, false, true, false"
        })
        void 오류는_그_종류만_참이고_내용_오류는_앞의_둘이다(
                InquiryError error, boolean empty, boolean tooLong, boolean limit, boolean content) {
            InquiryForm form = InquiryForm.of(InquiryKind.BUG, "글", error);
            assertThat(form.emptyError()).isEqualTo(empty);
            assertThat(form.tooLongError()).isEqualTo(tooLong);
            assertThat(form.limitError()).isEqualTo(limit);
            assertThat(form.contentError()).isEqualTo(content);
        }
    }

    @Nested
    class 관리_화면 {

        @ParameterizedTest // FE-013, gitjoop-docs#139
        @CsvSource({"PRODUCTION, env-band--production", "DEVELOPMENT, env-band--development", "LOCAL, env-band--local"})
        void bandClass는_실행_환경별_띠_클래스(RunEnvironment environment, String expected) {
            assertThat(new AdminHeaderView(
                                    environment, environment.label(), environment == RunEnvironment.PRODUCTION, null)
                            .bandClass())
                    .isEqualTo(expected);
        }

        @Test
        void hasRunning은_도는_행이_하나라도_있으면_참() {
            assertThat(new AdminRunListView(List.of(row(false), row(true)), "2026-12-03").hasRunning())
                    .isTrue();
            assertThat(new AdminRunListView(List.of(row(false), row(false)), "2026-12-03").hasRunning())
                    .isFalse();
            assertThat(new AdminRunListView(List.of(), "2026-12-03").hasRunning())
                    .isFalse();
        }

        @ParameterizedTest
        @CsvSource({"sys, user, true", "sys, , true", ", user, true", ", , false"})
        void hasPrompt는_시스템이나_사용자_프롬프트가_있으면_참(String system, String user, boolean expected) {
            AdminAnalysisInputView input =
                    new AdminAnalysisInputView(DATE, "12월 3일", "owner/name", "/admin/runs/2026-12-03", system, user);
            assertThat(input.hasPrompt()).isEqualTo(expected);
        }

        @ParameterizedTest
        @CsvSource({"true, true, true", "true, false, true", "false, true, true", "false, false, false"})
        void hasActions는_실행이나_미리보기_재발송이_되면_참(boolean batchRunnable, boolean previewResendable, boolean expected) {
            AdminRunDetailView run =
                    new AdminRunDetailView(row(false), true, List.of(), null, previewResendable, batchRunnable);
            assertThat(run.hasActions()).isEqualTo(expected);
        }
    }

    private static RepoCardView card(CardKind kind, RankTrend trend) {
        return card(kind, trend, 1);
    }

    private static RepoCardView card(CardKind kind, RankTrend trend, int rank) {
        return card(kind, trend, rank, null, null, null, null);
    }

    private static RepoCardView card(
            CardKind kind, RankTrend trend, int rank, String label, String oneLiner, String easy, String reason) {
        String change = trend == null ? null : "▲1";
        return new RepoCardView(
                kind,
                "owner/name",
                "https://github.com/owner/name",
                "owner--name",
                "https://gitjoop.example/archive/2026-12-03#owner--name",
                null,
                rank,
                rank + "위",
                change,
                trend,
                MoleFace.CHEERING,
                null,
                "+1,234",
                "5,678",
                null,
                null,
                label,
                oneLiner,
                null,
                easy,
                reason,
                null,
                null);
    }

    private static DigestView digest(int totalCount) {
        return digest(Collections.nCopies(totalCount, card(CardKind.FULL, null, 1)), List.of());
    }

    private static DigestView digest(List<RepoCardView> cards, List<StayLineView> stays) {
        int totalCount = cards.size();
        return new DigestView(
                DATE,
                "12월 3일 (목)",
                "12/3",
                false,
                "제목",
                "머리말",
                totalCount,
                "오늘 주운 저장소 " + totalCount + "개",
                cards,
                stays,
                null,
                "/archive",
                "/archive/2026-12-03");
    }

    private static ThemeView theme(String fontWeb) {
        return new ThemeView(Map.of(), Map.of(), "sans-serif", fontWeb, "monospace", "sans-serif", "monospace", "깃줍");
    }

    private static ThemeView theme(String fontWeb, String fontDisplay, String fontMono) {
        return new ThemeView(Map.of(), Map.of(), fontDisplay, fontWeb, fontMono, "sans-serif", "monospace", "깃줍");
    }

    private static AdminRunRowView row(boolean running) {
        return new AdminRunRowView(
                DATE,
                "12월 3일",
                "/admin/runs/2026-12-03",
                "SENT",
                "보냄",
                running,
                "수집 10",
                10,
                3,
                0,
                7,
                0,
                null,
                "$0.00",
                "발송 전",
                false,
                List.of());
    }
}
