package com.gitjoop.core.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.gitjoop.core.config.RunEnvironment;
import com.gitjoop.core.digest.DigestRow;
import com.gitjoop.core.format.DisplayText;
import com.gitjoop.core.intro.IntroVolume;
import com.gitjoop.core.intro.Introduction;
import com.gitjoop.core.port.AdminBatchPort;
import com.gitjoop.core.port.AdminPrompt;
import com.gitjoop.core.port.AlertType;
import com.gitjoop.core.port.BatchStartResult;
import com.gitjoop.core.port.PreviewResendResult;
import com.gitjoop.core.port.ReanalyzeResult;
import com.gitjoop.core.port.RepoDescriptionRegenerateResult;
import com.gitjoop.core.port.RepoDescriptionRunResult;
import com.gitjoop.core.port.RepoInfoRefreshResult;
import com.gitjoop.core.sample.AdminSamples;
import com.gitjoop.core.view.admin.AdminAnalysisInputView;
import com.gitjoop.core.view.admin.AdminChartBarView;
import com.gitjoop.core.view.admin.AdminChartDayView;
import com.gitjoop.core.view.admin.AdminChartLineView;
import com.gitjoop.core.view.admin.AdminChartTickView;
import com.gitjoop.core.view.admin.AdminChartView;
import com.gitjoop.core.view.admin.AdminConfirmView;
import com.gitjoop.core.view.admin.AdminCorrectionView;
import com.gitjoop.core.view.admin.AdminDayNumbersView;
import com.gitjoop.core.view.admin.AdminHeaderView;
import com.gitjoop.core.view.admin.AdminInquiryFilterView;
import com.gitjoop.core.view.admin.AdminInquiryListView;
import com.gitjoop.core.view.admin.AdminInquiryRowView;
import com.gitjoop.core.view.admin.AdminNotice;
import com.gitjoop.core.view.admin.AdminOverviewView;
import com.gitjoop.core.view.admin.AdminRepoCallView;
import com.gitjoop.core.view.admin.AdminRepoDescriptionView;
import com.gitjoop.core.view.admin.AdminRepoListRowView;
import com.gitjoop.core.view.admin.AdminRepoListView;
import com.gitjoop.core.view.admin.AdminRepoPageView;
import com.gitjoop.core.view.admin.AdminRepoVersionView;
import com.gitjoop.core.view.admin.AdminRepoView;
import com.gitjoop.core.view.admin.AdminRunDetailView;
import com.gitjoop.core.view.admin.AdminRunListView;
import com.gitjoop.core.view.admin.AdminRunRowView;
import com.gitjoop.core.view.admin.AdminSecretView;
import com.gitjoop.core.view.admin.AdminSettingsView;
import com.gitjoop.core.view.admin.AdminTileView;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.RecordComponent;
import java.lang.reflect.Type;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.expression.spel.standard.SpelExpressionParser;
import org.springframework.expression.spel.support.MapAccessor;
import org.springframework.expression.spel.support.StandardEvaluationContext;

/**
 * 수용 기준: 05-tickets.md §3의 record·enum이 이름과 필드 그대로 core에 있다.
 * 아래 기대값은 §3 코드 블록을 옮긴 것이다. 이 테스트가 깨지면 DTO 약속이 바뀐 것이므로 설계에 먼저 묻는다.
 */
class ViewContractTest {

