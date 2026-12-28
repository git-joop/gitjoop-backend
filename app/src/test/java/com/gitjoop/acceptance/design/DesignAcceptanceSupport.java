package com.gitjoop.acceptance.design;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.gitjoop.acceptance.support.AcceptanceTest;
import com.gitjoop.acceptance.support.FakeLlmClient.Behavior;
import com.gitjoop.acceptance.support.MailLinks;
import com.gitjoop.acceptance.support.MvcHelpers;
import com.gitjoop.acceptance.support.RecordingMailSender.SentMail;
import com.gitjoop.acceptance.support.TrendingFixtures;
import com.gitjoop.batch.collect.TrendingItem;
import com.gitjoop.batch.schedule.DailyBatchRunner;
import com.gitjoop.mail.send.OutgoingMail;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

/**
 * TE-014 디자인 규칙·첫 화면 인수 테스트 공용 도우미 (F-043, F-029, DEC-31, DEC-33).
 *
 * <ul>
 *   <li>화면: {@code MockMvc}로 앱 전체에 요청하고 렌더링된 HTML을 jsoup으로 본다. 브라우저는 쓰지 않는다(03-frontend-stack.md §3).</li>
 *   <li>하루: 실제 하루 배치({@link DailyBatchRunner}의 tick, 05:00 → 08:00 → 08:05)를 가짜 Trending·GitHub·AI로 돌린다. 직전 순위는
 *       선별 단계가 직전 성공 수집에서 채우므로, 표정(DEC-33)은 실제 이력에서 나온다.</li>
 *   <li>메일: 미리보기 설정은 기본값(켜짐)이라 05:00 tick이 그날을 미리보기로 고정한다. 구독자에게 가는 정기 메일을 보려면 메일 준비 뒤
 *       {@code daily_run.preview}를 끄고 08:00 tick을 돌린다(TE-008 {@code MailAcceptanceSupport}와 같은 방법).</li>
 *   <li>테마: 클래스패스 {@code theme/theme.yml}(실제 파일)을 SnakeYAML로 읽는다.</li>
 * </ul>
 */
public abstract class DesignAcceptanceSupport extends AcceptanceTest {

    /** 정기 메일 받는 구독자. */
    protected static final String SUBSCRIBER = "design-reader@example.com";

    /** 정기 메일 제목 머리. 운영자 알림({@code [깃줍 운영]})과 구분한다. */
    private static final String DAILY_SUBJECT_PREFIX = "[깃줍] ";

    /** 환영 메일 제목 (04-ui-design.md §8.3). */
    private static final String WELCOME_SUBJECT = "[깃줍] 구독을 환영해요";

    @Autowired
    protected DailyBatchRunner runner;

    // ── 하루 배치 ─────────────────────────────────────────────

    /** 기본 Trending 25개({@code owner{n}/repo{n}}). */
    protected static List<TrendingItem> normalDay() {
        return TrendingFixtures.normal();
    }

    /** 기본 25개에서 {@code ranks} 순위만 직전에 없던 새 레포({@code fresh{n}/new{n}})로 바꾼 목록. */
    protected static List<TrendingItem> dayWithNewRepos(int... ranks) {
        List<TrendingItem> items = new ArrayList<>(TrendingFixtures.normal());
        for (int rank : ranks) {
            items.set(rank - 1, TrendingFixtures.item(rank, newRepo(rank)));
        }
        return List.copyOf(items);
    }

    protected static String newRepo(int rank) {
        return "fresh" + rank + "/new" + rank;
    }

    /** 각 레포의 AI 분석 결과 {@code hook}. */
    protected static String hookOf(String fullName) {
        return fullName + " 을 한 줄로 줍는 hook";
    }

    /**
     * 그날 하루를 실제 배치로 돌린다: 05:00 수집~메일 준비, 미리보기 끄기, 08:00 발송, 08:05. 탑10 레포마다 GitHub 응답과 AI 분석
     * 결과({@link #hookOf})를 준다. 발송 대상은 그때의 활성 구독자다.
     */
    protected void runDay(LocalDate date, List<TrendingItem> items) {
        runDay(date, items, () -> {});
    }

