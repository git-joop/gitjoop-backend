package com.gitjoop.acceptance.daily;

import static com.gitjoop.acceptance.support.MultiDayRunner.cardFaceAlts;
import static com.gitjoop.acceptance.support.MultiDayRunner.concat;
import static com.gitjoop.acceptance.support.MultiDayRunner.hookOf;
import static com.gitjoop.acceptance.support.MultiDayRunner.list;
import static com.gitjoop.acceptance.support.MultiDayRunner.names;
import static com.gitjoop.acceptance.support.MultiDayRunner.newCard;
import static com.gitjoop.acceptance.support.MultiDayRunner.newSection;
import static com.gitjoop.acceptance.support.MultiDayRunner.oneLinerOf;
import static com.gitjoop.acceptance.support.MultiDayRunner.preheader;
import static com.gitjoop.acceptance.support.MultiDayRunner.promptKey;
import static com.gitjoop.acceptance.support.MultiDayRunner.returnAnalysis;
import static com.gitjoop.acceptance.support.MultiDayRunner.stayLine;
import static com.gitjoop.acceptance.support.MultiDayRunner.stayLines;
import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.acceptance.support.AcceptanceTest;
import com.gitjoop.acceptance.support.FakeGitHubClient.RepoResponse;
import com.gitjoop.acceptance.support.FakeLlmClient.Behavior;
import com.gitjoop.acceptance.support.MultiDayRunner;
import com.gitjoop.batch.analyze.AnalysisPrompt;
import com.gitjoop.batch.analyze.LlmRequest;
import com.gitjoop.batch.detail.GitHubRelease;
import com.gitjoop.batch.schedule.DailyBatchRunner;
import com.gitjoop.core.port.AlertType;
import com.gitjoop.core.view.MoleFace;
import com.gitjoop.mail.send.OutgoingMail;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * TE-023: 새로 들어온 레포 7일 기준을 앱 전체(수집 → 선별 → 상세 수집 → AI → 메일)로 확인한다 (DEC-3, DEC-6, DEC-22, DEC-33).
 * 하루는 {@link MultiDayRunner}가 실제 하루 배치로 돌리고, 결과는 그날 운영자 주소로 간 메일(미리보기 설정 기본값)로 본다.
 * 웹·환영 메일·관리 화면 시나리오는 {@code web}·{@code welcome}·{@code admin} 패키지의 {@code NewEntry*AcceptanceTest}이다.
 */
class NewEntryAcceptanceTest extends AcceptanceTest {

    private static final LocalDate DEC_1 = LocalDate.of(2026, 12, 1);
    private static final LocalDate DEC_2 = LocalDate.of(2026, 12, 2);
    private static final LocalDate DEC_3 = LocalDate.of(2026, 12, 3);
    private static final LocalDate DEC_4 = LocalDate.of(2026, 12, 4);
    private static final LocalDate DEC_5 = LocalDate.of(2026, 12, 5);
    private static final LocalDate DEC_6 = LocalDate.of(2026, 12, 6);
    private static final LocalDate DEC_7 = LocalDate.of(2026, 12, 7);
    private static final LocalDate DEC_8 = LocalDate.of(2026, 12, 8);
    private static final LocalDate DEC_9 = LocalDate.of(2026, 12, 9);
    private static final LocalDate DEC_10 = LocalDate.of(2026, 12, 10);

    private static final String RETURN_TAG = "다시 왔어요";
    private static final String NO_REASON = " 이번에 돌아온 이유는 확인하지 못했어요.";

    @Autowired
    private DailyBatchRunner runner;

    private MultiDayRunner days;

    @BeforeEach
    void multiDayRunner() {
        days = new MultiDayRunner(clock, trending, github, llm, mailSender, runner, jdbc);
    }

    // ── 1. 7일 경계 (F-018) ─────────────────────────────────────

    /** 12/1에 탑10이던 A·B 묶음 중 A는 12/7(6일 뒤)에, B는 12/8(7일 뒤)에 다시 탑10에 든다. */
    private static final List<String> SIX_DAYS = names("six", "a", 5);

    private static final List<String> SEVEN_DAYS = names("seven", "b", 5);
    private static final List<String> OTHERS = names("other", "c", 5);

