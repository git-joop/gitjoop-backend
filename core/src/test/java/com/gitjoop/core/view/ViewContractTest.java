package com.gitjoop.core.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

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
                        + "List<RepoCardView> top10, String archiveUrl, String pageUrl"),
                Arguments.of(RepoCardView.class, "CardKind kind, String fullName, String githubUrl, String anchorId, "
                        + "String detailUrl, String repoPageUrl, int rank, String rankLabel, String rankChange, "
                        + "RankTrend trend, String todayStars, String totalStars, String ageLabel, "
                        + "String hook, String oneLiner, String easyExplanation, String reason, String evidenceText, "
                        + "String detail"),
                Arguments.of(ArchiveListView.class, "List<ArchiveItemView> items"),
                Arguments.of(ArchiveItemView.class, "LocalDate date, String dateLabel, String url, "
                        + "String headline, int totalCount"),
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
        assertThat(names(CardKind.values())).containsExactly("FULL", "SHORT");
        assertThat(names(RankTrend.values())).containsExactly("UP", "DOWN", "SAME");
        assertThat(names(SubscribeError.values())).containsExactly("INVALID_EMAIL", "CONSENT_REQUIRED");
        assertThat(names(AlertType.values())).containsExactly(
                "COLLECT_FAILED", "COLLECT_MISSED", "SEND_MISSED", "SEND_INTERRUPTED", "AI_COST_LIMIT",
                "ALL_SHORT", "STEP_FAILED");
    }

    /** §3의 "…로 삭제" 주석에 적힌 record·필드가 남아 있지 않다 (BE-016). */
    @Test
    void 삭제한_record와_필드가_없다() {
        assertThatThrownBy(() -> Class.forName("com.gitjoop.core.view.BadgeView"))
                .isInstanceOf(ClassNotFoundException.class);
        assertThat(componentNames(DigestView.class)).doesNotContain(
                "top10Count", "newCount", "stayingCount", "countSummary", "newRepos", "unanalyzed", "staying");
        assertThat(componentNames(RepoCardView.class)).doesNotContain(
                "badges", "releaseLabel", "changeSummary", "streakLabel");
        assertThat(componentNames(ArchiveItemView.class)).doesNotContain("countSummary");
    }

    /** 연속 탑10 제외: core 어디에도 streakLabel·top10StreakDays가 없다 (BE-016). */
    @Test
    void 연속_탑10_값이_core에_없다() {
        assertThat(componentNames(com.gitjoop.core.view.digest.DigestRow.class)).doesNotContain("top10StreakDays");
        assertThat(Arrays.stream(com.gitjoop.core.intro.Introduction.class.getDeclaredFields())
                .map(java.lang.reflect.Field::getName)).doesNotContain("top10StreakDays");
        assertThat(Arrays.stream(com.gitjoop.core.view.format.DisplayText.class.getDeclaredMethods())
                .map(java.lang.reflect.Method::getName)).doesNotContain("streakLabel");
        assertThat(Arrays.stream(com.gitjoop.core.intro.IntroVolume.values()).map(Enum::name))
                .containsExactly("FULL", "SHORT");
    }

    private static java.util.List<String> componentNames(Class<? extends Record> type) {
        return Arrays.stream(type.getRecordComponents()).map(java.lang.reflect.RecordComponent::getName).toList();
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