    /** {@link #runDay(LocalDate, List)}와 같되, 기본 응답을 정한 뒤 05:00 전에 {@code adjust}로 가짜 연동을 바꾼다(예: 상세 수집 실패). */
    protected void runDay(LocalDate date, List<TrendingItem> items, Runnable adjust) {
        trending.respondWith(items);
        for (TrendingItem item : items.subList(0, 10)) {
            github.givenRepo(item.fullName());
            llm.forPrompt("- 이름: " + item.fullName() + "\n", Behavior.success(analysis(hookOf(item.fullName()))));
        }
        adjust.run();
        tick(date, LocalTime.of(5, 0));
        assertThat(status(date)).as("%s 메일 준비 끝", date).isEqualTo("READY");
        jdbc.update("update daily_run set preview = false where run_date = ?", date);
        tick(date, LocalTime.of(8, 0));
        tick(date, LocalTime.of(8, 5));
        assertThat(status(date)).as("%s 발송 끝", date).isEqualTo("SENT");
    }

    /** 그날 {@link #SUBSCRIBER}에게 간 정기 메일 1통. */
    protected OutgoingMail dailyMailOn(LocalDate date) {
        String subjectDate = date.getMonthValue() + "/" + date.getDayOfMonth() + " ";
        List<OutgoingMail> mails = mailSender.sentTo(SUBSCRIBER).stream()
                .map(SentMail::mail)
                .filter(m -> m.subject().startsWith(DAILY_SUBJECT_PREFIX + subjectDate))
                .toList();
        assertThat(mails).as("%s 정기 메일", date).hasSize(1);
        return mails.getFirst();
    }

    /** 구독을 신청(동의 포함)하고 그 주소로 간 인증 메일 1통. */
    protected OutgoingMail verificationMail(String email) throws Exception {
        mvc.perform(post("/subscribe").param("email", email).param("consent", "true"))
                .andReturn();
        List<SentMail> mails = mailSender.sentTo(email);
        assertThat(mails).as("인증 메일").hasSize(1);
        return mails.getFirst().mail();
    }

    /** 신청 → 인증 메일의 링크 → 확인(POST)까지 마친 W4 인증 완료 화면. 환영 메일은 이 응답 전에 이미 나가 있다. */
    protected Page subscribeAndVerify(String email) throws Exception {
        Matcher token = MailLinks.VERIFY_URL.matcher(verificationMail(email).text());
        assertThat(token.find()).as("%s 인증 메일의 인증 주소", email).isTrue();
        return perform(post("/subscribe/verify").param("token", token.group(1)));
    }

    /** 그 주소로 간 환영 메일 1통. */
    protected OutgoingMail welcomeMail(String email) {
        List<OutgoingMail> mails = mailSender.sentTo(email).stream()
                .map(SentMail::mail)
                .filter(m -> m.subject().equals(WELCOME_SUBJECT))
                .toList();
        assertThat(mails).as("%s 환영 메일", email).hasSize(1);
        return mails.getFirst();
    }