    @Test
    @DisplayName("F-018: 마지막 탑10이 12/1이면 12/7(6일 뒤)은 계속 있는 레포 한 줄, 12/8(7일 뒤)은 새로 들어온 레포다")
    void sevenDayBoundary() {
        days.runDay(DEC_1, list(concat(SIX_DAYS, SEVEN_DAYS)));
        days.runDay(DEC_7, list(concat(SIX_DAYS, OTHERS)));
        days.runDay(DEC_8, list(concat(SEVEN_DAYS, SIX_DAYS)));

        assertBoundary();
    }

    @Test
    @DisplayName("F-018: 12/2~12/6에 수집 실패한 날과 11위로 머문 날이 있어도 6일 뒤는 계속 있는 레포, 7일 뒤는 새로 들어온 레포다")
    void sevenDayBoundaryCountsFailedDaysAndIgnoresRank11() {
        days.runDay(DEC_1, list(concat(SIX_DAYS, SEVEN_DAYS)));
        days.collectFails(DEC_2);
        // 12/3 성공한 수집: 7일 뒤에 돌아올 레포 하나는 11위, 6일 뒤에 돌아올 레포 하나는 12위에 머문다(탑10에 있었던 날이 아님)
        days.runDay(DEC_3, list(concat(OTHERS, names("third", "t", 5)), SEVEN_DAYS.getFirst(), SIX_DAYS.getFirst()));
        days.collectFails(DEC_4);
        days.collectFails(DEC_5);
        days.collectFails(DEC_6);
        days.runDay(DEC_7, list(concat(SIX_DAYS, OTHERS)));
        days.runDay(DEC_8, list(concat(SEVEN_DAYS, SIX_DAYS)));

        assertBoundary();
    }

    private void assertBoundary() {
        String dec7 = days.mailOn(DEC_7).text();
        for (String name : SIX_DAYS) {
            assertThat(days.introduction(DEC_7, name))
                    .as("12/7 %s (마지막 탑10 12/1, 6일 뒤)", name)
                    .containsEntry("entry_kind", "STAYING")
                    .containsEntry("volume", "LINE");
            assertThat(stayLine(dec7, name)).as("12/7 메일 %s 줄", name).contains(" 7일째");
            assertThat(newSection(dec7)).as("12/7 메일 새로 들어온 레포에 %s 없음", name).doesNotContain(name);
        }
        String dec8 = days.mailOn(DEC_8).text();
        for (String name : SEVEN_DAYS) {
            assertThat(days.introduction(DEC_8, name))
                    .as("12/8 %s (마지막 탑10 12/1, 7일 뒤)", name)
                    .containsEntry("entry_kind", "RETURNED")
                    .containsEntry("planned_volume", "RETURN");
            assertThat(newCard(dec8, name)).as("12/8 메일 %s 카드", name).contains(RETURN_TAG);
            assertThat(stayLines(dec8)).as("12/8 메일 계속 있는 레포에 %s 없음", name).noneMatch(l -> l.contains(name));
        }
        for (String name : SIX_DAYS) {
            assertThat(stayLine(dec8, name)).as("12/8 메일 %s 줄", name).contains(" 8일째");
        }
    }

    // ── 2. 첫 수집일 (F-018, F-031, DEC-33) ──────────────────────

