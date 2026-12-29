package com.gitjoop.acceptance.daily;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.acceptance.support.AcceptanceTest;
import com.gitjoop.acceptance.support.FakeLlmClient.Behavior;
import com.gitjoop.acceptance.support.RecordingMailSender.SentMail;
import com.gitjoop.acceptance.support.RecordingOperatorAlerts.Alert;
import com.gitjoop.acceptance.support.TrendingFixtures;
import com.gitjoop.batch.analyze.AnalyzeStep;
import com.gitjoop.batch.collect.CollectStep;
import com.gitjoop.batch.collect.TrendingItem;
import com.gitjoop.batch.detail.DetailStep;
import com.gitjoop.batch.schedule.BatchStartCheck;
import com.gitjoop.batch.schedule.BatchStartCheckExecutor;
import com.gitjoop.batch.schedule.BatchTimeRules;
import com.gitjoop.batch.schedule.DailyBatchRunner;
import com.gitjoop.batch.schedule.DailyRunAlerts;
import com.gitjoop.batch.schedule.DailyRunTransitions;
import com.gitjoop.batch.schedule.DailySteps;
import com.gitjoop.batch.select.SelectStep;
import com.gitjoop.batch.send.DefaultPrepareStep;
import com.gitjoop.batch.send.DefaultSendStep;
import com.gitjoop.batch.send.PrepareStep;
import com.gitjoop.batch.send.SendStep;
import com.gitjoop.batch.support.Pauser;
import com.gitjoop.core.config.GitjoopProperties;
import com.gitjoop.core.delivery.DeliveryRepository;
import com.gitjoop.core.digest.DigestService;
import com.gitjoop.core.intro.IntroductionRepository;
import com.gitjoop.core.ops.DailyOpsStats;
import com.gitjoop.core.port.OperatorAlertPort;
import com.gitjoop.core.run.DailyRunRepository;
import com.gitjoop.core.run.RunAlertRepository;
import com.gitjoop.core.subscription.SubscriberRepository;
import com.gitjoop.core.testsupport.TestGitjoopProperties;
import com.gitjoop.mail.check.IntegrationCheckService;
import com.gitjoop.mail.render.MailContentRenderer;
import com.gitjoop.mail.send.DailyMailService;
import com.gitjoop.mail.send.MailSender;
import jakarta.persistence.EntityManager;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * TE-006 하루 배치·발송 인수 테스트의 공용 도우미.
 *
 * <p>스케줄러({@code @Scheduled})는 인수 테스트에서 꺼져 있으므로, tick이 부르는 {@link DailyBatchRunner#tick()}을 시계를
 * 옮겨 가며 직접 부른다(05:00 → 08:00 → 08:05). 한 번의 tick은 행 만들기·08:05 규칙을 보고 오늘 단계를 할 수 있는 데까지
 * 같은 스레드에서 끝까지 돈다. 앱 시작은 {@link DailyBatchRunner#finishStuckSends()}로 흉내 낸다
 * (스케줄러가 tick마다 단계를 진행하기 전에 부르는 것과 같음).
 *
 * <p>단계는 모두 실제 구현(BE-002·004·005·012·013·015)이고, 외부 연동만 가짜다. 미리보기 설정은 앱 설정값
 * ({@code gitjoop.mail.preview-mode}, 기본 켜짐)이라 테스트 컨텍스트에서는 바꿀 수 없다. 그래서 "설정을 끄고 다시 시작한 앱"은
 * 설정값만 바꾼 {@link DefaultPrepareStep}을 끼운 {@link DailyBatchRunner}를 새로 만들어 흉내 낸다({@link #runner}).
 */
abstract class DailyAcceptanceTest extends AcceptanceTest {

    static final String OPERATOR = TestGitjoopProperties.OPERATOR_ADDRESS_VALUE;
    static final String SITE_SUBJECT_PREFIX = "[깃줍] ";
    static final String ALERT_SUBJECT_PREFIX = "[깃줍 운영] ";

    /** 1위 레포의 hook (F-031 미리보기 문구 확인용). */
    static final String FIRST_HOOK = "1위 레포를 한 줄로 설명하는 hook";

    @Autowired
    protected DailyBatchRunner runner;

    @Autowired
    protected CollectStep collectStep;

    @Autowired
    protected SelectStep selectStep;

    @Autowired
    protected DetailStep detailStep;

    @Autowired
    protected AnalyzeStep analyzeStep;

    @Autowired
    protected PrepareStep prepareStep;

    @Autowired
    protected SendStep sendStep;

    @Autowired
    protected DailyRunTransitions transitions;

    @Autowired
    protected OperatorAlertPort alerts;

    @Autowired
    protected GitjoopProperties properties;

    @Autowired
    private DailyRunRepository runs;

    @Autowired
    private IntroductionRepository introductions;

    @Autowired
    private DigestService digests;

    @Autowired
    private RunAlertRepository runAlerts;

    @Autowired
    private SubscriberRepository subscriberRepository;

    @Autowired
    private DeliveryRepository deliveryRepository;

    @Autowired
    private MailContentRenderer mailContents;

    @Autowired
    private EntityManager em;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private ObjectProvider<IntegrationCheckService> integrationCheck;

    @Autowired
    private ObjectProvider<Pauser> pausers;

    @Autowired
    private BatchStartCheckExecutor startCheckExecutor;

    @Autowired
    private DailyOpsStats opsStats;

    // ── 준비 ─────────────────────────────────────────────────

    /**
     * 정상 하루: Trending 25개, 탑10 레포의 GitHub 응답, 스키마에 맞는 AI 응답(1위만 {@link #FIRST_HOOK}).
     * 그래서 탑10 10개가 모두 전체 소개가 된다.
     */
    void givenNormalDay() {
        givenNormalDay(TrendingFixtures.normal());
    }

    void givenNormalDay(List<TrendingItem> items) {
        trending.respondWith(items);
        items.stream().filter(i -> i.rank() <= 10).forEach(i -> github.givenRepo(i.fullName()));
        llm.forPrompt("- 이름: " + items.getFirst().fullName() + "\n", Behavior.success(analysis(FIRST_HOOK)));
        llm.defaultBehavior(Behavior.success(analysis("다른 레포의 hook")));
    }

    static String analysis(String hook) {
        return """
                {"hook":"%s","oneLiner":"한 줄 소개","easyExplanation":"쉬운 설명","reason":"지금 뜨는 이유",\
                "detail":{"overview":["자세한 설명"],"sections":[{"title":"이렇게 써요","blocks":[{"type":"paragraph","text":"명령 하나로 시작해요"}]}],"extras":[],"recentChanges":[],"who":[],"notes":[]}}""".formatted(hook);
    }

    // ── 실행 ─────────────────────────────────────────────────

    LocalDate today() {
        return clock.today();
    }

    /** 오늘 그 시각으로 시계를 맞추고 tick 1번. */
    void tickAt(LocalTime time) {
        tickAt(runner, today(), time);
    }

    void tickAt(DailyBatchRunner r, LocalTime time) {
        tickAt(r, today(), time);
    }

    void tickAt(DailyBatchRunner r, LocalDate date, LocalTime time) {
        clock.set(date, time);
        r.tick();
    }

    /** 05:00 → 08:00 → 08:05로 하루를 돈다. */
    void runWholeDay(DailyBatchRunner r, LocalDate date) {
        tickAt(r, date, LocalTime.of(5, 0));
        tickAt(r, date, LocalTime.of(8, 0));
        tickAt(r, date, LocalTime.of(8, 5));
    }

    /** 미리보기 설정값만 바꾼 앱(설정 변경 + 재시작)의 runner. 나머지 단계는 앱의 빈 그대로. */
    DailyBatchRunner runner(boolean previewMode) {
        return runner(previewMode, sendStep);
    }

    DailyBatchRunner runner(boolean previewMode, SendStep send) {
        return runner(analyzeStep, prepareStepWithPreview(previewMode), send);
    }

    DailyBatchRunner runner(AnalyzeStep analyze, PrepareStep prepare, SendStep send) {
        return new DailyBatchRunner(
                new DailySteps(collectStep, selectStep, detailStep, analyze, prepare, send),
                transitions,
                new DailyRunAlerts(alerts, runAlerts, clock),
                introductions,
                new BatchTimeRules(clock, properties),
                new BatchStartCheck(integrationCheck, startCheckExecutor),
                opsStats);
    }

    /** 설정의 미리보기 값만 바꾼 {@link DefaultPrepareStep}. 실제 빈처럼 한 트랜잭션에서 돈다. */
    PrepareStep prepareStepWithPreview(boolean previewMode) {
        GitjoopProperties p = withPreview(previewMode);
        DefaultPrepareStep step = new DefaultPrepareStep(runs, introductions, digests, p, em, clock);
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        return runId -> tx.executeWithoutResult(s -> step.run(runId));
    }

    /**
     * 실제 발송 단계와 같고, 메일만 {@code sender}로 보낸다. 대기 도구는 앱의 발송 단계와 같은 {@link #pauser}
     * (기다리지 않고 기록만)이고, 속도·429 재시도 횟수는 설정 기본값이다 (TE-011, gitjoop-docs#86).
     */
    SendStep sendStepWith(MailSender sender) {
        DailyMailService mail = new DailyMailService(mailContents, sender, properties, subscriberRepository);
        return new DefaultSendStep(
                runs,
                digests,
                mail,
                deliveryRepository,
                subscriberRepository,
                em,
                clock,
                transactionManager,
                pausers,
                properties);
    }

    private GitjoopProperties withPreview(boolean previewMode) {
        GitjoopProperties p = properties;
        GitjoopProperties.Mail mail = new GitjoopProperties.Mail(
                previewMode, p.mail().operatorAddress(), p.mail().fromAddress());
        return new GitjoopProperties(
                p.publicBaseUrl(),
                p.site(),
                mail,
                p.schedule(),
                p.llm(),
                p.subscription(),
                p.bounce(),
                p.theme(),
                p.secrets(),
                p.describe(),
                p.analyze(),
                p.send(),
                p.repoInfo());
    }

    // ── 확인 ─────────────────────────────────────────────────

    /** 정기 메일(미리보기 포함). 운영자 알림은 빼고. */
    List<SentMail> dailyMails() {
        return mailSender.sent().stream()
                .filter(m -> m.mail().subject().startsWith(SITE_SUBJECT_PREFIX))
                .toList();
    }

    List<SentMail> dailyMailsTo(String email) {
        return dailyMails().stream().filter(m -> m.mail().to().equals(email)).toList();
    }

    /**
     * 운영자 알림(가짜 {@code OperatorAlertPort} 기록, BE-031). 알림은 디스코드로만 가므로 부를 때마다
     * 운영자 알림 메일이 0통인지도 확인한다(DEC-26).
     */
    List<Alert> sentAlerts() {
        assertThat(alertMails()).as("운영자 알림은 메일로 보내지 않는다 (DEC-26)").isEmpty();
        return operatorAlerts.sent();
    }

    /** 메일로 나간 운영자 알림(제목 {@code [깃줍 운영] …}). BE-031부터 늘 0통이어야 한다. */
    List<SentMail> alertMails() {
        return mailSender.sent().stream()
                .filter(m -> m.mail().subject().startsWith(ALERT_SUBJECT_PREFIX))
                .toList();
    }

    Map<String, Object> runRow(LocalDate date) {
        return jdbc.queryForMap("select * from daily_run where run_date = ?", date);
    }

    String status(LocalDate date) {
        return (String) runRow(date).get("status");
    }

    int count(String sql, Object... args) {
        Integer n = jdbc.queryForObject(sql, Integer.class, args);
        return n == null ? 0 : n;
    }
}
