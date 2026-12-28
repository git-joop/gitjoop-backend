package com.gitjoop.acceptance.support;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.acceptance.support.FakeLlmClient.Behavior;
import com.gitjoop.acceptance.support.RecordingMailSender.SentMail;
import com.gitjoop.batch.collect.TrendingItem;
import com.gitjoop.batch.schedule.DailyBatchRunner;
import com.gitjoop.core.testsupport.MutableClock;
import com.gitjoop.core.testsupport.TestGitjoopProperties;
import com.gitjoop.core.view.MoleFace;
import com.gitjoop.mail.send.OutgoingMail;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.jsoup.Jsoup;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * 여러 날을 이어 돌리는 인수 테스트 도우미 (TE-023). 날마다 가짜 Trending 목록을 바꿔 실제 하루 배치를 돌린다.
 *
 * <ul>
 *   <li>하루({@link #runDay}): {@link #prepare}로 그날 가짜 연동을 정하고 {@link #run}으로 {@link DailyBatchRunner#tick()}을
 *       05:00 → 08:00 → 08:05에 부른다. 수집·선별·상세 수집·AI·메일 준비·발송이 모두 실제 단계다. 미리보기 설정은 기본값(켜짐)이라
 *       그날 메일은 운영자 주소로 1통 가고 그날은 공개된 날({@code SENT})이 된다.</li>
 *   <li>{@link #prepare}는 가짜 GitHub·LLM 기록을 비우고 그날 탑10 레포마다 기본 응답(README {@code # 이름\n\nREADME})과 AI 분석 결과
 *       ({@link #hookOf}·{@link #oneLinerOf})를 정한다. 테스트는 {@link #prepare} 뒤에 레포 하나의 응답을 바꾸고 {@link #run}을 부른다.
 *       그래서 {@code llm.requests()}에는 그날 요청만 남는다.</li>
 *   <li>수집 실패한 날은 {@link #collectFails}, 아예 돌리지 않은 날은 건너뛴다.</li>
 * </ul>
 * 레포 이름은 다른 레포 이름의 앞부분이 되지 않게 정한다(예: {@code kept/k01}). 메일 글에서 이름으로 줄을 찾기 때문이다.
 */
public final class MultiDayRunner {

    /** 운영자 주소: 미리보기 메일을 받는다. */
    public static final String OPERATOR = TestGitjoopProperties.OPERATOR_ADDRESS_VALUE;

    /** Trending 목록 길이(11위 아래 포함). */
    public static final int LIST_SIZE = TrendingFixtures.NORMAL_SIZE;

    private static final String SUBJECT_PREFIX = "[깃줍] ";
    private static final String NEW_TITLE = "━━ 새로 들어온 저장소 ━━";
    private static final String STAY_TITLE = "━━ 계속 있는 저장소 ━━";
    private static final String FOOTER_RULE = "──────────";

    private final MutableClock clock;
    private final FakeTrendingClient trending;
    private final FakeGitHubClient github;
    private final FakeLlmClient llm;
    private final RecordingMailSender mailSender;
    private final DailyBatchRunner runner;
    private final JdbcTemplate jdbc;

    public MultiDayRunner(
            MutableClock clock,
            FakeTrendingClient trending,
            FakeGitHubClient github,
            FakeLlmClient llm,
            RecordingMailSender mailSender,
            DailyBatchRunner runner,
            JdbcTemplate jdbc) {
        this.clock = clock;
        this.trending = trending;
        this.github = github;
        this.llm = llm;
        this.mailSender = mailSender;
        this.runner = runner;
        this.jdbc = jdbc;
    }

    // ── 목록 ─────────────────────────────────────────────────

    /**
     * 그날 Trending 목록: {@code top10}이 1위부터, {@code below}가 11위부터, 나머지는 {@code filler/f{순위}}로 {@link #LIST_SIZE}개까지 채운다.
     * 채움 레포는 날마다 11위 아래에만 있어 소개되지 않는다.
     */
    public static List<TrendingItem> list(List<String> top10, String... below) {
        assertThat(top10).as("탑10 이름 수").hasSize(10);
        assertThat(new HashSet<>(top10)).as("탑10 이름이 겹치지 않음").hasSize(10);
        List<TrendingItem> items = new ArrayList<>();
        for (String name : top10) {
            items.add(TrendingFixtures.item(items.size() + 1, name));
        }
        for (String name : below) {
            items.add(TrendingFixtures.item(items.size() + 1, name));
        }
        while (items.size() < LIST_SIZE) {
            int rank = items.size() + 1;
            items.add(TrendingFixtures.item(rank, "filler/f%02d".formatted(rank)));
        }
        return List.copyOf(items);
    }

    /** {@code owner/{prefix}01} … {@code owner/{prefix}{count}} (두 자리 번호). */
    public static List<String> names(String owner, String prefix, int count) {
        List<String> names = new ArrayList<>();
        for (int i = 1; i <= count; i++) {
            names.add("%s/%s%02d".formatted(owner, prefix, i));
        }
        return List.copyOf(names);
    }

    /** 여러 이름 목록을 이어 붙인다. */
    @SafeVarargs
    public static List<String> concat(List<String>... parts) {
        return Arrays.stream(parts).flatMap(List::stream).toList();
    }

    // ── AI 응답 ───────────────────────────────────────────────

    public static String hookOf(String fullName) {
        return fullName + " 을 한 줄로 줍는 hook";
    }

    public static String oneLinerOf(String fullName) {
        return fullName + " 한 줄 소개";
    }

    /** 사용자 프롬프트에서 그 레포를 가리키는 줄 (전체 소개·다시 돌아온 소개 입력 모두). */
    public static String promptKey(String fullName) {
        return "- 이름: " + fullName + "\n";
    }

    /** 전체 소개 형식의 AI 응답. 근거가 없어 {@code reason}은 저장되지 않는다(DEC-13). */
    public static String analysis(String fullName) {
        return """
                {"hook":"%s","oneLiner":"%s","easyExplanation":"쉬운 설명","reason":"지금 뜨는 이유",\
                "detail":{"overview":["자세한 설명"],"sections":[{"title":"이렇게 써요","blocks":[{"type":"paragraph","text":"명령 하나로 시작해요"}]}],"extras":[],"recentChanges":[],"who":[],"notes":[]}}""".formatted(hookOf(fullName), oneLinerOf(fullName));
    }

    /** 다시 돌아온 소개 형식의 AI 응답. */
    public static String returnAnalysis(String hook, String reason, String... evidenceIds) {
        String ids = Arrays.stream(evidenceIds).map(id -> "\"" + id + "\"").collect(Collectors.joining(","));
        return """
                {"hook":"%s","reason":"%s","evidenceIds":[%s]}""".formatted(hook, reason, ids);
    }

    // ── 실행 ─────────────────────────────────────────────────

    /** 그날 가짜 연동을 정한다: Trending 목록, 탑10 레포의 GitHub 기본 응답과 AI 분석 결과. GitHub·LLM 기록을 비운다. */
    public void prepare(List<TrendingItem> items) {
        trending.respondWith(items);
        github.reset();
        llm.reset();
        for (TrendingItem item : items) {
            if (item.rank() <= 10) {
                github.givenRepo(item.fullName());
                llm.forPrompt(promptKey(item.fullName()), Behavior.success(analysis(item.fullName())));
            }
        }
    }

    /** {@link #prepare}로 정한 대로 그날 하루를 돌린다(05:00 → 08:00 → 08:05). 메일 준비와 발송이 끝났는지 확인한다. */
    public void run(LocalDate date) {
        tick(date, LocalTime.of(5, 0));
        assertThat(status(date)).as("%s 메일 준비 끝", date).isEqualTo("READY");
        tick(date, LocalTime.of(8, 0));
        tick(date, LocalTime.of(8, 5));
        assertThat(status(date)).as("%s 발송 끝", date).isEqualTo("SENT");
    }

    public void runDay(LocalDate date, List<TrendingItem> items) {
        prepare(items);
        run(date);
    }

    /** 그날 05:00 수집이 네트워크 오류로 실패한다({@code COLLECT_FAILED}). */
    public void collectFails(LocalDate date) {
        trending.failWithNetworkError();
        tick(date, LocalTime.of(5, 0));
        assertThat(status(date)).as("%s 수집 실패", date).isEqualTo("COLLECT_FAILED");
    }

    public String status(LocalDate date) {
        return jdbc.queryForObject("select status from daily_run where run_date = ?", String.class, date);
    }

    private void tick(LocalDate date, LocalTime time) {
        clock.set(date, time);
        runner.tick();
    }

    // ── 확인: 메일 ────────────────────────────────────────────

    /** 그날 운영자 주소로 간 정기 메일 1통 (제목 {@code [깃줍] M/D …}). */
    public OutgoingMail mailOn(LocalDate date) {
        String prefix = SUBJECT_PREFIX + date.getMonthValue() + "/" + date.getDayOfMonth() + " ";
        List<OutgoingMail> mails = mailSender.sentTo(OPERATOR).stream()
                .map(SentMail::mail)
                .filter(m -> m.subject().startsWith(prefix))
                .toList();
        assertThat(mails).as("%s 정기 메일", date).hasSize(1);
        return mails.getFirst();
    }

    /** 메일 글의 "새로 들어온 레포" 섹션 (없으면 빈 글자). */
    public static String newSection(String text) {
        int start = text.indexOf(NEW_TITLE);
        if (start < 0) {
            return "";
        }
        int end = text.indexOf(STAY_TITLE, start);
        return text.substring(start, end < 0 ? text.indexOf(FOOTER_RULE, start) : end);
    }

    /** 메일 글의 "계속 있는 레포" 섹션 (없으면 빈 글자). */
    public static String staySection(String text) {
        int start = text.indexOf(STAY_TITLE);
        if (start < 0) {
            return "";
        }
        return text.substring(start, text.indexOf(FOOTER_RULE, start));
    }

    /** "계속 있는 레포" 섹션의 줄(주소 줄 빼고): {@code 4위 owner/name 5일째 · 2위→4위 · v2.0 릴리스}. 순서 그대로. */
    public static List<String> stayLines(String text) {
        return staySection(text)
                .lines()
                .filter(l -> !l.isBlank() && !l.startsWith(" ") && !l.equals(STAY_TITLE))
                .toList();
    }

    /** 그 레포의 계속 있는 레포 줄. 없으면 실패한다. */
    public static String stayLine(String text, String fullName) {
        List<String> lines = stayLines(text).stream()
                .filter(l -> l.contains(" " + fullName + " "))
                .toList();
        assertThat(lines)
                .as("계속 있는 레포 줄 %s (섹션: %s)", fullName, staySection(text))
                .hasSize(1);
        return lines.getFirst();
    }

    /** "새로 들어온 레포" 섹션에서 그 레포 카드(또는 짧은 소개 한 줄)의 글: 순위 줄부터 다음 카드 앞까지. */
    public static String newCard(String text, String fullName) {
        String section = newSection(text);
        int name = section.indexOf(fullName);
        assertThat(name).as("새로 들어온 레포 섹션의 %s (섹션: %s)", fullName, section).isGreaterThanOrEqualTo(0);
        int start = section.lastIndexOf("\n\n", name);
        int nextRank = section.indexOf("\n\n", name);
        return section.substring(start < 0 ? 0 : start, nextRank < 0 ? section.length() : nextRank)
                .strip();
    }

    /** 메일 HTML의 카드 표정 그림 대체 글(문서 순서). 머리말·빈손 그림은 뺀다. */
    public static List<String> cardFaceAlts(String html) {
        Set<String> cardAlts = Set.of(MoleFace.CHEERING.alt(), MoleFace.SURPRISED.alt(), MoleFace.RELIEVED.alt());
        return Jsoup.parse(html).select("img[alt]").eachAttr("alt").stream()
                .filter(cardAlts::contains)
                .toList();
    }

    /** 메일 HTML의 숨은 미리보기 문구(본문 맨 앞 {@code div}). */
    public static String preheader(String html) {
        return Jsoup.parse(html).body().child(0).text();
    }

    // ── 확인: DB ─────────────────────────────────────────────

    /** 그날 그 레포의 소개 행: 구분·분량·분석 상태·짧은 소개 사유. 없으면 실패한다. */
    public Map<String, Object> introduction(LocalDate date, String fullName) {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                select i.rank, i.entry_kind, i.planned_volume, i.volume, i.analysis_status, i.short_reason
                from introduction i
                join daily_run d on d.id = i.run_id
                join repository r on r.id = i.repo_id
                where d.run_date = ? and r.full_name = ?
                """, date, fullName);
        assertThat(rows).as("%s %s 소개 행", date, fullName).hasSize(1);
        return rows.getFirst();
    }

    /** 글에 나오는 이름들을 나온 순서로 늘어놓는다. 나오지 않은 이름은 실패한다. */
    public static List<String> orderOfAppearance(String text, List<String> fullNames) {
        for (String name : fullNames) {
            assertThat(text).as("%s가 나온다", name).contains(name);
        }
        return fullNames.stream()
                .sorted((a, b) -> Integer.compare(text.indexOf(a), text.indexOf(b)))
                .toList();
    }
}