    static Stream<Arguments> records() {
        return Stream.of(
                Arguments.of(SiteView.class, "String name, String baseUrl, String contact, String mailProcessor"),
                Arguments.of(
                        ThemeView.class,
                        "Map<String, String> light, Map<String, String> dark, "
                                + "String fontDisplay, String fontWeb, String fontMono, String fontMail, "
                                + "String fontMailMono, String logoText"),
                Arguments.of(
                        PageMeta.class,
                        "String title, String shareTitle, String description, boolean noindex, String canonicalUrl"),
                Arguments.of(
                        DigestView.class,
                        "LocalDate date, String dateLabel, String shortDateLabel, "
                                + "boolean preview, String subject, String preheader, int newCount, String countLabel, "
                                + "List<RepoCardView> newRepos, List<StayLineView> stayRepos, MoleFace emptyHandedFace, "
                                + "String archiveUrl, String pageUrl"),
                Arguments.of(
                        StayLineView.class,
                        "String fullName, String githubUrl, String anchorId, String detailUrl, RepoLinkView repoLink, int rank, "
                                + "String rankLabel, String dayLabel, String rankMove, String releaseLabel, String title"),
                Arguments.of(RepoLinkView.class, "String label, String url"),
                Arguments.of(
                        RepoCardView.class,
                        "CardKind kind, String fullName, String githubUrl, String anchorId, "
                                + "String detailUrl, RepoLinkView repoLink, int rank, String rankLabel, String rankChange, "
                                + "RankTrend trend, MoleFace face, String entryTag, String todayStars, String totalStars, "
                                + "String ageLabel, String hook, String label, String oneLiner, String returnNote, String easyExplanation, "
                                + "String reason, String evidenceText, "
                                + "DetailView detailView"),
                Arguments.of(DetailView.class, "int version, List<DetailSectionView> sections"),
                Arguments.of(DetailSectionView.class, "String heading, List<DetailBlockView> blocks"),
                Arguments.of(
                        DetailBlockView.class,
                        "ParagraphView text, String releaseLabel, List<ParagraphView> items, List<FlowStepView> steps, "
                                + "DetailColumnsView columns, String code"),
                Arguments.of(
                        DetailColumnsView.class,
                        "boolean linked, ParagraphView caption, List<DetailColumnView> columns, ParagraphView result"),
                Arguments.of(DetailColumnView.class, "String name, List<ParagraphView> lines"),
                Arguments.of(ParagraphView.class, "List<InlineSpan> spans"),
                Arguments.of(FlowStepView.class, "String number, String name, List<InlineSpan> description"),
                Arguments.of(InlineSpan.class, "InlineKind kind, String text"),
                Arguments.of(
                        ArchiveListView.class,
                        "List<ArchiveMonthView> months, String selectedMonth, ArchiveMonthLinkView olderMonth, "
                                + "ArchiveMonthLinkView newerMonth, String repoArchiveUrl"),
                Arguments.of(ArchiveMonthLinkView.class, "String label, String url"),
                Arguments.of(ArchiveMonthView.class, "String label, List<ArchiveItemView> items"),
                Arguments.of(
                        RepoArchiveView.class,
                        "String countLabel, String query, String language, String sort, String category, List<ChipView> categories, "
                                + "List<OptionView> languages, List<OptionView> sorts, List<RepoRowView> rows, "
                                + "PagerView pager, boolean empty, boolean archiveEmpty, String datesUrl"),
                Arguments.of(ChipView.class, "String label, String countLabel, String url, boolean current"),
                Arguments.of(OptionView.class, "String value, String label, boolean selected"),
                Arguments.of(
                        RepoRowView.class,
                        "String pageUrl, TileView tile, List<HighlightSpan> owner, List<HighlightSpan> name, "
                                + "List<HighlightSpan> summary, String language, String languageTone, String categoryLabel, String starsLabel, "
                                + "String lastIntroLabel, HitView hit"),
                Arguments.of(HitView.class, "String label, List<HighlightSpan> spans"),
                Arguments.of(HighlightSpan.class, "String text, boolean mark"),
                Arguments.of(TileView.class, "String category"),
                Arguments.of(PagerView.class, "String prevUrl, String nextUrl, List<PageLinkView> pages"),
                Arguments.of(PageLinkView.class, "String label, String url, boolean current"),
                Arguments.of(
                        ArchiveItemView.class,
                        "LocalDate date, String dateLabel, String url, String dayLabel, String weekdayLabel, "
                                + "boolean latest, String headline, String countLabel, boolean hasNew"),
                Arguments.of(
                        RepoPageView.class,
                        "String fullName, String owner, String name, String githubUrl, "
                                + "RepoImageView image, String headline, String summary, String language, String languageTone, String categoryLabel, "
                                + "List<String> topics, RepoInfoView info, "
                                + "IntroArticleView intro, List<IntroDayView> introDays, "
                                + "List<IntroLogView> log, List<SimilarRepoView> similar"),
                Arguments.of(
                        HomePreviewView.class,
                        "String boardTitle, String dateLabel, String pageUrl, List<HomeRepoView> board, "
                                + "List<HomeRepoView> more, HomeSampleView sample"),
                Arguments.of(
                        HomeRepoView.class,
                        "int rank, boolean lead, String rankLabel, String mole, String moleAlt, String title, "
                                + "String detailUrl, String owner, String name, String githubUrl, String language, "
                                + "String languageTone, String totalStars, String todayStars"),
                Arguments.of(HomeSampleView.class, "HomeRepoView repo, RepoCardView card, String pickedNote"),
                Arguments.of(RepoImageView.class, "String url, int width, int height, String alt"),
                Arguments.of(
                        RepoInfoView.class,
                        "String starsLabel, String starsAsOfLabel, String language, String licenseLabel, "
                                + "String firstIntroLabel"),
                Arguments.of(
                        IntroArticleView.class,
                        "RepoCardView card, List<String> easyParagraphs, String dayNote, String dayUrl"),
                Arguments.of(IntroDayView.class, "String label, String url, boolean current"),
                Arguments.of(
                        IntroLogView.class,
                        "String dateLabel, String rankLabel, MoleFace face, String line, boolean shortOnly, "
                                + "String dayUrl, String introUrl"),
                Arguments.of(SimilarRepoView.class, "String fullName, String pageUrl, TileView tile"),
                Arguments.of(SubscribeForm.class, "String email, boolean consent, Set<SubscribeError> errors"),
                Arguments.of(
                        InquiryForm.class,
                        "List<InquiryKindView> kinds, String placeholder, String content, InquiryError error"),
                Arguments.of(InquiryKindView.class, "String value, String label, String placeholder, boolean checked"));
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
        assertThat(names(CardKind.values())).containsExactly("FULL", "RETURN", "SHORT");
        assertThat(names(RankTrend.values())).containsExactly("UP", "DOWN", "SAME");
        assertThat(names(MoleFace.values())).containsExactly("CHEERING", "SURPRISED", "RELIEVED", "EMPTY_HANDED");
        assertThat(names(InlineKind.values())).containsExactly("TEXT", "BOLD", "CODE");
        assertThat(names(SubscribeError.values())).containsExactly("INVALID_EMAIL", "CONSENT_REQUIRED");
        assertThat(names(InquiryKind.values())).containsExactly("BUG", "OPINION", "OTHER");
        assertThat(names(InquiryError.values())).containsExactly("EMPTY", "TOO_LONG", "LIMIT");
        assertThat(names(AlertType.values()))
                .containsExactly(
                        "COLLECT_FAILED",
                        "COLLECT_MISSED",
                        "SEND_MISSED",
                        "SEND_INTERRUPTED",
                        "SEND_FAILED",
                        "MAIL_QUOTA_EXCEEDED",
                        "AI_COST_LIMIT",
                        "ALL_SHORT",
                        "STEP_FAILED",
                        "REPO_INFO_FAILED",
                        "DEPLOY_DONE",
                        "RESEND_CHECK_FAILED",
                        "DISCORD_CHECK_FAILED",
                        "INQUIRY_RECEIVED");
    }

