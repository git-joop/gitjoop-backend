package com.gitjoop.core.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.gitjoop.core.format.LanguageTone;
import com.gitjoop.core.sample.RepoPageSamples;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** FE-026·FE-036·BE-126 (02 §6.7 W10 모델): 설명 덩어리 조건 {@code hasAbout()}(gitjoop-docs#320), 머리 작은 글자 줄 조건 {@code hasMeta()}(별 수는 BE-103) (06-code-rules.md FS-1). */
class RepoPageViewTest {

    private final RepoPageView sample = new RepoPageSamples("https://gitjoop.test").repo();

    @Test
    void hasMeta는_별_언어_분류_토픽이_모두_없으면_거짓이다() {
        assertThat(head(null, null, null, List.of()).hasMeta()).isFalse();
    }

    @Test
    void hasMeta는_별_언어_분류_토픽_중_하나라도_있으면_참이다() {
        assertThat(head(null, "Java", null, List.of()).hasMeta()).as("언어만").isTrue();
        assertThat(head(null, null, "개발 도구", List.of()).hasMeta()).as("분류만").isTrue();
        assertThat(head(null, null, null, List.of("linter")).hasMeta())
                .as("토픽만")
                .isTrue();
        assertThat(head("45,299", null, null, List.of()).hasMeta()).as("별만").isTrue();
        assertThat(head("45,299", "Java", "개발 도구", List.of("linter")).hasMeta())
                .as("넷 다")
                .isTrue();
    }

    private RepoPageView head(
            @Nullable String starsLabel,
            @Nullable String language,
            @Nullable String categoryLabel,
            List<String> topics) {
        RepoPageView s = sample;
        return new RepoPageView(
                s.fullName(),
                s.owner(),
                s.name(),
                s.githubUrl(),
                s.image(),
                s.headline(),
                s.summary(),
                language,
                LanguageTone.of(language),
                categoryLabel,
                topics,
                s.description(),
                new RepoInfoView(starsLabel, null, language, null, s.info().firstIntroLabel(), null),
                s.changes(),
                s.intro(),
                s.introDays(),
                s.log(),
                s.similar());
    }

    @Test
    void hasAbout은_레포_설명이나_소개_글이_있으면_참이다() {
        assertThat(about(sample.description(), null).hasAbout()).as("레포 설명만").isTrue();
        assertThat(about(null, intro("쉽게", null, null)).hasAbout()).as("쉬운 설명만").isTrue();
        assertThat(about(null, intro(null, "이유", null)).hasAbout()).as("이유만").isTrue();
        assertThat(about(null, intro(null, null, "줄글")).hasAbout())
                .as("자세한 분석만")
                .isTrue();
        assertThat(about(null, intro(null, null, null)).hasAbout())
                .as("소개 글에 셋 다 없어도 쓴 날 안내가 있음")
                .isTrue();
    }

    @Test
    void hasAbout은_소개_글도_레포_설명도_없으면_거짓이다() {
        assertThat(about(null, null).hasAbout()).as("소개 글도 없음").isFalse();
    }

    @Test
    void hasIntroDays는_고를_날이_있을_때만_참이다() {
        assertThat(sample.introDays()).isNotEmpty();
        assertThat(sample.hasIntroDays()).isTrue();
        assertThat(about(null, null).hasIntroDays()).isFalse();
    }

    /** BE-126: 최근 5개와 나머지. {@code shown}은 1부터 세는 보고 있는 날. */
    @ParameterizedTest(name = "{0}번이면 최근 {1}개, 나머지 {2}개")
    @CsvSource({"0, 0, 0", "2, 2, 0", "4, 4, 0", "5, 5, 0", "6, 5, 1", "7, 5, 2"})
    void 소개한_날은_최근_5개와_나머지로_나뉘고_이으면_원래_목록이다(int count, int recent, int older) {
        RepoPageView v = withDays(days(count, 1));

        assertThat(v.recentIntroDays()).hasSize(recent);
        assertThat(v.olderIntroDays()).hasSize(older);
        assertThat(Stream.concat(v.recentIntroDays().stream(), v.olderIntroDays().stream()))
                .containsExactlyElementsOf(v.introDays());
    }

    @ParameterizedTest(name = "{0}번 중 {1}째 날을 보면 {2}")
    @CsvSource({
        "2, 1, false",
        "2, 2, false",
        "5, 1, false",
        "5, 5, false",
        "6, 5, false",
        "6, 6, true",
        "7, 1, false",
        "7, 5, false",
        "7, 6, true",
        "7, 7, true"
    })
    void olderIntroDaysOpen은_보고_있는_날이_여섯째부터일_때만_참이다(int count, int shown, boolean open) {
        assertThat(withDays(days(count, shown)).olderIntroDaysOpen()).isEqualTo(open);
    }

    @Test
    void olderIntroDaysOpen은_소개한_날이_없으면_거짓이다() {
        assertThat(withDays(List.of()).olderIntroDaysOpen()).isFalse();
    }

    @Test
    void 나눈_목록은_밖에서_바꿀_수_없고_원래_목록도_그대로다() {
        List<IntroDayView> source = new ArrayList<>(days(7, 1));
        RepoPageView v = withDays(source);
        List<IntroDayView> recent = v.recentIntroDays();
        List<IntroDayView> older = v.olderIntroDays();
        IntroDayView extra = new IntroDayView("다른 날", "/other", false);

        assertThatThrownBy(() -> recent.set(0, extra)).isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> recent.add(extra)).isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> older.removeFirst()).isInstanceOf(UnsupportedOperationException.class);
        assertThat(source).isEqualTo(days(7, 1));

        source.clear();
        assertThat(recent).hasSize(5);
        assertThat(older).hasSize(2);
    }

    private static List<IntroDayView> days(int count, int shown) {
        return IntStream.rangeClosed(1, count)
                .mapToObj(i -> new IntroDayView(i + "째 날", "/repos/owner/name?day=" + i, i == shown))
                .toList();
    }

    private RepoPageView withDays(List<IntroDayView> introDays) {
        return page(sample.description(), sample.intro(), introDays);
    }

    private static IntroArticleView intro(@Nullable String easy, @Nullable String reason, @Nullable String detail) {
        RepoCardView card = new RepoCardView(
                CardKind.FULL,
                "owner/name",
                "https://github.com/owner/name",
                "owner--name",
                "https://gitjoop.test/archive/2026-12-03#owner--name",
                null,
                2,
                "2위",
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                "hook",
                null,
                "한 문장",
                null,
                easy,
                reason,
                null,
                detail,
                null);
        return new IntroArticleView(card, card.easyParagraphs(), "소개", "안내", "/archive/2026-12-03#owner--name");
    }

    private RepoPageView about(@Nullable RepoDescriptionView description, @Nullable IntroArticleView intro) {
        return page(description, intro, List.of());
    }

    private RepoPageView page(
            @Nullable RepoDescriptionView description, @Nullable IntroArticleView intro, List<IntroDayView> introDays) {
        RepoPageView s = sample;
        return new RepoPageView(
                s.fullName(),
                s.owner(),
                s.name(),
                s.githubUrl(),
                s.image(),
                s.headline(),
                s.summary(),
                s.language(),
                s.languageTone(),
                s.categoryLabel(),
                s.topics(),
                description,
                s.info(),
                s.changes(),
                intro,
                introDays,
                s.log(),
                s.similar());
    }
}
