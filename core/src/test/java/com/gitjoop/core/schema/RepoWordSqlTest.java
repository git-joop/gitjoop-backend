package com.gitjoop.core.schema;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.core.describe.DescriptionCategory;
import com.gitjoop.core.describe.DescriptionHow;
import com.gitjoop.core.describe.DescriptionKind;
import com.gitjoop.core.describe.RepoDescription;
import com.gitjoop.core.describe.RepoDescriptionContent;
import com.gitjoop.core.describe.RepoDescriptionRepository;
import com.gitjoop.core.digest.DetailViews;
import com.gitjoop.core.intro.DetailDoc;
import com.gitjoop.core.intro.DetailDocJson;
import com.gitjoop.core.testsupport.DatabaseCleaner;
import com.gitjoop.core.testsupport.PostgresContainerConfiguration;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.images.builder.Transferable;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * BE-141 (DEC-56, 02-architecture.md §4.6): 저장된 글의 "레포"를 "저장소"로 바꾸는 한 번 쓰는 SQL.
 *
 * <p>두 파일은 임시 함수를 남기므로 실행마다 새 접속을 쓴다(운영자의 {@code repo_word}도 psql을 새로 띄운다).
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(PostgresContainerConfiguration.class)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class RepoWordSqlTest {

    private static final Path SQL = Path.of("../deploy/sql");
    private static final LocalDate DAY = LocalDate.of(2026, 12, 29);
    private static final List<String> TEXT_COLUMNS =
            List.of("hook", "label", "one_liner", "easy_explanation", "reason", "detail_doc");

    private static final String SKILLS_OLD = "이슈 템플릿은 이 레포가 아닌 사용자 자신의 저장소에만 만들어요.";
    private static final String SKILLS_NEW = "이슈 템플릿은 이 스킬 모음이 아니라 사용자 자신의 저장소에만 만들어요.";
    private static final String PROMPTS_OLD = "새 프롬프트를 올리면 이 레포로 자동 동기화돼요.";
    private static final String PROMPTS_NEW = "새 프롬프트를 올리면 GitHub 저장소로 자동 동기화돼요.";

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    PostgreSQLContainer postgres;

    @Autowired
    RepoDescriptionRepository descriptions;

    @BeforeEach
    void setUp() {
        new DatabaseCleaner(jdbc).clean();
        jdbc.update("insert into daily_run (id, run_date, status, created_at, updated_at)"
                + " values (1, date '2026-12-29', 'SENT', now(), now())");
    }

    @AfterEach
    void clean() {
        new DatabaseCleaner(jdbc).clean();
    }

    // ── 글 바꾸기 ─────────────────────────────────────────────

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
                    이슈 템플릿은 이 레포가 아닌 사용자 자신의 저장소에만 만들어요. | 이슈 템플릿은 이 스킬 모음이 아니라 사용자 자신의 저장소에만 만들어요.
                    이 레포는 오픈소스 기본판이에요. | 이 저장소에 있는 것은 오픈소스 기본판이에요.
                    이 레포는 무료 로컬판이고, 유료판은 따로 있어요. | 이 저장소에 있는 것은 무료 로컬판이고, 유료판은 따로 있어요.
                    새 프롬프트를 올리면 이 레포로 자동 동기화돼요. | 새 프롬프트를 올리면 GitHub 저장소로 자동 동기화돼요.
                    코딩 에이전트용 스킬을 모은 레포예요. | 코딩 에이전트용 스킬을 모은 저장소예요.
                    google/skills 레포로 옮겨졌어요. | google/skills 저장소로 옮겨졌어요.
                    이 레포 안에 있고, 레포에는 예시가, 레포 자체가 예시예요. | 이 저장소 안에 있고, 저장소에는 예시가, 저장소 자체가 예시예요.
                    앱마다 레포 안의 `src` 폴더를 봐요. | 앱마다 저장소 안의 `src` 폴더를 봐요.
                    이 레포는 앱을 한곳에 모은 모노레포예요. | 이 저장소는 앱을 한곳에 모은 모노레포예요.
                    이 레포지토리와 저 레포지터리를 합쳤어요. | 이 저장소와 저 저장소를 합쳤어요.
                    **레포**와 "레포"와 (레포)와 레포레포 | **저장소**와 "저장소"와 (저장소)와 저장소저장소
                    https://a.dev/레포/x 레포 | https://a.dev/레포/x 저장소
                    레포트와 레포츠와 레포 | 레포트와 레포츠와 저장소
                    `git clone 레포` 뒤 레포에서 `cd 레포` | `git clone 레포` 뒤 저장소에서 `cd 레포`
                    `echo "레포"` 레포 | `echo "레포"` 저장소
                    홀수 ` 하나와 레포 | 홀수 ` 하나와 저장소
                    `닫힘` 뒤 ` 하나와 레포 | `닫힘` 뒤 ` 하나와 저장소
                    ``레포`` 레포 | ``레포`` 저장소
                    ```레포``` 레포 | ```레포``` 저장소
                    경로는 C:\\레포\\x "끝\\" | 경로는 C:\\저장소\\x "끝\\"
                    """)
    void 모든_칸의_글이_같은_규칙으로_바뀐다(String before, String after) {
        long intro = introduction(allTextColumns(before));
        long description = description(content(before));

        Run run = jdbc("commit");

        assertThat(introductionTexts(intro)).isEqualTo(allTextColumns(after));
        assertThat(contentOf(description)).isEqualTo(content(after));
        assertThat(run.updated()).containsExactly(1, 1);
        assertThat(run.broken()).isZero();
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "앱을 모은 모노레포예요. 멀티레포, 폴리레포도 돼요.",
                "레포트를 쓰고 레포츠를 즐겨요.",
                "`레포`와 `git clone 레포지토리`를 쳐요.",
                "https://github.com/a/레포 와 http://b.dev/?q=레포&x=1 을 봐요.",
                "저장소만 있어요."
            })
    void 그대로_둘_글만_있는_행은_고치지_않는다(String text) {
        introduction(allTextColumns(text));
        description(content(text));
        List<String> before = rows();

        Run run = jdbc("commit");

        assertThat(run.updated()).containsExactly(0, 0);
        assertThat(run.changed()).isEmpty();
        assertThat(rows()).isEqualTo(before);
    }

    @Test
    void 줄바꿈_탭_따옴표_역슬래시가_든_글도_그_글자는_그대로이고_낱말만_바뀐다() {
        String before = "첫 줄 \"레포\"\n레포\t레포\r\n역슬래시 \\레포\\\\ 끝 \\\"레포\\\" <b>레포</b> 😀레포 \u0001";
        String after = "첫 줄 \"저장소\"\n저장소\t저장소\r\n역슬래시 \\저장소\\\\ 끝 \\\"저장소\\\" <b>저장소</b> 😀저장소 \u0001";

        assertChanged(before, after);
    }

    @Test
    void 주소_바로_뒤에서_줄이_바뀌면_다음_줄의_레포는_바뀐다() {
        assertChanged("https://a.dev/레포\n레포예요. https://b.dev\\레포", "https://a.dev/레포\n저장소예요. https://b.dev\\저장소");
    }

    @Test
    void 백틱이_홀수_개인_글이_다른_글의_백틱_안과_밖을_뒤집지_않는다() {
        DetailDoc before = doc(
                new DetailDoc.Paragraph("홀수 ` 하나와 레포"),
                new DetailDoc.Items(List.of("레포에서 `cd 레포` 하세요", "레포 끝")),
                new DetailDoc.Code("`레포"),
                new DetailDoc.Paragraph("`레포`와 레포"));
        DetailDoc after = doc(
                new DetailDoc.Paragraph("홀수 ` 하나와 저장소"),
                new DetailDoc.Items(List.of("저장소에서 `cd 레포` 하세요", "저장소 끝")),
                new DetailDoc.Code("`레포"),
                new DetailDoc.Paragraph("`레포`와 저장소"));
        long intro = introduction(Map.of("detail_doc", DetailDocJson.write(before)));
        List<String> texts = List.of("홀수 ` 하나와 레포", "레포에서 `cd 레포`");
        long description = description(content("요약", texts));

        jdbc("commit");

        assertThat(DetailDocJson.read(detailDoc(intro))).contains(after);
        assertThat(contentOf(description)).isEqualTo(content("요약", List.of("홀수 ` 하나와 저장소", "저장소에서 `cd 레포`")));
    }

    // ── 자세한 분석 ───────────────────────────────────────────

    @Test
    void 자세한_분석은_모든_블록의_글이_바뀌고_예시_상자는_그대로이며_화면_모델로_읽힌다() {
        String code = "레포에게: \"이 레포는 오픈소스 기본판이에요\"\n  `레포` https://a.dev/레포 \\레포\\ \"type\":\"code\"";
        long intro = introduction(Map.of("detail_doc", DetailDocJson.write(everyBlock("레포", SKILLS_OLD, code))));

        Run run = jdbc("commit");

        String stored = detailDoc(intro);
        DetailDoc expected = everyBlock("저장소", SKILLS_NEW, code);
        assertThat(stored).isEqualTo(DetailDocJson.write(expected));
        assertThat(DetailViews.read(stored, DAY)).isNotNull().isEqualTo(DetailViews.of(expected, DAY));
        assertThat(run.updated()).containsExactly(1, 0);
        assertThat(run.broken()).isZero();
        assertThat(run.left()).isNotEmpty().allMatch(left -> left.contains("detail_doc"));
    }

    @Test
    void 옛_버전_1과_빈칸이나_키_순서가_다른_자세한_분석도_예시_상자만_빼고_바뀐다() {
        long v1 = introduction(Map.of(
                "detail_doc",
                "{\"version\":1,\"sections\":[{\"title\":\"레포\",\"paragraphs\":[\"레포 `레포`\"],"
                        + "\"flow\":[{\"name\":\"레포\",\"description\":\"레포\"}]}]}"));
        String shuffled = """
                { "sections" : [ { "blocks" : [
                  { "type" : "code" , "text" : "레포 \\"레포\\"" },
                  { "text" : "레포 \\"레포\\"" , "type" : "code" },
                  { "text" : "레포 \\"type\\"" , "type" : "paragraph" }
                ], "title" : "레포" } ], "version" : 2 }
                """;
        long spaced = introduction(Map.of("detail_doc", shuffled));

        Run run = jdbc("commit");

        assertThat(detailDoc(v1))
                .isEqualTo("{\"version\":1,\"sections\":[{\"title\":\"저장소\",\"paragraphs\":[\"저장소 `레포`\"],"
                        + "\"flow\":[{\"name\":\"저장소\",\"description\":\"저장소\"}]}]}");
        assertThat(DetailViews.read(detailDoc(v1), DAY)).isNotNull();
        assertThat(DetailDocJson.read(detailDoc(spaced)))
                .contains(new DetailDoc(
                        2,
                        List.of(new DetailDoc.Section(
                                "저장소",
                                List.of(
                                        new DetailDoc.Code("레포 \"레포\""),
                                        new DetailDoc.Code("레포 \"레포\""),
                                        new DetailDoc.Paragraph("저장소 \"type\""))))));
        assertThat(run.broken()).isZero();
    }

    @Test
    void 형식이_깨진_자세한_분석이_있으면_수를_보여_준다() {
        introduction(Map.of("detail_doc", "{\"version\":2,\"sections\":["));

        assertThat(jdbc("rollback").broken()).isEqualTo(1);
    }

    // ── 건드리지 않는 것 ──────────────────────────────────────

    @Test
    void 빈_칸은_null로_남고_원본_기록과_고친_시각은_그대로다() {
        long intro = introduction(Map.of("hook", "레포", "ai_raw_output", "원본 레포", "evidence_text", "근거 레포"));
        long description = description(content("레포"));
        jdbc.update("insert into repo_description_call (repo_id, kind, call_date, status, ai_raw_output, judge_reason,"
                + " created_at) values (1, 'NEW', date '2026-12-29', 'OK', '원본 레포', '판단 레포', now())");
        jdbc.update("update daily_run set subject = '제목 레포', preheader = '머리 레포'");
        String others = "select (to_jsonb(i) - 'hook')::text from introduction i"
                + " union all select (to_jsonb(d) - '{summary,features,what,how,who,change_note}'::text[])::text"
                + " from repo_description d union all select to_jsonb(c)::text from repo_description_call c"
                + " union all select to_jsonb(r)::text from daily_run r";
        List<String> before = jdbc.queryForList(others, String.class);

        jdbc("commit");

        assertThat(introductionTexts(intro)).isEqualTo(Map.of("hook", "저장소"));
        assertThat(contentOf(description)).isEqualTo(content("저장소"));
        assertThat(jdbc.queryForList(others, String.class)).isEqualTo(before);
    }

    @Test
    void 바뀔_글이_없는_행은_다시_쓰지_않고_바뀐_행만_센다() {
        introduction(allTextColumns("도구예요"));
        long changed = introduction(Map.of("reason", "레포"));
        introduction(Map.of());
        description(content("도구예요"));
        String version = "select xmin::text from introduction where id <> " + changed
                + " union all select xmin::text from repo_description";
        List<String> before = jdbc.queryForList(version, String.class);

        assertThat(jdbc("commit").updated()).containsExactly(1, 0);

        assertThat(jdbc.queryForList(version, String.class)).isEqualTo(before);
    }

    // ── 실행 방법 ─────────────────────────────────────────────

    @Test
    void rollback은_아무것도_바꾸지_않고_commit과_같은_내용을_보여_주며_두_번째_실행은_0행이다() {
        sample();
        List<String> before = rows();

        Run preview = jdbc("rollback");

        assertThat(rows()).isEqualTo(before);
        assertThat(preview.updated()).containsExactly(1, 1);
        assertThat(jdbc("commit")).isEqualTo(preview);
        List<String> committed = rows();
        assertThat(committed).isNotEqualTo(before);

        Run again = jdbc("commit");

        assertThat(again.updated()).containsExactly(0, 0);
        assertThat(again.changed()).isEmpty();
        assertThat(again.left()).isEqualTo(preview.left());
        assertThat(rows()).isEqualTo(committed);
    }

    @Test
    void 미리_보기는_실제로_바뀌는_글만_바뀐_그대로_보여_준다() {
        introduction(Map.of(
                "hook", "`echo \"레포\"` 뒤 \"레포\"와 레포",
                "reason", "`echo \"레포\"`",
                "detail_doc",
                        DetailDocJson.write(doc(
                                new DetailDoc.Paragraph("홀수 ` 와 레포"),
                                new DetailDoc.Code("상자 레포"),
                                new DetailDoc.Paragraph(SKILLS_OLD)))));

        assertThat(jdbc("rollback").changed())
                .containsExactlyInAnyOrder(
                        "introduction 1 detail_doc: 홀수 ` 와 레포 → 홀수 ` 와 저장소",
                        "introduction 1 detail_doc: " + SKILLS_OLD + " → " + SKILLS_NEW,
                        "introduction 1 hook: `echo \"레포\"` 뒤 \"레포\"와 레포 → `echo \"레포\"` 뒤 \"저장소\"와 저장소");
    }

    @Test
    void psql로_돌려도_JDBC와_같고_더한_문장이_먼저_쓰인다() throws IOException, InterruptedException {
        String extra = "insert into repo_word (old, new) values ('도구를 담은 레포예요', '도구를 담았어요');\n";
        sample();
        introduction(Map.of("one_liner", "도구를 담은 레포예요."));
        List<String> before = rows();

        String preview = psql("rollback", extra);

        assertThat(rows()).isEqualTo(before);
        assertThat(preview).contains("도구를 담았어요.", SKILLS_NEW, PROMPTS_NEW, "UPDATE 2", "UPDATE 1", "ROLLBACK");

        Run jdbcRun = jdbc("commit", extra);
        List<String> byJdbc = rows();
        assertThat(jdbcRun.updated()).containsExactly(2, 1);

        new DatabaseCleaner(jdbc).clean();
        setUp();
        sample();
        introduction(Map.of("one_liner", "도구를 담은 레포예요."));
        String committed = psql("commit", extra);

        assertThat(committed.replace("COMMIT", "ROLLBACK")).isEqualTo(preview);
        assertThat(rows()).isEqualTo(byJdbc);
        assertThat(psql("rollback", extra)).contains("UPDATE 0").doesNotContain("UPDATE 1", "UPDATE 2");
    }

    // ── 도우미 ────────────────────────────────────────────────

    /** SQL이 보여 준 것: 바뀔 문장, 두 표에서 바꾼 행 수, 형식이 깨진 자세한 분석 수, 남은 "레포". */
    private record Run(List<String> changed, List<Integer> updated, int broken, List<String> left) {}

    private Run jdbc(String end) {
        return jdbc(end, "");
    }

    private Run jdbc(String end, String extra) {
        List<String> changed = new ArrayList<>();
        List<Integer> updated = new ArrayList<>();
        List<String> left = new ArrayList<>();
        int broken = -1;
        String step = "";
        try (Connection connection = DriverManager.getConnection(
                        postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
                Statement statement = connection.createStatement()) {
            boolean hasRows = statement.execute(script(end, extra));
            while (hasRows || statement.getUpdateCount() != -1) {
                if (!hasRows) {
                    if (step.startsWith("== 바꾼 행 수")) {
                        updated.add(statement.getUpdateCount());
                    }
                } else {
                    try (ResultSet rows = statement.getResultSet()) {
                        boolean title = rows.getMetaData().getColumnLabel(1).equals("step");
                        while (rows.next()) {
                            if (title) {
                                step = rows.getString(1);
                            } else if (step.startsWith("== 바뀔 문장")) {
                                changed.add(place(rows) + rows.getString(4) + " → " + rows.getString(5));
                            } else if (step.startsWith("== 형식이 깨진")) {
                                broken = rows.getInt(1);
                            } else {
                                left.add(place(rows) + rows.getString(4));
                            }
                        }
                    }
                }
                hasRows = statement.getMoreResults();
            }
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
        return new Run(changed, updated, broken, left);
    }

    private static String place(ResultSet row) throws SQLException {
        return row.getString(1) + " " + row.getLong(2) + " " + row.getString(3) + ": ";
    }

    private static String script(String end, String extra) {
        try {
            return "begin;\n" + Files.readString(SQL.resolve("repo-word-1-sentences.sql")) + extra
                    + Files.readString(SQL.resolve("repo-word-2-apply.sql")) + end + ";\n";
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private String psql(String end, String extra) throws IOException, InterruptedException {
        postgres.copyFileToContainer(
                Transferable.of(script(end, extra).getBytes(StandardCharsets.UTF_8)), "/tmp/repo-word.sql");
        var result = postgres.execInContainer(
                "sh",
                "-c",
                "cat /tmp/repo-word.sql | psql -X -v ON_ERROR_STOP=1 -U " + postgres.getUsername() + " -d "
                        + postgres.getDatabaseName());
        assertThat(result.getExitCode()).as(result.getStderr()).isZero();
        assertThat(result.getStderr()).isEmpty();
        return result.getStdout();
    }

    private void assertChanged(String before, String after) {
        long intro = introduction(allTextColumns(before));
        long description = description(content(before));

        jdbc("commit");

        assertThat(introductionTexts(intro)).isEqualTo(allTextColumns(after));
        assertThat(contentOf(description)).isEqualTo(content(after));
    }

    private void sample() {
        introduction(Map.of(
                "hook", "레포를 모은 모노레포예요", "detail_doc", DetailDocJson.write(everyBlock("레포", SKILLS_OLD, "예시 레포"))));
        introduction(allTextColumns("도구예요"));
        description(content("요약 레포", List.of("`레포`와 레포", PROMPTS_OLD)));
    }

    private static DetailDoc doc(DetailDoc.Block... blocks) {
        return new DetailDoc(DetailDoc.BLOCKS, List.of(new DetailDoc.Section("소제목", List.of(blocks))));
    }

    private static DetailDoc everyBlock(String word, String sentence, String code) {
        String text = "\"" + word + "\"는\n`레포`와 " + word + "\\";
        return new DetailDoc(
                DetailDoc.BLOCKS,
                List.of(
                        new DetailDoc.Section(
                                word + " 소개",
                                List.of(
                                        new DetailDoc.Paragraph(sentence),
                                        new DetailDoc.Code(code),
                                        new DetailDoc.Paragraph(text),
                                        new DetailDoc.Items(List.of(text, word)))),
                        new DetailDoc.Section(
                                "쓰는 법",
                                List.of(
                                        new DetailDoc.Flow(List.of(new DetailDoc.FlowStep(word, text))),
                                        new DetailDoc.Columns(
                                                true, text, List.of(new DetailDoc.Column(word, List.of(text))), text),
                                        new DetailDoc.Code("레포"),
                                        new DetailDoc.Release("v1", DAY, List.of(text)),
                                        new DetailDoc.Release(null, null, List.of(word))))));
    }

    private static RepoDescriptionContent content(String text) {
        return content(text, List.of(text, "사이", text));
    }

    private static RepoDescriptionContent content(String summary, List<String> texts) {
        return new RepoDescriptionContent(
                summary,
                texts,
                DescriptionCategory.DEV_TOOLS,
                texts,
                new DescriptionHow(
                        texts,
                        texts.stream().map(t -> new DetailDoc.FlowStep(t, t)).toList()),
                texts,
                summary);
    }

    private static Map<String, String> allTextColumns(String text) {
        Map<String, String> columns = new TreeMap<>();
        TEXT_COLUMNS.forEach(c -> columns.put(c, text));
        columns.put("detail_doc", DetailDocJson.write(doc(new DetailDoc.Paragraph(text), new DetailDoc.Code("레포"))));
        return columns;
    }

    private long repository() {
        return Objects.requireNonNull(jdbc.queryForObject(
                "insert into repository (owner, name, full_name, first_seen_date, created_at)"
                        + " select 'o', 'r' || n, 'o/r' || n, date '2026-12-29', now()"
                        + " from (select count(*) + 1 as n from repository) c returning id",
                Long.class));
    }

    private long introduction(Map<String, String> columns) {
        long id = Objects.requireNonNull(jdbc.queryForObject(
                "insert into introduction (run_id, repo_id, rank, planned_volume, volume, analysis_status, entry_kind,"
                        + " streak_start_date, created_at, updated_at) values (1, ?, 1, 'FULL', 'FULL', 'DONE', 'FIRST',"
                        + " date '2026-12-29', timestamptz '2026-12-29 08:00+09', timestamptz '2026-12-29 08:00+09')"
                        + " returning id",
                Long.class,
                repository()));
        columns.forEach(
                (name, value) -> jdbc.update("update introduction set " + name + " = ? where id = ?", value, id));
        return id;
    }

    private Map<String, String> introductionTexts(long id) {
        Map<String, String> texts = new TreeMap<>();
        for (String column : TEXT_COLUMNS) {
            String value =
                    jdbc.queryForObject("select " + column + " from introduction where id = ?", String.class, id);
            if (value != null) {
                texts.put(column, value);
            }
        }
        return texts;
    }

    private @Nullable String detailDoc(long id) {
        return jdbc.queryForObject("select detail_doc from introduction where id = ?", String.class, id);
    }

    private long description(RepoDescriptionContent content) {
        long repo = repository();
        long snapshot = Objects.requireNonNull(jdbc.queryForObject(
                "insert into repo_detail_snapshot (repo_id, run_id, scope, success, fetched_at)"
                        + " values (?, 1, 'FULL', true, now()) returning id",
                Long.class,
                repo));
        return Objects.requireNonNull(descriptions
                .save(new RepoDescription(
                        repo, DescriptionKind.NEW, DAY, content, snapshot, Instant.parse("2026-12-29T00:00:00Z")))
                .getId());
    }

    private RepoDescriptionContent contentOf(long id) {
        return descriptions.findById(id).orElseThrow().content();
    }

    private List<String> rows() {
        return jdbc.queryForList(
                "select to_jsonb(i)::text from introduction i"
                        + " union all select to_jsonb(d)::text from repo_description d order by 1",
                String.class);
    }
}