    @Test
    @DisplayName("F-018·F-031·DEC-33: 탑10 이력이 없는 첫날은 10개 모두 처음 들어온 레포이고 1위 응원, 나머지는 짧은 소개여도 놀란 얼굴이다")
    void firstCollectDay() {
        List<String> top = names("first", "k", 10);
        days.prepare(list(top));
        llm.forPrompt(promptKey(top.get(2)), Behavior.failure());
        days.run(DEC_1);

        OutgoingMail mail = days.mailOn(DEC_1);
        assertThat(mail.subject()).isEqualTo("[깃줍] 12/1 오늘 주운 레포 10개");
        for (String name : top) {
            assertThat(days.introduction(DEC_1, name)).as("12/1 %s", name).containsEntry("entry_kind", "FIRST");
            assertThat(newSection(mail.text())).as("12/1 메일 새로 들어온 레포 %s", name).contains(name);
        }
        assertThat(days.introduction(DEC_1, top.get(2)))
                .as("12/1 3위 AI 실패")
                .containsEntry("volume", "SHORT")
                .containsEntry("short_reason", "AI_FAILED");
        assertThat(newCard(mail.text(), top.get(2)))
                .as("12/1 메일 3위 짧은 소개 한 줄")
                .contains("★ 오늘")
                .doesNotContain(hookOf(top.get(2)));
        List<String> faces = new ArrayList<>();
        faces.add(MoleFace.CHEERING.alt());
        faces.addAll(Collections.nCopies(9, MoleFace.SURPRISED.alt()));
        assertThat(cardFaceAlts(mail.html())).as("12/1 메일 카드 표정(순위순)").isEqualTo(faces);
        assertThat(stayLines(mail.text())).as("12/1 계속 있는 레포 없음").isEmpty();
    }

    // ── 3. 며칠째·순위 변화·릴리스 태그 (F-019, F-021, planning/02 §4.1 ③) ──

    @Test
    @DisplayName("F-019·F-021: 12/3 들어와 12/5·12/6 빠지고 12/7에 있으면 5일째, 직전 2위→오늘 4위, 직전 수집 뒤 v2.0이 나오면 v2.0 릴리스")
    void stayLineDayCountRankMoveAndRelease() {
        String streak = "streak/x";
        String move = "move/y";
        String release = "release/z";
        List<String> plain = names("plain", "p", 7);
        String filler = "fill/q01";
        List<String> threeAndFour = List.of(
                streak,
                plain.get(0),
                move,
                release,
                plain.get(1),
                plain.get(2),
                plain.get(3),
                plain.get(4),
                plain.get(5),
                plain.get(6));
        days.runDay(DEC_3, list(threeAndFour));
        days.runDay(DEC_4, list(threeAndFour));
        days.runDay(DEC_5, list(concat(List.of(move, release), plain, List.of(filler))));
        days.runDay(
                DEC_6,
                list(List.of(
                        plain.get(0),
                        move,
                        plain.get(1),
                        plain.get(2),
                        release,
                        plain.get(3),
                        plain.get(4),
                        plain.get(5),
                        plain.get(6),
                        filler)));
        days.prepare(list(List.of(
                streak,
                plain.get(0),
                plain.get(1),
                move,
                plain.get(2),
                release,
                plain.get(3),
                plain.get(4),
                plain.get(5),
                plain.get(6))));
        // 12/6 상세 수집(05:00 KST) 뒤, 12/7 상세 수집 전에 나온 정식 릴리스
        github.givenRepo(
                release,
                RepoResponse.of(release)
                        .withReleases(List.of(new GitHubRelease(
                                "v2.0",
                                "v2.0",
                                "릴리스 노트",
                                "https://github.com/release/z/releases/tag/v2.0",
                                Instant.parse("2026-12-06T12:00:00Z"),
                                false,
                                false))));
        days.run(DEC_7);

        String text = days.mailOn(DEC_7).text();
        assertThat(stayLine(text, streak))
                .as("12/7 %s 줄 (12/3부터, 직전 수집에 없음)", streak)
                .isEqualTo("1위 streak/x 5일째");
        assertThat(stayLine(text, move)).as("12/7 %s 줄", move).isEqualTo("4위 move/y 5일째 · 2위→4위");
        assertThat(stayLine(text, release)).as("12/7 %s 줄", release).isEqualTo("6위 release/z 5일째 · 5위→6위 · v2.0 릴리스");
        assertThat(days.introduction(DEC_7, streak)).as("12/7 %s", streak).containsEntry("entry_kind", "STAYING");
    }

    // ── 4. 다시 돌아온 소개 (F-021, F-022, F-023, planning/03 §3.3·§4.3) ──

    private static final String README_FIRST = "# back/changed\n\n설치 방법\n";
    private static final String README_LATER = "# back/changed\n\n설치 방법\n\n브라우저 확장 지원\n";