    /** 그날 그 레포의 소개 행: 구분({@code entry_kind})과 최종 분량({@code volume}). */
    protected Map<String, Object> introductionOn(LocalDate date, String fullName) {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                select i.rank, i.entry_kind, i.volume
                from introduction i
                join daily_run d on d.id = i.run_id
                join repository r on r.id = i.repo_id
                where d.run_date = ? and r.full_name = ?
                """, date, fullName);
        assertThat(rows).as("%s %s 소개 행", date, fullName).hasSize(1);
        return rows.getFirst();
    }

    private void tick(LocalDate date, LocalTime time) {
        clock.set(date, time);
        runner.tick();
    }

    private String status(LocalDate date) {
        return jdbc.queryForObject("select status from daily_run where run_date = ?", String.class, date);
    }

    private static String analysis(String hook) {
        return """
                {"hook":"%s","oneLiner":"한 줄 소개","easyExplanation":"쉬운 설명","reason":"지금 뜨는 이유",\
                "detail":{"overview":["자세한 설명"],"sections":[{"title":"이렇게 써요","blocks":[{"type":"paragraph","text":"명령 하나로 시작해요"}]}],"extras":[],"recentChanges":[],"who":[],"notes":[]}}""".formatted(hook);
    }

    // ── 화면 ─────────────────────────────────────────────────

    /** 화면 응답: 상태 코드, 뷰 이름(없으면 null), Content-Type, 본문 글자, 파싱한 문서. */
    protected record Page(int status, String view, String contentType, String html, Document doc) {

        static Page of(MvcResult result) throws Exception {
            String html = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
            return new Page(
                    result.getResponse().getStatus(),
                    MvcHelpers.viewName(result),
                    result.getResponse().getContentType(),
                    html,
                    Jsoup.parse(html));
        }
    }

    protected Page open(String path) throws Exception {
        return perform(get(path));
    }

    protected Page perform(MockHttpServletRequestBuilder request) throws Exception {
        return Page.of(mvc.perform(request).andReturn());
    }

    // ── 테마 ─────────────────────────────────────────────────

    /** 클래스패스 {@code theme/theme.yml}(실제 테마 파일)의 내용. */
    protected static String realThemeYaml() {
        try (InputStream in = DesignAcceptanceSupport.class.getClassLoader().getResourceAsStream("theme/theme.yml")) {
            assertThat(in).as("theme/theme.yml").isNotNull();
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * {@code colors.<scheme>} 아래 토큰과 값, 파일에 적힌 순서대로. SnakeYAML({@link SafeConstructor})로 읽어 끝에 주석을 단 줄·작은따옴표·따옴표
     * 없는 값도 빠뜨리지 않고, 값이 글자가 아니면(맵·숫자 등) 실패한다. 앱의 {@code ThemeLoader}는 쓰지 않는다(검사 대상과 같은 코드로 읽지 않음).
     */
    protected static Map<String, String> themeColors(String yaml, String scheme) {
        Object root = new Yaml(new SafeConstructor(new LoaderOptions())).load(yaml);
        assertThat(root).as("theme.yml 맨 위").isInstanceOf(Map.class);
        Object colors = ((Map<?, ?>) root).get("colors");
        assertThat(colors).as("theme.yml colors").isInstanceOf(Map.class);
        Object schemeColors = ((Map<?, ?>) colors).get(scheme);
        assertThat(schemeColors).as("theme.yml colors.%s", scheme).isInstanceOf(Map.class);
        Map<String, String> tokens = new LinkedHashMap<>();
        ((Map<?, ?>) schemeColors).forEach((token, value) -> {
            assertThat(value).as("theme.yml colors.%s.%s 값은 글자", scheme, token).isInstanceOf(String.class);
            tokens.put(String.valueOf(token), (String) value);
        });
        assertThat(tokens).as("theme.yml colors.%s", scheme).isNotEmpty();
        return tokens;
    }

    /** {@code colors.light}의 {@code token} 값 하나만 {@code value}로 바꾼 theme.yml 내용. */
    protected static String withLightColor(String yaml, String token, String value) {
        Matcher m = Pattern.compile("(?m)^( {4}" + Pattern.quote(token) + ":\\s*\")(#[0-9a-fA-F]{6})\"")
                .matcher(yaml);
        assertThat(m.find()).as("theme.yml에 colors.light.%s 줄이 있다", token).isTrue();
        String changed = yaml.substring(0, m.start(2)) + value + yaml.substring(m.end(2));
        assertThat(themeColors(changed, "light")).containsEntry(token, value);
        assertThat(themeColors(changed, "dark")).isEqualTo(themeColors(yaml, "dark"));
        return changed;
    }

    /** 웹 공통 {@code <head>}의 라이트 {@code :root} 변수(첫 {@code :root} 블록). */
    protected static Map<String, String> lightRootVariables(String html) {
        Matcher root = Pattern.compile(":root\\s*\\{([^}]*)}").matcher(html);
        assertThat(root.find()).as("공통 <head>의 :root 블록").isTrue();
        Map<String, String> vars = new LinkedHashMap<>();
        Matcher v = Pattern.compile("--([a-z0-9-]+):\\s*([^;]+);").matcher(root.group(1));
        while (v.find()) {
            vars.put(v.group(1), v.group(2).trim());
        }
        return vars;
    }
}