    /** §3의 "…로 삭제" 주석에 적힌 record·필드가 남아 있지 않다 (BE-016). */
    @Test
    void 삭제한_record와_필드가_없다() {
        assertThatThrownBy(() -> Class.forName("com.gitjoop.core.view.BadgeView"))
                .isInstanceOf(ClassNotFoundException.class);
        assertThat(componentNames(DigestView.class))
                .doesNotContain("top10Count", "stayingCount", "countSummary", "unanalyzed", "staying");
        assertThat(componentNames(RepoCardView.class))
                .doesNotContain("badges", "releaseLabel", "changeSummary", "streakLabel");
        assertThat(componentNames(ArchiveItemView.class)).doesNotContain("countSummary");
    }

    /** 연속 탑10 제외: core 어디에도 streakLabel·top10StreakDays가 없다 (BE-016). */
    @Test
    void 연속_탑10_값이_core에_없다() {
        assertThat(componentNames(DigestRow.class)).doesNotContain("top10StreakDays");
        assertThat(Arrays.stream(Introduction.class.getDeclaredFields()).map(Field::getName))
                .doesNotContain("top10StreakDays");
        assertThat(Arrays.stream(DisplayText.class.getDeclaredMethods()).map(Method::getName))
                .doesNotContain("streakLabel");
        assertThat(Arrays.stream(IntroVolume.values()).map(Enum::name))
                .containsExactly("FULL", "RETURN", "LINE", "SHORT");
    }

    // ── 관리 화면 (05-tickets.md §10.2, BE-039) ───────────────────

