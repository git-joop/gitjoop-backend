package com.gitjoop.core.view;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.core.format.LanguageTone;
import com.gitjoop.core.sample.RepoPageSamples;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

/** FE-026·FE-036 (02 §6.7 W10 모델): 설명 덩어리 조건 {@code hasAbout()}(gitjoop-docs#320), 머리 작은 글자 줄 조건 {@code hasMeta()}(별 수는 BE-103) (06-code-rules.md FS-1). */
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
                s.latest(),
                s.log(),
                s.similar());
    }

    @Test
    void hasAbout은_설명_쉬운_설명_이유_자세한_분석_중_하나라도_있으면_참이다() {
        assertThat(about(sample.description(), null).hasAbout()).as("레포 설명만").isTrue();
        assertThat(about(null, latest("쉽게", null, null)).hasAbout())
                .as("쉬운 설명만")
                .isTrue();
        assertThat(about(null, latest(null, "이유", null)).hasAbout()).as("이유만").isTrue();
        assertThat(about(null, latest(null, null, "줄글")).hasAbout())
                .as("자세한 분석만")
                .isTrue();
    }

    @Test
    void hasAbout은_최근_소개에_보일_글이_없거나_최근_소개도_레포_설명도_없으면_거짓이다() {
        assertThat(about(null, latest(null, null, null)).hasAbout())
                .as("최근 소개에 셋 다 없음")
                .isFalse();
        assertThat(about(null, null).hasAbout()).as("최근 소개도 없음").isFalse();
    }

    private static LatestIntroView latest(@Nullable String easy, @Nullable String reason, @Nullable String detail) {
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
        return new LatestIntroView(card, "안내", "/archive/2026-12-03#owner--name");
    }

    private RepoPageView about(@Nullable RepoDescriptionView description, @Nullable LatestIntroView latest) {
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
                latest,
                s.log(),
                s.similar());
    }
}
