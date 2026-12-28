package com.gitjoop.acceptance.repoarchive;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.acceptance.support.AcceptanceTest;
import com.gitjoop.acceptance.support.FakeLlmClient;
import com.gitjoop.acceptance.support.TestData.SnapshotRef;
import com.gitjoop.acceptance.support.TrendingFixtures;
import com.gitjoop.batch.collect.TrendingItem;
import com.gitjoop.batch.describe.DescribeJob;
import com.gitjoop.batch.repoinfo.RepoInfoRefresher;
import com.gitjoop.core.config.GitjoopProperties;
import com.gitjoop.core.describe.DescriptionCategory;
import com.gitjoop.core.describe.RepoDescriptionCallRepository;
import com.gitjoop.core.describe.RepoDescriptionRepository;
import com.gitjoop.core.intro.AnalysisStatus;
import com.gitjoop.core.intro.IntroVolume;
import com.gitjoop.core.repo.DetailScope;
import com.gitjoop.core.repo.Repo;
import com.gitjoop.core.repo.RepoDetailSnapshot;
import com.gitjoop.core.repo.RepoDetailSnapshotRepository;
import com.gitjoop.core.repo.RepoRepository;
import com.gitjoop.core.run.DailyRun;
import com.gitjoop.core.run.DailyRunRepository;
import com.gitjoop.core.run.DailyRunStatus;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 레포 아카이브 인수 테스트(TE-017) 공용 도우미.
 *
 * <p>화면은 {@code MockMvc}로 앱 전체에 GET을 보내 렌더링된 HTML만 본다(브라우저·JS 없음, DEC-38). HTML은 jsoup으로 읽는다.
 *
 * <p>데이터: 공개된 날({@code daily_run.status = SENT})과 소개 행·성공한 상세 수집(README)을 {@link #publishDay}로 만든다.
 * 레포 설명은 실제 레포 설명 작업({@link DescribeJob})을 가짜 AI 응답으로 돌려 만든다. 인수 테스트 앱은
 * {@code gitjoop.describe.since}가 비어 있어(기능 꺼짐) 앱의 작업 빈은 아무것도 하지 않으므로, {@link #describeJob(LocalDate)}는
 * 앱의 빈들과 {@code since}만 바꾼 설정값으로 작업을 하나 더 만든다(설정값 외에는 앱과 같다). 레포 정보 갱신은 관리 포트
 * {@code POST /admin/repo-info/refresh}(BE-070, 동기 실행기)로 부른다.
 */
abstract class RepoArchiveAcceptanceSupport extends AcceptanceTest {

    @Autowired
    RepoRepository repos;

    @Autowired
    DailyRunRepository runs;

    @Autowired
    RepoDetailSnapshotRepository detailSnapshots;

    @Autowired
    RepoDescriptionRepository descriptions;

    @Autowired
    RepoDescriptionCallRepository descriptionCalls;

    @Autowired
    RepoInfoRefresher repoInfoRefresher;

    @Autowired
    GitjoopProperties properties;

    @Autowired
    PlatformTransactionManager transactionManager;

    /** 렌더링된 화면. */
    record Page(int status, String html, Document doc) {

        static Page of(MvcResult result) throws Exception {
            String html = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
            return new Page(result.getResponse().getStatus(), html, Jsoup.parse(html));
        }

        /** W13 목록 줄의 레포 이름({@code owner/name}), 나온 순서대로. 줄 링크 {@code /repos/{owner}/{name}}에서 읽는다. */
        List<String> rowNames() {
            return doc.select("li.repo-row a.repo-row__link").stream()
                    .map(a -> a.attr("href").substring("/repos/".length()))
                    .toList();
        }

        /** W13에서 이 레포의 목록 줄. 없으면 실패한다. */
        Element row(String fullName) {
            Element link = doc.selectFirst("li.repo-row a.repo-row__link[href=/repos/" + fullName + "]");
            assertThat(link).as("W13에 %s 줄이 있다", fullName).isNotNull();
            return link;
        }

        /** 이 요소 안 {@code <mark>}의 글자들. */
        static List<String> marks(Element element) {
            return element.select("mark").stream().map(Element::text).toList();
        }

        /** {@code <main>}의 보이는 글자. */
        String mainText() {
            Element main = doc.selectFirst("main");
            assertThat(main).as("<main>이 있다").isNotNull();
            return main.text();
        }

        /** {@code <main>} 안 {@code h2.section__title} 글자, 나온 순서대로. */
        List<String> sectionTitles() {
            return doc.select("main h2").stream().map(Element::text).toList();
        }

        /** 공통 머리 안 링크 {@code (글자 → 주소)}. */
        List<String> headerLinks() {
            Element header = doc.selectFirst("header");
            assertThat(header).as("공통 머리가 있다").isNotNull();
            return header.select("a").stream()
                    .map(a -> a.text() + " → " + a.attr("href"))
                    .collect(Collectors.toList());
        }

        /** 공통 꼬리 안 링크 {@code (글자 → 주소)}. */
        List<String> footerLinks() {
            Element footer = doc.selectFirst("footer");
            assertThat(footer).as("공통 꼬리가 있다").isNotNull();
            return footer.select("a").stream()
                    .map(a -> a.text() + " → " + a.attr("href"))
                    .collect(Collectors.toList());
        }
    }

    Page open(String path) throws Exception {
        return Page.of(mvc.perform(MockMvcRequestBuilders.get(path)).andReturn());
    }

    // ── 데이터 ─────────────────────────────────────────────────────

    /** 아무 글도 없는 기본 README (10줄). 줄 하나를 바꾸면 "일부 변경"(바뀐 줄 50% 미만)이다. */
    static String readme(String fullName) {
        List<String> lines = new ArrayList<>();
        lines.add("# " + fullName);
        for (int i = 1; i <= 9; i++) {
            lines.add("README line " + i + " of " + fullName);
        }
        return String.join("\n", lines) + "\n";
    }

    /**
     * 공개된 날 하나: Trending 스냅샷(이 레포들이 1위부터 차례로) + 레포마다 AI 분석을 마친 전체 소개 + 그날 성공한 상세 수집
     * (README {@link #readme}). 미리보기가 아닌 날이다.
     */
    SnapshotRef publishDay(LocalDate date, String... fullNames) {
        List<TrendingItem> items = new ArrayList<>();
        for (int i = 0; i < fullNames.length; i++) {
            items.add(TrendingFixtures.item(i + 1, fullNames[i]));
        }
        SnapshotRef ref = data.successfulSnapshot(date, DailyRunStatus.SENT, items);
        jdbc.update("update daily_run set preview = false where id = ?", ref.runId());
        for (int i = 0; i < fullNames.length; i++) {
            fullIntro(ref.runId(), fullNames[i], i + 1, date);
            detailSnapshot(ref.runId(), fullNames[i], readme(fullNames[i]));
        }
        return ref;
    }

    /** 전체 소개 행. 소개 기록 한 줄({@code reason})은 {@code {이름} 주목받는 이유 {날짜}}. */
    void fullIntro(long runId, String fullName, int rank, LocalDate date) {
        data.introduction(runId, fullName, rank, IntroVolume.FULL, i -> {
            i.top10(rank <= 10);
            i.finalVolume(IntroVolume.FULL);
            i.analysisStatus(AnalysisStatus.DONE);
            i.hook(fullName + " hook " + date);
            i.oneLiner(fullName + " 한 줄 소개 " + date);
            i.easyExplanation(fullName + " 쉬운 설명 " + date);
            i.reason(fullName + " 주목받는 이유 " + date);
            i.evidenceIds("[\"readme\"]");
            i.detail(fullName + " 자세한 분석 " + date);
            i.analyzedAt(clock.instant());
        });
    }

    /** 그 실행의 성공한 상세 수집(FULL) 1행. */
    void detailSnapshot(long runId, String fullName, String readme) {
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        tx.executeWithoutResult(status -> {
            DailyRun run = runs.findById(runId).orElseThrow();
            Repo repo = repos.findByFullName(fullName).orElseThrow();
            RepoDetailSnapshot snapshot = new RepoDetailSnapshot(repo, run, DetailScope.FULL, true, clock.instant());
            snapshot.setReadme(readme);
            detailSnapshots.save(snapshot);
        });
    }

    /** 그날 그 레포의 상세 수집 README를 바꾼다. */
    void changeReadme(long runId, String fullName, String readme) {
        jdbc.update(
                "update repo_detail_snapshot set readme = ? where run_id = ?"
                        + " and repo_id = (select id from repository where full_name = ?)",
                readme,
                runId,
                fullName);
    }

    long repoId(String fullName) {
        return repos.findByFullName(fullName).orElseThrow().getId();
    }

    // ── 레포 설명 (F-049) ─────────────────────────────────────────

    /** 앱 설정값에서 {@code gitjoop.describe.since}만 {@code since}로 바꾼 레포 설명 작업. 그 밖의 빈·설정은 앱 것 그대로. */
    DescribeJob describeJob(LocalDate since) {
        return describeJob(since, descriptionCalls);
    }

    /** {@link #describeJob(LocalDate)}와 같되 호출 기록 저장소만 바꾼 작업 (TE-034, 저장 실패를 흉내 낼 때). */
    DescribeJob describeJob(LocalDate since, RepoDescriptionCallRepository calls) {
        GitjoopProperties p = properties;
        GitjoopProperties withSince = new GitjoopProperties(
                p.publicBaseUrl(),
                p.site(),
                p.mail(),
                p.schedule(),
                p.llm(),
                p.subscription(),
                p.bounce(),
                p.theme(),
                p.secrets(),
                new GitjoopProperties.Describe(since),
                p.analyze(),
                p.send(),
                p.repoInfo());
        return new DescribeJob(
                llm,
                repoInfoRefresher,
                repos,
                runs,
                detailSnapshots,
                descriptions,
                calls,
                withSince,
                transactionManager,
                clock);
    }

    /** 레포 설명 쓰기(새로 쓰기·고쳐 쓰기·다시 만들기) 요청에만 있는 글자: {@code ## 레포 기본 정보} 아래 이름 줄. */
    static String describePromptOf(String fullName) {
        return "## 저장소 기본 정보\n- 이름: " + fullName + "\n";
    }

    /** README 변화 판단 요청에만 있는 글자: 맨 앞 {@code ## 레포} 아래 이름 줄. */
    static String judgePromptOf(String fullName) {
        return "## 저장소\n- 이름: " + fullName + "\n";
    }

    /** 이 레포의 레포 설명 쓰기 AI 응답(새로 쓰기·고쳐 쓰기 모두). 다시 정하면 응답만 바뀐다. */
    void givenDescription(String fullName, Description description) {
        llm.forPrompt(describePromptOf(fullName), FakeLlmClient.Behavior.success(description.json()));
    }

    /** 이 레포의 README 변화 판단 응답. */
    void givenJudgement(String fullName, boolean affects) {
        llm.forPrompt(
                judgePromptOf(fullName),
                FakeLlmClient.Behavior.success(
                        "{\"affects\": " + affects + ", \"reason\": \"" + (affects ? "기능이 더해짐" : "배지만 바뀜") + "\"}"));
    }

    /** 레포 설명 AI 응답 하나. */
    record Description(
            String summary,
            DescriptionCategory category,
            List<String> features,
            String what,
            String how,
            String who,
            String changeNote) {

        static Description of(String summary, DescriptionCategory category) {
            return new Description(
                    summary,
                    category,
                    List.of("기본 기능 하나", "기본 기능 둘", "기본 기능 셋"),
                    "무엇을 하는지 적은 문단",
                    "어떻게 동작하는지 적은 문단",
                    "누구에게 맞는지 적은 문단",
                    null);
        }

        Description withFeatures(List<String> features) {
            return new Description(summary, category, features, what, how, who, changeNote);
        }

        Description withWhat(String what) {
            return new Description(summary, category, features, what, how, who, changeNote);
        }

        Description withChangeNote(String changeNote) {
            return new Description(summary, category, features, what, how, who, changeNote);
        }

        String json() {
            return "{\"summary\": " + str(summary)
                    + ", \"features\": ["
                    + features.stream().map(Description::str).collect(Collectors.joining(", ")) + "]"
                    + ", \"category\": " + str(category.name())
                    + ", \"what\": [" + str(what) + "]"
                    + ", \"how\": {\"paragraphs\": [" + str(how) + "], \"flow\": null}"
                    + ", \"who\": [" + str(who) + "]"
                    + ", \"changeNote\": " + (changeNote == null ? "null" : str(changeNote)) + "}";
        }

        private static String str(String s) {
            return "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
        }
    }

    /** 관리 화면 A7의 현재 레포 설명 표: 칸 이름 → 줄마다 글자(줄 목록이 아닌 칸은 한 줄). 표가 없으면 실패한다. */
    Map<String, List<String>> adminDescription(String fullName) throws Exception {
        Page page = Page.of(getOnAdminPort("/admin/repos/" + fullName));
        assertThat(page.status()).isEqualTo(200);
        List<Element> rows = page.doc().select("table.description tr");
        assertThat(rows).as("%s A7 레포 설명 표", fullName).isNotEmpty();
        Map<String, List<String>> values = new LinkedHashMap<>();
        for (Element row : rows) {
            Element cell = row.selectFirst("td");
            values.put(
                    row.select("th").text(),
                    cell.select("ul, ol").isEmpty()
                            ? List.of(cell.text())
                            : cell.select("li").eachText());
        }
        return values;
    }

    /** 관리 화면 A7 판 목록의 한 줄: 날짜({@code M/d}) · 종류 · 변경 한 줄(없으면 빈 글자) · 현재 판인지. */
    record VersionRow(String date, String kind, String changeNote, boolean current) {

        /** 처음 쓴 판이고 지금 판. */
        static VersionRow first(String date) {
            return new VersionRow(date, "새로 만들기", "", true);
        }
    }

    /** 관리 화면 A7의 판 목록, 화면 순서대로(최신순). 레포 설명이 없으면 {@code 판이 없어요.}를 확인하고 빈 목록을 준다. */
    List<VersionRow> adminVersions(String fullName) throws Exception {
        Page page = Page.of(getOnAdminPort("/admin/repos/" + fullName));
        assertThat(page.status()).isEqualTo(200);
        List<VersionRow> rows = page.doc().select("table.versions tbody tr").stream()
                .map(tr -> new VersionRow(
                        tr.child(0).text(), tr.child(1).text(), tr.child(2).text(), tr.hasClass("is-current")))
                .toList();
        assertThat(page.mainText().contains("판이 없어요."))
                .as("%s A7 판이 없다는 안내", fullName)
                .isEqualTo(rows.isEmpty());
        return rows;
    }

    // ── 레포 정보 갱신 (F-050) ───────────────────────────────────

    /** 관리 포트 {@code POST /admin/repo-info/refresh}. 동기 실행기라 응답 뒤에 갱신이 끝나 있다. 이동 주소를 돌려준다. */
    String refreshRepoInfo() throws Exception {
        MvcResult result = postOnAdminPort("/admin/repo-info/refresh");
        assertThat(result.getResponse().getStatus()).as("레포 정보 갱신 POST 응답").isEqualTo(303);
        return result.getResponse().getRedirectedUrl();
    }
}