    static Stream<Arguments> adminRecords() {
        return Stream.of(
                Arguments.of(
                        AdminHeaderView.class,
                        "RunEnvironment environment, String environmentLabel, boolean production, "
                                + "String uncheckedInquiries"),
                Arguments.of(
                        AdminInquiryListView.class,
                        "List<AdminInquiryFilterView> filters, List<AdminInquiryRowView> rows, String filter, int page, "
                                + "PagerView pager"),
                Arguments.of(AdminInquiryFilterView.class, "String label, String url, boolean current"),
                Arguments.of(
                        AdminInquiryRowView.class,
                        "long id, String anchorId, String receivedAtLabel, String kindLabel, String content, "
                                + "boolean checked, String checkedLabel, String checkUrl"),
                Arguments.of(
                        AdminOverviewView.class,
                        "List<AdminTileView> tiles, AdminChartView costChart, AdminChartView subscriberChart, "
                                + "List<AdminDayNumbersView> days"),
                Arguments.of(AdminTileView.class, "String label, String value, String note"),
                Arguments.of(
                        AdminChartView.class,
                        "String altLabel, String sinceLabel, List<AdminChartLineView> lines, "
                                + "List<AdminChartDayView> days, List<AdminChartTickView> ticks"),
                Arguments.of(AdminChartLineView.class, "int y, String label"),
                Arguments.of(AdminChartDayView.class, "int x, String tip, List<AdminChartBarView> bars"),
                Arguments.of(AdminChartBarView.class, "int x, int y, int height, String tone"),
                Arguments.of(AdminChartTickView.class, "int x, String label"),
                Arguments.of(
                        AdminDayNumbersView.class,
                        "String dateLabel, String active, String joined, String left, String sendFailures, "
                                + "String emptySearches, String introCost, String describeCost, String totalCost"),
                Arguments.of(AdminRunListView.class, "List<AdminRunRowView> rows, String todayValue"),
                Arguments.of(
                        AdminRunRowView.class,
                        "LocalDate date, String dateLabel, String url, String status, "
                                + "String statusLabel, boolean running, String collectSummary, "
                                + "int newCount, int fullCount, int returnCount, int shortCount, int stayCount, "
                                + "String shortReasons, String aiCost, String sendSummary, boolean preview, List<String> alerts"),
                Arguments.of(
                        AdminRunDetailView.class,
                        "AdminRunRowView summary, boolean exists, "
                                + "List<AdminRepoView> repos, String mailUrl, boolean previewResendable, boolean batchRunnable"),
                Arguments.of(
                        AdminRepoView.class,
                        "int rank, String rankLabel, String fullName, String githubUrl, "
                                + "String anchorId, String kindLabel, String volumeLabel, String skipLabel, String shortReasonLabel, String shortReasonDetail, "
                                + "String analysisStatus, String aiRawOutput, String aiFailureReason, String aiModel, String refusal, String cost, "
                                + "String analyzedAtLabel, String inputUrl, String reanalyzeUrl, boolean reanalyzable"),
                Arguments.of(
                        AdminAnalysisInputView.class,
                        "LocalDate date, String dateLabel, String fullName, "
                                + "String backUrl, String systemPrompt, String userPrompt"),
                Arguments.of(
                        AdminSettingsView.class,
                        "String environmentLabel, boolean previewMode, String llmModel, "
                                + "String llmEffort, String llmFallbackModel, String dailyCostLimit, boolean scheduleEnabled, boolean deadlineEnabled, "
                                + "String publicBaseUrl, String operatorAddress, List<AdminSecretView> secrets"),
                Arguments.of(AdminSecretView.class, "String name, boolean present"),
                Arguments.of(
                        AdminRepoListView.class,
                        "List<AdminRepoListRowView> rows, String query, String todayDescriptionCost"),
                Arguments.of(
                        AdminRepoListRowView.class,
                        "String fullName, String url, LocalDate lastIntroDate, String lastIntroDateLabel, "
                                + "String descriptionLabel, String imageLabel, String infoDateLabel, String infoFailLabel"),
                Arguments.of(
                        AdminRepoPageView.class,
                        "String fullName, String githubUrl, String publicUrl, String remakeUrl, String imageLabel, "
                                + "boolean hasImage, boolean imageHidden, String imageUrl, String imageActionUrl, "
                                + "AdminCorrectionView correction, AdminRepoDescriptionView description, "
                                + "List<AdminRepoVersionView> versions, List<AdminRepoCallView> calls"),
                Arguments.of(
                        AdminCorrectionView.class,
                        "String saveUrl, String resetUrl, List<OptionView> categories, String summary, "
                                + "String aiCategoryLabel, String aiSummary, String statusLabel, boolean corrected, "
                                + "String summaryError"),
                Arguments.of(
                        AdminRepoDescriptionView.class,
                        "String dateLabel, String kindLabel, String categoryLabel, String summary, List<String> features, "
                                + "List<String> what, List<String> how, List<String> flow, List<String> who, "
                                + "String changeNote"),
                Arguments.of(
                        AdminRepoVersionView.class,
                        "String dateLabel, String kindLabel, String changeNote, boolean current"),
                Arguments.of(
                        AdminRepoCallView.class,
                        "String dateLabel, String kindLabel, String statusLabel, String model, String judgement, String cost, "
                                + "String failureReason, String refusal, String aiRawOutput"),
                Arguments.of(
                        AdminConfirmView.class,
                        "LocalDate date, String dateLabel, String dateValue, " + "String actionUrl, String cancelUrl"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("adminRecords")
    void 관리_화면_record_필드가_약속과_같다(Class<? extends Record> type, String expected) {
        assertThat(type.getPackageName()).isEqualTo("com.gitjoop.core.view.admin");
        assertThat(fields(type)).isEqualTo(expected);
    }

    @Test
    void 관리_화면_enum과_포트_결과_값이_약속과_같다() {
        assertThat(names(RunEnvironment.values())).containsExactly("PRODUCTION", "DEVELOPMENT", "LOCAL");
        assertThat(names(AdminNotice.values()))
                .containsExactly(
                        "BATCH_STARTED",
                        "BATCH_ALREADY_RUNNING",
                        "BATCH_OTHER_DATE_RUNNING",
                        "BATCH_ALREADY_SENT",
                        "BATCH_FUTURE_DATE",
                        "REANALYZED",
                        "REANALYZE_AI_FAILED",
                        "REANALYZE_COST_LIMIT",
                        "REANALYZE_BATCH_RUNNING",
                        "REANALYZE_NOT_ALLOWED",
                        "REANALYZE_NO_DETAIL",
                        "REANALYZE_NOT_ANALYZABLE",
                        "PREVIEW_SENT",
                        "PREVIEW_NOT_PREPARED",
                        "PREVIEW_FAILED",
                        "REPO_INFO_STARTED",
                        "REPO_INFO_ALREADY_RUNNING",
                        "DESCRIBE_STARTED",
                        "DESCRIBE_ALREADY_RUNNING",
                        "DESCRIBE_DISABLED",
                        "DESCRIPTION_REMADE",
                        "DESCRIPTION_AI_FAILED",
                        "DESCRIPTION_COST_LIMIT",
                        "DESCRIPTION_NO_DETAIL",
                        "IMAGE_HIDDEN",
                        "IMAGE_SHOWN",
                        "IMAGE_NONE",
                        "INQUIRY_CHECKED",
                        "INQUIRY_UNCHECKED",
                        "CORRECTION_SAVED",
                        "CORRECTION_RESET",
                        "CORRECTION_NO_DESCRIPTION");
        assertThat(names(BatchStartResult.values()))
                .containsExactly("STARTED", "ALREADY_RUNNING", "OTHER_DATE_RUNNING", "ALREADY_SENT", "FUTURE_DATE");
        assertThat(names(ReanalyzeResult.values()))
                .containsExactly(
                        "DONE",
                        "AI_FAILED",
                        "COST_LIMIT",
                        "BATCH_RUNNING",
                        "NOT_ALLOWED_STATUS",
                        "NO_DETAIL",
                        "NOT_ANALYZABLE",
                        "NOT_FOUND");
        assertThat(names(PreviewResendResult.values())).containsExactly("SENT", "NOT_PREPARED", "FAILED", "NOT_FOUND");
        assertThat(AdminPrompt.class.getPackageName()).isEqualTo("com.gitjoop.core.port");
        assertThat(fields(AdminPrompt.class)).isEqualTo("String systemPrompt, String userPrompt");
    }

    @Test
    void 관리_실행_포트_메서드가_약속과_같다() {
        assertThat(AdminBatchPort.class.isInterface()).isTrue();
        assertThat(AdminBatchPort.class.getPackageName()).isEqualTo("com.gitjoop.core.port");
        assertThat(Arrays.stream(AdminBatchPort.class.getDeclaredMethods()).map(ViewContractTest::signature))
                .containsExactlyInAnyOrder(
                        "Optional<AdminPrompt> analysisInput(LocalDate, String)",
                        "ReanalyzeResult reanalyze(LocalDate, String)",
                        "PreviewResendResult resendPreview(LocalDate)",
                        "Set<LocalDate> runningDates()",
                        "BatchStartResult startDailyBatch(LocalDate)");
    }

    private static String signature(Method m) {
        return typeName(m.getGenericReturnType()) + " " + m.getName()
                + Arrays.stream(m.getGenericParameterTypes())
                        .map(ViewContractTest::typeName)
                        .collect(Collectors.joining(", ", "(", ")"));
    }

    /** 04-ui-design.md §11.3 "실행 결과 안내" 표. */
    @Test
    void 안내_문구와_success가_표와_같다() {
        Map<AdminNotice, String> labels = Map.ofEntries(
                Map.entry(AdminNotice.BATCH_STARTED, "배치를 시작했어요. 끝나면 상태가 바뀝니다."),
                Map.entry(AdminNotice.BATCH_ALREADY_RUNNING, "이 날짜 배치가 이미 돌고 있어요."),
                Map.entry(AdminNotice.BATCH_OTHER_DATE_RUNNING, "다른 날짜 배치가 돌고 있어요. 끝난 뒤 다시 실행해 주세요."),
                Map.entry(AdminNotice.BATCH_ALREADY_SENT, "이미 발송했거나 발송 중인 날이라 다시 실행하지 않아요."),
                Map.entry(AdminNotice.BATCH_FUTURE_DATE, "오늘 이후 날짜는 실행할 수 없어요."),
                Map.entry(AdminNotice.REANALYZED, "다시 분석했어요."),
                Map.entry(AdminNotice.REANALYZE_AI_FAILED, "AI 분석이 실패해 소개를 바꾸지 않았어요. 실패 이유를 확인해 주세요."),
                Map.entry(AdminNotice.REANALYZE_COST_LIMIT, "그날 AI 비용이 한도를 넘어 실행하지 않았어요."),
                Map.entry(AdminNotice.REANALYZE_BATCH_RUNNING, "이 날짜 배치가 돌고 있어 실행하지 않았어요."),
                Map.entry(AdminNotice.REANALYZE_NOT_ALLOWED, "발송이 끝난 날(발송 끝·발송 놓침)만 다시 분석할 수 있어요."),
                Map.entry(AdminNotice.REANALYZE_NO_DETAIL, "그날 상세 수집이 실패해 다시 분석할 수 없어요."),
                Map.entry(AdminNotice.REANALYZE_NOT_ANALYZABLE, "AI 분석 대상이 아니에요(계속 있거나, 변화 없이 다시 돌아온 저장소)."),
                Map.entry(AdminNotice.PREVIEW_SENT, "운영자 주소로 미리보기 메일을 보냈어요."),
                Map.entry(AdminNotice.PREVIEW_NOT_PREPARED, "메일 준비가 끝나지 않은 날이에요."),
                Map.entry(AdminNotice.PREVIEW_FAILED, "미리보기 메일을 보내지 못했어요."),
                Map.entry(
                        AdminNotice.REPO_INFO_STARTED,
                        "저장소 정보 갱신을 맡겼어요. 다른 관리 실행(배치 실행)이 돌고 있으면 그게 끝난 뒤 시작해요. 끝나면 기준일이 바뀝니다."),
                Map.entry(AdminNotice.REPO_INFO_ALREADY_RUNNING, "저장소 정보 갱신이 이미 돌고 있거나 시작을 기다리고 있어요."),
                Map.entry(AdminNotice.DESCRIBE_STARTED, "저장소 설명 작업을 시작했어요."),
                Map.entry(AdminNotice.DESCRIBE_ALREADY_RUNNING, "저장소 설명 작업이 이미 돌고 있어요."),
                Map.entry(AdminNotice.DESCRIBE_DISABLED, "저장소 설명 시작 날짜(gitjoop.describe.since)가 비어 있어 실행하지 않았어요."),
                Map.entry(AdminNotice.DESCRIPTION_REMADE, "저장소 설명을 다시 만들었어요."),
                Map.entry(AdminNotice.DESCRIPTION_AI_FAILED, "AI 호출이 실패해 저장소 설명을 바꾸지 않았어요. 호출 기록을 확인해 주세요."),
                Map.entry(AdminNotice.DESCRIPTION_COST_LIMIT, "오늘 AI 비용이 한도를 넘어 실행하지 않았어요."),
                Map.entry(AdminNotice.DESCRIPTION_NO_DETAIL, "성공한 상세 수집(README)이 없어 만들 수 없어요."),
                Map.entry(AdminNotice.IMAGE_HIDDEN, "저장소 이미지를 숨겼어요."),
                Map.entry(AdminNotice.IMAGE_SHOWN, "저장소 이미지를 다시 보이게 했어요."),
                Map.entry(AdminNotice.IMAGE_NONE, "받아 둔 저장소 이미지가 없어요."),
                Map.entry(AdminNotice.INQUIRY_CHECKED, "문의를 확인함으로 표시했어요."),
                Map.entry(AdminNotice.INQUIRY_UNCHECKED, "문의 확인을 취소했어요."),
                Map.entry(AdminNotice.CORRECTION_SAVED, "분류와 한 문장 설명을 저장했어요."),
                Map.entry(AdminNotice.CORRECTION_RESET, "AI 값으로 되돌렸어요."),
                Map.entry(AdminNotice.CORRECTION_NO_DESCRIPTION, "저장소 설명이 아직 없어 고칠 수 없어요."));
        for (AdminNotice notice : AdminNotice.values()) {
            assertThat(notice.label()).as(notice.name()).isEqualTo(labels.get(notice));
        }
        assertThat(Arrays.stream(AdminNotice.values()).filter(AdminNotice::success))
                .containsExactly(
                        AdminNotice.BATCH_STARTED,
                        AdminNotice.REANALYZED,
                        AdminNotice.PREVIEW_SENT,
                        AdminNotice.REPO_INFO_STARTED,
                        AdminNotice.DESCRIBE_STARTED,
                        AdminNotice.DESCRIPTION_REMADE,
                        AdminNotice.IMAGE_HIDDEN,
                        AdminNotice.IMAGE_SHOWN,
                        AdminNotice.INQUIRY_CHECKED,
                        AdminNotice.INQUIRY_UNCHECKED,
                        AdminNotice.CORRECTION_SAVED,
                        AdminNotice.CORRECTION_RESET);
    }

    /** 05-tickets.md §10.2: 결과 enum → AdminNotice. NOT_FOUND는 404라 바꾸지 않는다. */
    @Test
    void 결과를_안내로_바꾼다() {
        for (BatchStartResult r : BatchStartResult.values()) {
            assertThat(AdminNotice.from(r).name())
                    .isEqualTo(r == BatchStartResult.STARTED ? "BATCH_STARTED" : "BATCH_" + r.name());
        }
        assertThat(AdminNotice.from(ReanalyzeResult.DONE)).isEqualTo(AdminNotice.REANALYZED);
        assertThat(AdminNotice.from(ReanalyzeResult.AI_FAILED)).isEqualTo(AdminNotice.REANALYZE_AI_FAILED);
        assertThat(AdminNotice.from(ReanalyzeResult.COST_LIMIT)).isEqualTo(AdminNotice.REANALYZE_COST_LIMIT);
        assertThat(AdminNotice.from(ReanalyzeResult.BATCH_RUNNING)).isEqualTo(AdminNotice.REANALYZE_BATCH_RUNNING);
        assertThat(AdminNotice.from(ReanalyzeResult.NOT_ALLOWED_STATUS)).isEqualTo(AdminNotice.REANALYZE_NOT_ALLOWED);
        assertThat(AdminNotice.from(ReanalyzeResult.NO_DETAIL)).isEqualTo(AdminNotice.REANALYZE_NO_DETAIL);
        assertThat(AdminNotice.from(PreviewResendResult.SENT)).isEqualTo(AdminNotice.PREVIEW_SENT);
        assertThat(AdminNotice.from(PreviewResendResult.NOT_PREPARED)).isEqualTo(AdminNotice.PREVIEW_NOT_PREPARED);
        assertThat(AdminNotice.from(PreviewResendResult.FAILED)).isEqualTo(AdminNotice.PREVIEW_FAILED);
        assertThatThrownBy(() -> AdminNotice.from(ReanalyzeResult.NOT_FOUND))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> AdminNotice.from(PreviewResendResult.NOT_FOUND))
                .isInstanceOf(IllegalArgumentException.class);
    }

    /** BE-070: 레포 정보 갱신·레포 설명 작업·다시 만들기 결과 → AdminNotice (04-ui-design.md §10.3). NOT_FOUND는 404. */
    @Test
    void 레포_실행_결과를_안내로_바꾼다() {
        assertThat(AdminNotice.from(RepoInfoRefreshResult.STARTED)).isEqualTo(AdminNotice.REPO_INFO_STARTED);
        assertThat(AdminNotice.from(RepoInfoRefreshResult.ALREADY_RUNNING))
                .isEqualTo(AdminNotice.REPO_INFO_ALREADY_RUNNING);
        assertThat(AdminNotice.from(RepoDescriptionRunResult.STARTED)).isEqualTo(AdminNotice.DESCRIBE_STARTED);
        assertThat(AdminNotice.from(RepoDescriptionRunResult.ALREADY_RUNNING))
                .isEqualTo(AdminNotice.DESCRIBE_ALREADY_RUNNING);
        assertThat(AdminNotice.from(RepoDescriptionRunResult.DISABLED)).isEqualTo(AdminNotice.DESCRIBE_DISABLED);
        assertThat(AdminNotice.from(RepoDescriptionRegenerateResult.DONE)).isEqualTo(AdminNotice.DESCRIPTION_REMADE);
        assertThat(AdminNotice.from(RepoDescriptionRegenerateResult.AI_FAILED))
                .isEqualTo(AdminNotice.DESCRIPTION_AI_FAILED);
        assertThat(AdminNotice.from(RepoDescriptionRegenerateResult.COST_LIMIT))
                .isEqualTo(AdminNotice.DESCRIPTION_COST_LIMIT);
        assertThat(AdminNotice.from(RepoDescriptionRegenerateResult.NO_DETAIL))
                .isEqualTo(AdminNotice.DESCRIPTION_NO_DETAIL);
        assertThat(AdminNotice.from(RepoDescriptionRegenerateResult.ALREADY_RUNNING))
                .isEqualTo(AdminNotice.DESCRIBE_ALREADY_RUNNING);
        assertThat(AdminNotice.from(RepoDescriptionRegenerateResult.DISABLED)).isEqualTo(AdminNotice.DESCRIBE_DISABLED);
        assertThatThrownBy(() -> AdminNotice.from(RepoDescriptionRegenerateResult.NOT_FOUND))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void notice_파라미터가_없거나_모르는_이름이면_null이다() {
        assertThat(AdminNotice.fromParam("REANALYZED")).isEqualTo(AdminNotice.REANALYZED);
        assertThat(AdminNotice.fromParam(null)).isNull();
        assertThat(AdminNotice.fromParam("")).isNull();
        assertThat(AdminNotice.fromParam("reanalyzed")).isNull();
        assertThat(AdminNotice.fromParam("NOPE")).isNull();
    }

    /** 템플릿(Thymeleaf·Spring의 SpEL)에서 {@code ${run.repos[0].aiRawOutput}} 형태로 읽힌다. */
    @Test
    void 관리_화면_record를_템플릿_식으로_이름으로_읽는다() {
        AdminSamples samples = new AdminSamples("https://gitjoop.test");
        AdminRunDetailView run = samples.adminRun("failed").model();
        StandardEvaluationContext context = new StandardEvaluationContext(Map.of(
                "run",
                run,
                "runs",
                samples.adminRuns("list").model(),
                "notice",
                AdminNotice.REANALYZED,
                "admin",
                samples.adminRuns("list").admin(),
                "settings",
                samples.adminSettings("production").model()));
        context.addPropertyAccessor(new MapAccessor());
        SpelExpressionParser parser = new SpelExpressionParser();

        assertThat(parser.parseExpression("run.repos[0].aiRawOutput").getValue(context))
                .isEqualTo(run.repos().getFirst().aiRawOutput())
                .isNotNull();
        assertThat(parser.parseExpression("run.summary.statusLabel").getValue(context))
                .isEqualTo("발송 끝");
        assertThat(parser.parseExpression("runs.rows[0].alerts").getValue(context))
                .isInstanceOf(List.class);
        assertThat(parser.parseExpression("notice.label").getValue(context)).isEqualTo("다시 분석했어요.");
        assertThat(parser.parseExpression("notice.success").getValue(context)).isEqualTo(true);
        assertThat(parser.parseExpression("admin.environmentLabel").getValue(context))
                .isEqualTo("개발");
        assertThat(parser.parseExpression("settings.secrets[0].present").getValue(context))
                .isEqualTo(true);
    }

    private static String fields(Class<? extends Record> type) {
        return Arrays.stream(type.getRecordComponents())
                .map(c -> typeName(c.getGenericType()) + " " + c.getName())
                .collect(Collectors.joining(", "));
    }

    private static List<String> componentNames(Class<? extends Record> type) {
        return Arrays.stream(type.getRecordComponents())
                .map(RecordComponent::getName)
                .toList();
    }

    private static String[] names(Enum<?>[] values) {
        return Arrays.stream(values).map(Enum::name).toArray(String[]::new);
    }

    private static String typeName(Type type) {
        if (type instanceof ParameterizedType p) {
            return ((Class<?>) p.getRawType()).getSimpleName()
                    + Arrays.stream(p.getActualTypeArguments())
                            .map(ViewContractTest::typeName)
                            .collect(Collectors.joining(", ", "<", ">"));
        }
        return ((Class<?>) type).getSimpleName();
    }
}