    @Test
    @DisplayName("F-021·F-022·F-023: 다시 돌아온 레포의 AI 입력은 마지막 소개일 수집과 비교한 변화이고, 변화가 없으면 AI 0번에 이유를 확인하지 못했다는 안내다")
    void returnedIntroduction() {
        String changed = "back/changed";
        String same = "back/same";
        List<String> plain = names("plain", "p", 8);
        List<String> firstTop = concat(List.of(changed, same), plain);
        // 12/1 처음 소개(공개), 12/2 계속 있는 레포(README가 바뀜), 12/10 다시 돌아옴(README는 12/2와 같음)
        days.prepare(list(firstTop));
        github.givenRepo(changed, RepoResponse.of(changed).withReadme(README_FIRST));
        days.run(DEC_1);
        days.prepare(list(firstTop));
        github.givenRepo(changed, RepoResponse.of(changed).withReadme(README_LATER));
        days.run(DEC_2);
        List<String> returnTop = concat(List.of(changed), names("new", "n", 4), List.of(same), names("new", "m", 4));
        days.prepare(list(returnTop));
        github.givenRepo(changed, RepoResponse.of(changed).withReadme(README_LATER));
        llm.forPrompt(
                promptKey(changed),
                Behavior.success(returnAnalysis("브라우저 확장을 들고 돌아왔어요", "마지막 소개 뒤 브라우저 확장이 생겼어요.", "readme")));
        days.run(DEC_10);

        assertThat(days.introduction(DEC_10, changed))
                .as("12/10 %s", changed)
                .containsEntry("entry_kind", "RETURNED")
                .containsEntry("volume", "RETURN")
                .containsEntry("analysis_status", "DONE");
        List<LlmRequest> requests = llm.requests().stream()
                .filter(r -> r.userPrompt().contains(promptKey(changed)))
                .toList();
        assertThat(requests).as("12/10 %s AI 요청", changed).singleElement().satisfies(r -> {
            assertThat(r.systemPrompt()).isEqualTo(AnalysisPrompt.RETURN_SYSTEM_PROMPT);
            // 어제쯤(12/2) 수집과 비교했다면 README가 같아 바뀐 부분이 없다
            assertThat(r.userPrompt())
                    .contains("- 마지막 소개일: 2026-12-01")
                    .contains("<readme_diff>")
                    .contains("+브라우저 확장 지원");
        });
        assertThat(llm.requestsContaining(promptKey(same)))
                .as("12/10 변화 없는 %s AI 요청", same)
                .isZero();
        assertThat(days.introduction(DEC_10, same))
                .as("12/10 %s", same)
                .containsEntry("entry_kind", "RETURNED")
                .containsEntry("volume", "RETURN")
                .containsEntry("analysis_status", "NO_CHANGE");

        OutgoingMail mail = days.mailOn(DEC_10);
        assertThat(newCard(mail.text(), changed))
                .as("12/10 메일 %s 카드", changed)
                .contains("1위", RETURN_TAG)
                .contains("브라우저 확장을 들고 돌아왔어요")
                .contains(oneLinerOf(changed))
                .contains("12/1 이후 1번째로 탑10에 돌아왔어요.")
                .contains("그동안 바뀐 점 마지막 소개 뒤 브라우저 확장이 생겼어요.")
                .doesNotContain(NO_REASON.strip());
        assertThat(newCard(mail.text(), same))
                .as("12/10 메일 %s 카드", same)
                .contains("6위", RETURN_TAG)
                .contains(oneLinerOf(same))
                .contains("12/1 이후 1번째로 탑10에 돌아왔어요." + NO_REASON)
                .doesNotContain(hookOf(same))
                .doesNotContain("그동안 바뀐 점");
        List<String> faces = cardFaceAlts(mail.html());
        assertThat(faces).as("12/10 카드 표정 수").hasSize(10);
        assertThat(faces.get(0)).as("12/10 1위 다시 돌아온 레포 표정").isEqualTo(MoleFace.CHEERING.alt());
        assertThat(faces.get(5)).as("12/10 6위 다시 돌아온 레포 표정").isEqualTo(MoleFace.RELIEVED.alt());
    }

    // ── 5. 0개인 날 (DEC-3, F-031, DEC-33) ─────────────────────────

