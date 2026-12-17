package com.gitjoop.core.view;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.core.format.LanguageTone;
import com.gitjoop.core.sample.RepoPageSamples;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

/** FE-026 (02 §6.7 W10 모델): 머리 작은 글자 줄 조건 {@code hasMeta()}(별 수는 BE-103) (06-code-rules.md FS-1). */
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
                s.tile(),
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
                s.latestDetail(),
                s.latest(),
                s.log(),
                s.similar());
    }
}
