package com.gitjoop.core.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.util.Arrays;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * 수용 기준: 05-tickets.md §3의 record·enum이 이름과 필드 그대로 core에 있다.
 * 아래 기대값은 §3 코드 블록을 옮긴 것이다. 이 테스트가 깨지면 DTO 약속이 바뀐 것이므로 설계에 먼저 묻는다.
 */
class ViewContractTest {

    static Stream<Arguments> records() {
        return Stream.of(
                Arguments.of(SiteView.class, "String name, String baseUrl, String contact, String mailProcessor"),
                Arguments.of(ThemeView.class, "Map<String, String> light, Map<String, String> dark, "
                        + "String fontWeb, String fontMail, String logoText"),
                Arguments.of(PageMeta.class, "String title, String description, boolean noindex"),
                Arguments.of(DigestView.class, "LocalDate date, String dateLabel, String shortDateLabel, "
                        + "boolean preview, String subject, String preheader, int totalCount, "
                        + "int top10Count, int newCount, int stayingCount, String countSummary, "
                        + "List<RepoCardView> top10, List<RepoCardView> newRepos, List<RepoCardView> unanalyzed, "
                        + "List<RepoCardView> staying, String archiveUrl, String pageUrl"),
                Arguments.of(BadgeView.class, "String code, String label"),
                Arguments.of(RepoCardView.class, "CardKind kind, String fullName, String githubUrl, String anchorId, "
                        + "String detailUrl, String repoPageUrl, int rank, String rankLabel, String rankChange, "
                        + "RankTrend trend, List<BadgeView> badges, String todayStars, String totalStars, "
                        + "String ageLabel, String streakLabel, String releaseLabel, String hook, String oneLiner, "
                        + "String easyExplanation, String reason, String evidenceText, String detail, "
                        + "String changeSummary"),
                Arguments.of(ArchiveListView.class, "List<ArchiveItemView> items"),
                Arguments.of(ArchiveItemView.class, "LocalDate date, String dateLabel, String url, "
                        + "String headline, int totalCount, String countSummary"),
                Arguments.of(RepoPageView.class, "String fullName, String githubUrl, String totalStars, "
                        + "String ageLabel, RepoCardView latestIntro, String latestIntroDateLabel, "
                        + "List<IntroHistoryView> history"),
                Arguments.of(IntroHistoryView.class, "LocalDate date, String shortDateLabel, String rankLabel, "
                        + "String volumeLabel, String url"),
                Arguments.of(SubscribeForm.class, "String email, boolean consent"),
                Arguments.of(OperatorAlertView.class, "AlertType type, String typeLabel, LocalDate date, String message"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("records")
    void record_필드가_약속과_같다(Class<? extends Record> type, String expected) {
        assertThat(type.getPackageName()).isEqualTo("com.gitjoop.core.view");
        String actual = Arrays.stream(type.getRecordComponents())
                .map(c -> typeName(c.getGenericType()) + " " + c.getName())
                .collect(Collectors.joining(", "));
        assertThat(actual).isEqualTo(expected);
    }

    @Test
    void enum_값이_약속과_같다() {
        assertThat(names(CardKind.values())).containsExactly("FULL", "CHANGE", "SHORT", "UNANALYZED");
        assertThat(names(RankTrend.values())).containsExactly("UP", "DOWN", "SAME", "NEW", "REENTRY");
        assertThat(names(SubscribeError.values())).containsExactly("INVALID_EMAIL", "CONSENT_REQUIRED");
        assertThat(names(AlertType.values())).containsExactly(
                "COLLECT_FAILED", "COLLECT_MISSED", "SEND_MISSED", "SEND_INTERRUPTED", "AI_COST_LIMIT");
    }

    private static String[] names(Enum<?>[] values) {
        return Arrays.stream(values).map(Enum::name).toArray(String[]::new);
    }

    private static String typeName(Type type) {
        if (type instanceof ParameterizedType p) {
            return ((Class<?>) p.getRawType()).getSimpleName() + Arrays.stream(p.getActualTypeArguments())
                    .map(ViewContractTest::typeName).collect(Collectors.joining(", ", "<", ">"));
        }
        return ((Class<?>) type).getSimpleName();
    }

}