    @Test
    @DisplayName("DEC-3·F-031: 새로 들어온 레포가 0개인 날은 제목·미리보기 문구가 0개인 날 문구이고 빈손 안내와 계속 있는 레포 10줄만 있다")
    void noNewEntryDay() {
        List<String> top = names("same", "k", 10);
        String eleventh = "below/b11";
        days.runDay(DEC_1, list(top));
        days.runDay(DEC_2, list(top, eleventh));

        OutgoingMail mail = days.mailOn(DEC_2);
        assertThat(mail.subject()).isEqualTo("[깃줍] 12/2 오늘은 새 레포가 없어요");
        assertThat(preheader(mail.html())).isEqualTo("오늘 탑10은 모두 계속 있던 레포예요");
        assertThat(mail.text())
                .contains("오늘은 새 레포가 없어요")
                .contains("오늘은 탑10에 새로 들어온 레포가 없어요")
                .contains("탑10이 어제와 비슷해요. 계속 있는 레포만 아래에 모았어요.");
        assertThat(mail.html()).as("빈손 그림").contains("alt=\"" + MoleFace.EMPTY_HANDED.alt() + "\"");
        assertThat(newSection(mail.text())).as("새로 들어온 레포 섹션 없음").isEmpty();
        List<String> expected = new ArrayList<>();
        for (int i = 0; i < top.size(); i++) {
            expected.add((i + 1) + "위 " + top.get(i) + " 2일째 · 순위 그대로");
        }
        assertThat(stayLines(mail.text())).as("12/2 계속 있는 레포 줄").isEqualTo(expected);
        assertThat(mail.text()).as("11위 아래 레포로 채우지 않음").doesNotContain(eleventh, "filler/");
        assertThat(mail.html()).as("11위 아래 레포로 채우지 않음").doesNotContain(eleventh, "filler/");
        assertThat(llm.requests()).as("12/2 AI 요청").isEmpty();
        assertThat(operatorAlerts.ofType(AlertType.ALL_SHORT))
                .as("전체 소개 0개 알림 없음")
                .isEmpty();
    }

    // ── 6. 제목·미리보기 문구 (F-031, DEC-22) ───────────────────────

    @Test
    @DisplayName("F-031: 새로 들어온 레포 3개인 날 제목은 오늘 주운 레포 3개, 미리보기 문구는 그중 최고 순위 hook(없으면 오늘의 새 레포: owner/name)")
    void subjectAndPreheader() {
        List<String> top = names("base", "k", 10);
        days.runDay(DEC_1, list(top));
        List<String> dec2 = new ArrayList<>(top);
        List<String> fresh = names("fresh", "n", 3);
        dec2.set(1, fresh.get(0));
        dec2.set(4, fresh.get(1));
        dec2.set(8, fresh.get(2));
        days.runDay(DEC_2, list(dec2));
        List<String> dec3 = new ArrayList<>(top);
        List<String> later = names("later", "m", 2);
        dec3.set(2, later.get(0));
        dec3.set(3, later.get(1));
        days.prepare(list(dec3));
        llm.forPrompt(promptKey(later.get(0)), Behavior.failure());
        days.run(DEC_3);

        OutgoingMail mail2 = days.mailOn(DEC_2);
        assertThat(mail2.subject()).as("12/2 제목").isEqualTo("[깃줍] 12/2 오늘 주운 레포 3개");
        assertThat(preheader(mail2.html())).as("12/2 미리보기 문구 = 2위 새 레포 hook").isEqualTo(hookOf(fresh.get(0)));
        OutgoingMail mail3 = days.mailOn(DEC_3);
        assertThat(mail3.subject()).as("12/3 제목").isEqualTo("[깃줍] 12/3 오늘 주운 레포 2개");
        assertThat(preheader(mail3.html()))
                .as("12/3 미리보기 문구: 최고 순위 새 레포가 짧은 소개라 hook 없음")
                .isEqualTo("오늘의 새 레포: " + later.get(0));
    }

    // ── 7. 실패 대체 (F-024, F-025, gitjoop-docs#233) ────────────────

    @Test
    @DisplayName(
            "F-024·F-025: 계속 있는 레포는 상세 수집이 실패해도 한 줄, 다시 돌아온 레포의 AI가 실패하면 다시 왔어요 태그를 단 짧은 소개, 07:50 마감 뒤에도 변화 없는 다시 돌아온 레포는 짧은 소개가 아니다")
    void fallbacks() {
        List<String> early = names("fail", "a", 5);
        List<String> late = names("late", "b", 5);
        days.runDay(DEC_1, list(concat(early, late)));

        days.prepare(list(concat(early, late)));
        github.givenFailure(early.get(2));
        days.run(DEC_2);

        assertThat(days.introduction(DEC_2, early.get(2)))
                .as("12/2 상세 수집이 실패한 계속 있는 레포")
                .containsEntry("entry_kind", "STAYING")
                .containsEntry("volume", "LINE")
                .containsEntry("short_reason", null);
        String dec2 = days.mailOn(DEC_2).text();
        assertThat(stayLine(dec2, early.get(2)))
                .as("12/2 메일 %s 줄", early.get(2))
                .isEqualTo("3위 fail/a03 2일째 · 순위 그대로");
        assertThat(newSection(dec2)).as("12/2 새로 들어온 레포 없음").isEmpty();

        // 12/9: early 묶음이 7일 만에 다시 돌아옴. 1위는 README가 바뀌어 AI를 부르고, AI가 실패한다
        days.prepare(list(concat(early, names("cool", "c", 5))));
        github.givenRepo(early.getFirst(), RepoResponse.of(early.getFirst()).withReadme("# fail/a01\n\n새 기능\n"));
        llm.forPrompt(promptKey(early.getFirst()), Behavior.failure());
        days.run(DEC_9);

        assertThat(days.introduction(DEC_9, early.getFirst()))
                .as("12/9 AI가 실패한 다시 돌아온 레포")
                .containsEntry("entry_kind", "RETURNED")
                .containsEntry("volume", "SHORT")
                .containsEntry("short_reason", "AI_FAILED");
        OutgoingMail mail9 = days.mailOn(DEC_9);
        assertThat(newCard(mail9.text(), early.getFirst()))
                .as("12/9 메일 %s 짧은 소개 한 줄", early.getFirst())
                .startsWith("1위 – " + RETURN_TAG + " " + early.getFirst() + " · ★ 오늘");
        assertThat(cardFaceAlts(mail9.html()).getFirst()).as("12/9 1위 표정").isEqualTo(MoleFace.CHEERING.alt());

        // 12/10: late 묶음의 마지막 레포가 8일 만에 10위로 돌아옴(변화 없음). 1위 응답이 오는 동안 07:50을 넘긴다
        List<String> dead = names("dead", "d", 9);
        days.prepare(list(concat(dead, List.of(late.getLast()))));
        llm.forPrompt(
                promptKey(dead.getFirst()),
                Behavior.success(MultiDayRunner.analysis(dead.getFirst()))
                        .withSleep(Duration.ofMillis(500))
                        .withAdvanceClock(Duration.ofMinutes(175)));
        for (String name : dead.subList(1, dead.size())) {
            llm.forPrompt(
                    promptKey(name),
                    Behavior.success(MultiDayRunner.analysis(name)).withSleep(Duration.ofSeconds(2)));
        }
        days.run(DEC_10);

        assertThat(jdbc.queryForObject(
                        "select count(*) from introduction i join daily_run d on d.id = i.run_id"
                                + " where d.run_date = ? and i.short_reason = 'DEADLINE_PASSED'",
                        Integer.class,
                        DEC_10))
                .as("12/10 07:50 마감에 걸린 소개가 있다")
                .isPositive();
        assertThat(days.introduction(DEC_10, late.getLast()))
                .as("12/10 마감 뒤 변화 없는 다시 돌아온 레포 %s", late.getLast())
                .containsEntry("entry_kind", "RETURNED")
                .containsEntry("volume", "RETURN")
                .containsEntry("analysis_status", "NO_CHANGE")
                .containsEntry("short_reason", null);
        assertThat(newCard(days.mailOn(DEC_10).text(), late.getLast()))
                .as("12/10 메일 %s 카드", late.getLast())
                .contains("10위", RETURN_TAG)
                .contains("12/1 이후 1번째로 탑10에 돌아왔어요." + NO_REASON);
    }
}
