package com.gitjoop.batch.detail;

import static com.gitjoop.core.repo.RepoDocumentKind.COST;
import static com.gitjoop.core.repo.RepoDocumentKind.EXAMPLE;
import static com.gitjoop.core.repo.RepoDocumentKind.FAQ;
import static com.gitjoop.core.repo.RepoDocumentKind.SECURITY;
import static com.gitjoop.core.repo.RepoDocumentKind.START;
import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.core.repo.RepoDocumentKind;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** BE-121: 레포 문서 고르기. 02-architecture.md §2.5 "3단계 레포 문서"의 표를 줄마다 확인한다. */
class RepoDocSelectorTest {

    static RepoFile file(String path) {
        return new RepoFile(path, "100644", "blob", 1_000);
    }

    static List<String> paths(String readme, String... paths) {
        return RepoDocSelector.select(
                        Arrays.stream(paths).map(RepoDocSelectorTest::file).toList(), readme, "octo", "cat")
                .stream()
                .map(RepoDocCandidate::path)
                .toList();
    }

    static List<String> selected(String... paths) {
        return paths("", paths);
    }

    static List<RepoDocCandidate> candidates(RepoFile... files) {
        return RepoDocSelector.select(List.of(files), "", "octo", "cat");
    }

    // ── ① 후보 거르기 ────────────────────────────────────────

    @ParameterizedTest
    @ValueSource(strings = {"md", "mdx", "markdown", "rst", "adoc", "txt", "MD"})
    void 글_문서_확장자만_고른다(String extension) {
        assertThat(selected("docs/security." + extension)).hasSize(1);
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "docs/security.java",
                "docs/security.py",
                "docs/security.png",
                "docs/security.svg",
                "docs/security.json",
                "docs/security.csv",
                "docs/security.html",
                "docs/security",
                "docs/md"
            })
    void 소스_코드_그림_데이터_파일은_고르지_않는다(String path) {
        assertThat(selected(path)).isEmpty();
    }

    @ParameterizedTest
    @CsvSource({"499,false", "500,true", "200000,true", "200001,false"})
    void 크기는_500바이트부터_200000바이트까지다(long size, boolean chosen) {
        assertThat(candidates(new RepoFile("docs/security.md", "100644", "blob", size)))
                .hasSize(chosen ? 1 : 0);
    }

    @Test
    void 심볼릭_링크와_파일이_아닌_항목은_고르지_않는다() {
        assertThat(candidates(
                        new RepoFile("docs/security.md", "120000", "blob", 1_000),
                        new RepoFile("docs/privacy.md", "040000", "tree", 1_000),
                        new RepoFile("docs/faq.md", "160000", "commit", 1_000)))
                .isEmpty();
        assertThat(candidates(new RepoFile("docs/security.md", "100755", "blob", 1_000)))
                .hasSize(1);
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "SECURITY.md",
                "docs/security.md",
                "doc/security.md",
                "Documentation/security.md",
                "docs/a/security.md",
                "docs/a/b/security.md",
                "docs/en/a/b/security.md",
                "docs/en-US/a/b/security.md",
                "packages/app/docs/security.md",
                "docs/a/b/c/docs/security.md",
                "examples/README.md",
                "examples/index.md",
                "packages/app/cookbook/readme.md"
            })
    void 문서_폴더_2단계까지와_맨_위와_예제_폴더의_README는_고른다(String path) {
        assertThat(selected(path)).containsExactly(path);
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "docs/a/b/c/security.md",
                "src/security.md",
                "guides/faq.md",
                "examples/security.md",
                "examples/demo/README.md",
                "quickstart/README.md"
            })
    void 그_밖의_자리는_고르지_않는다(String path) {
        assertThat(selected(path)).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                ".github",
                ".claude",
                "node_modules",
                "vendor",
                "vendors",
                "third_party",
                "third-party",
                "thirdparty",
                "external",
                "test",
                "tests",
                "testing",
                "__tests__",
                "testdata",
                "fixtures",
                "dist",
                "build",
                "target",
                "archive",
                "archived",
                "legacy",
                "deprecated",
                "Node_Modules"
            })
    void 빼는_폴더는_문서_폴더_앞에_있든_안에_있든_뺀다(String folder) {
        assertThat(selected(folder + "/docs/security.md", "docs/" + folder + "/security.md"))
                .isEmpty();
    }

    @Test
    void 숨은_폴더_바로_안의_문서도_뺀다() {
        assertThat(selected(".github/SECURITY.md")).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"plugins", "skills", "examples"})
    void 플러그인_스킬_예제_폴더는_문서_폴더_앞에_있을_때만_뺀다(String folder) {
        assertThat(selected(folder + "/docs/security.md", "docs/" + folder + "/security.md"))
                .containsExactly("docs/" + folder + "/security.md");
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "rfc",
                "rfcs",
                "adr",
                "adrs",
                "proposals",
                "plan",
                "plans",
                "notes",
                "research",
                "internal",
                "internals",
                "i18n",
                "locales",
                "translations",
                "changelog",
                "changelogs",
                "releases",
                "release-notes",
                "blog",
                "news",
                "bug-reproductions",
                "benchmarks",
                "draft",
                "drafts",
                "design",
                "designs",
                "contributor",
                "contributors",
                "contributing",
                "maintainers",
                "development",
                "api",
                "reference",
                "audits",
                "reports",
                "templates"
            })
    void 문서_폴더_안에서만_빼는_폴더가_있다(String folder) {
        assertThat(selected("docs/" + folder + "/security.md", folder + "/docs/security.md"))
                .containsExactly(folder + "/docs/security.md");
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "changelog",
                "contributing",
                "CODE_OF_CONDUCT",
                "license",
                "authors",
                "governance",
                "agents",
                "claude",
                "gemini",
                "llms",
                "roadmap",
                "todo",
                "development",
                "migration-guide",
                "security-migration",
                "vulnerabilities",
                "security-vulnerability-exceptions",
                "security-2026-10",
                "2026-10-security",
                "2026_10_05 security"
            })
    void 빼는_이름은_고르지_않는다(String name) {
        assertThat(selected(name + ".md", "docs/" + name + ".md")).isEmpty();
    }

    @Test
    void 연_월이_아닌_숫자는_빼지_않는다() {
        assertThat(selected("docs/security-2026.md", "docs/security-2026-13.md"))
                .hasSize(2);
    }

    /** 레포를 고치는 사람용으로 자동 생성된 문서라 맨 위의 것만 뺀다 (gitjoop-docs#358). */
    @ParameterizedTest
    @ValueSource(strings = {"SECURITY_CONTEXT.md", "security-context.md", "Security.Context.txt"})
    void BE_123_security_context는_레포_맨_위에_있을_때만_뺀다(String root) {
        assertThat(selected(root)).isEmpty();
        assertThat(selected(root, "SECURITY.md", "docs/security-context.md", "docs/a/SECURITY_CONTEXT.md"))
                .containsExactlyInAnyOrder("SECURITY.md", "docs/security-context.md", "docs/a/SECURITY_CONTEXT.md");
    }

    @Test
    void README와_index는_바로_위_폴더_이름으로_종류를_보고_맨_위의_것은_뺀다() {
        assertThat(candidates(
                        file("README.md"),
                        file("index.md"),
                        file("docs/README.md"),
                        file("docs/security/README.md"),
                        file("docs/02-getting_started/index.mdx")))
                .containsExactly(
                        new RepoDocCandidate(SECURITY, "docs/security/README.md"),
                        new RepoDocCandidate(START, "docs/02-getting_started/index.mdx"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"01-FAQ.md", "Known Issues.md", "known_issues.md", "known.issues.md"})
    void 이름은_앞_번호를_떼고_공백_밑줄_점을_하이픈으로_바꿔_본다(String name) {
        assertThat(candidates(file("docs/" + name))).containsExactly(new RepoDocCandidate(FAQ, "docs/" + name));
    }

    // ── ② 종류 ──────────────────────────────────────────────

    @ParameterizedTest
    @ValueSource(
            strings = {
                "security",
                "permission",
                "permissions",
                "privacy",
                "sandbox",
                "sandboxing",
                "telemetry",
                "data-usage",
                "data-handling",
                "data-retention",
                "safety",
                "threat-model",
                "trust-model",
                "containerization"
            })
    void 보안_낱말은_이름이_같거나_낱말로_들어_있으면_된다(String word) {
        assertKindByWord(SECURITY, word);
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "pricing",
                "billing",
                "cost",
                "costs",
                "usage-limit",
                "usage-limits",
                "rate-limit",
                "rate-limits",
                "limits",
                "quota",
                "quotas",
                "subscription",
                "subscriptions",
                "plans",
                "usage-credits",
                "api-credits",
                "ai-credits",
                "token-usage",
                "usage-tracking"
            })
    void 요금_낱말은_이름이_같거나_낱말로_들어_있으면_된다(String word) {
        assertKindByWord(COST, word);
    }

    /** 12/27에 openui의 사진 저작자 목록이 요금 문서로 골라졌다. */
    @Test
    void BE_129_credits_한_낱말은_저작자_표시라_요금이_아니다() {
        assertThat(candidates(
                        file("docs/public/appless/photo-credits.txt"),
                        file("docs/content/docs/gateway/pricing-credits.mdx"),
                        file("docs/credits.md")))
                .containsExactly(new RepoDocCandidate(COST, "docs/content/docs/gateway/pricing-credits.mdx"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"faq", "faqs", "troubleshooting", "known-issues", "limitations"})
    void FAQ_낱말은_이름이_같거나_낱말로_들어_있으면_된다(String word) {
        assertKindByWord(FAQ, word);
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "quickstart",
                "quick-start",
                "getting-started",
                "get-started",
                "first-steps",
                "first-session",
                "tutorial",
                "usage",
                "user-guide",
                "guide",
                "how-it-works",
                "overview",
                "introduction",
                "intro",
                "concepts",
                "core-concepts"
            })
    void 시작하기는_이름이_똑같을_때만이다(String name) {
        assertKindByExactName(START, name);
    }

    @ParameterizedTest
    @ValueSource(strings = {"example", "examples", "demos", "showcase", "cookbook", "recipes", "samples", "use-cases"})
    void 예제는_이름이_똑같을_때만이다(String name) {
        assertKindByExactName(EXAMPLE, name);
    }

    static void assertKindByWord(RepoDocumentKind kind, String word) {
        assertThat(candidates(
                        file("docs/" + word + ".md"),
                        file("docs/zz-" + word + "-zz.md"),
                        file("docs/zz" + word + "zz.md")))
                .containsExactly(
                        new RepoDocCandidate(kind, "docs/" + word + ".md"),
                        new RepoDocCandidate(kind, "docs/zz-" + word + "-zz.md"));
    }

    static void assertKindByExactName(RepoDocumentKind kind, String name) {
        assertThat(candidates(file("docs/" + name + ".md"), file("docs/zz-" + name + ".md")))
                .containsExactly(new RepoDocCandidate(kind, "docs/" + name + ".md"));
    }

    @Test
    void 여러_종류에_맞으면_위의_종류이고_맞는_종류가_없으면_버린다() {
        assertThat(candidates(file("docs/faq-pricing-security.md"), file("docs/faq-pricing.md"), file("docs/hello.md")))
                .containsExactly(
                        new RepoDocCandidate(SECURITY, "docs/faq-pricing-security.md"),
                        new RepoDocCandidate(COST, "docs/faq-pricing.md"));
    }

    // ── ③ 종류 안의 순서 ─────────────────────────────────────

    @Test
    void README가_링크한_문서가_이름이_똑같은_것보다_먼저다() {
        assertThat(paths("[데이터](docs/deep/data-privacy.md)", "docs/security.md", "docs/deep/data-privacy.md"))
                .containsExactly("docs/deep/data-privacy.md", "docs/security.md");
    }

    @Test
    void 이름이_똑같은_것_다음은_문서_폴더가_얕은_것_안에서_얕은_것_짧은_것_글자순이다() {
        assertThat(selected(
                        "docs/app-security.md",
                        "a/docs/privacy.md",
                        "docs/a/safety.md",
                        "docs/telemetry.md",
                        "docs/sandbox.md",
                        "docs/privacy.md"))
                .containsExactly(
                        "docs/privacy.md",
                        "docs/sandbox.md",
                        "docs/telemetry.md",
                        "docs/a/safety.md",
                        "a/docs/privacy.md",
                        "docs/app-security.md");
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "[a](docs/x/my-security.md)",
                "[a](./docs/x/my-security.md#top)",
                "[a](/docs/x/My-Security.md \"제목\")",
                "[a](<docs/x/my-security.md>)",
                "[a](docs/y/../x/my%2Dsecurity.md)",
                "[a]: docs/x/my-security.md",
                "<a href=\"docs/x/my-security.md\">a</a>",
                "`a <docs/x/my-security.md>`_",
                "link:docs/x/my-security.md[a]",
                "[a](https://github.com/Octo/Cat/blob/main/docs/x/my-security.md?plain=1)",
                "https://github.com/octo/cat/tree/main/docs/x/my-security.md"
            })
    void README_링크는_상대_주소와_같은_레포의_GitHub_주소다(String readme) {
        assertThat(paths(readme, "docs/security.md", "docs/x/my-security.md"))
                .containsExactly("docs/x/my-security.md", "docs/security.md");
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "[a](https://github.com/other/cat/blob/main/docs/x/my-security.md)",
                "[a](https://example.com/docs/x/my-security.md)",
                "[a](//example.com/docs/x/my-security.md)",
                "docs/x/my-security.md",
                "[a](docs/%zz)"
            })
    void 다른_레포나_바깥_주소는_링크로_보지_않는다(String readme) {
        assertThat(paths(readme, "docs/security.md", "docs/x/my-security.md"))
                .containsExactly("docs/security.md", "docs/x/my-security.md");
    }

    @Test
    void README가_폴더를_링크하면_그_폴더의_README를_링크한_것으로_본다() {
        assertThat(paths(
                        "[예제](https://github.com/octo/cat/tree/main/pkg/examples/)",
                        "examples/README.md",
                        "pkg/examples/README.md"))
                .containsExactly("pkg/examples/README.md", "examples/README.md");
    }

    // ── ④ 언어 ──────────────────────────────────────────────

    @ParameterizedTest
    @ValueSource(
            strings = {
                "docs/zh/faq.md",
                "docs/zh-CN/faq.md",
                "docs/pt_BR/faq.md",
                "docs/faq.zh-CN.md",
                "docs/faq_ja.md",
                "docs/faq-ko.md",
                "docs/faq/README.zh.md"
            })
    void 번역이_아닌_후보가_있으면_번역은_버리고_번역만_있으면_고른다(String translated) {
        assertThat(selected(translated, "docs/sub/my-faq.md")).containsExactly("docs/sub/my-faq.md");
        assertThat(selected(translated)).containsExactly(translated);
    }

    @Test
    void 번역만_있으면_1개만_남기고_다른_종류의_언어에는_영향이_없다() {
        assertThat(selected("docs/zh/faq.md", "docs/ja/faq.md", "docs/zh/quickstart.md", "docs/quickstart.md"))
                .containsExactly("docs/ja/faq.md", "docs/quickstart.md");
    }

    @Test
    void 영어_표시는_번역이_아니다() {
        assertThat(selected("docs/en/faq.md", "docs/faq.en.md", "docs/zh/faq.md"))
                .containsExactlyInAnyOrder("docs/en/faq.md", "docs/faq.en.md");
    }

    // ── ⑥ 받은 뒤 버리는 것 ──────────────────────────────────

    static boolean useful(String path, String content) {
        return RepoDocSelector.isUseful(new RepoDocCandidate(SECURITY, path), content);
    }

    /** 남은 글의 글자 수가 {@code minChars}이면 남고 하나 적으면 버린다. {@code %s} 자리가 남는 글이다. */
    static void assertMinChars(String path, int minChars, String template) {
        assertThat(useful(path, template.replace("%s", "x".repeat(minChars)))).isTrue();
        assertThat(useful(path, template.replace("%s", "x".repeat(minChars - 1))))
                .isFalse();
    }

    @ParameterizedTest
    @CsvSource({
        "SECURITY.md, Please REPORT any Vulnerability, false",
        "SECURITY.md, Report a security issue to us, false",
        "SECURITY.md, We keep your data on your machine, true",
        "SECURITY.md, Known vulnerability list, false",
        "docs/security.md, Please report any vulnerability, false",
        "docs/security.md, We keep your data on your machine, true",
        "docs/01-Security.zh-CN.md, 请报告漏洞, false",
        "SECURITY.md, 취약점은 메일로 알려 주세요, false",
        "SECURITY.md, 脆弱性はメールで, false",
        "privacy.md, Please report any vulnerability, true",
        "docs/permissions.md, Please report any vulnerability, true",
        "docs/app-security.md, Please report any vulnerability, true"
    })
    void 이름이_security인_문서가_신고_이야기뿐이면_버린다(String path, String content, boolean useful) {
        assertThat(useful(path, content)).isEqualTo(useful);
    }

    @Test
    void BE_129_신고_절을_뺀_나머지가_맨_위는_1500자_폴더_안은_500자부터_남는다() {
        String template = "# Security Policy\n\n## Reporting a Vulnerability\n\nEmail us.\n\n## Defaults\n\n%s\n";

        assertMinChars("SECURITY.md", 1_500, template);
        assertMinChars("docs/security.md", 500, template);
        assertMinChars("docs/a/security.md", 500, template.replace("\n", "\r\n"));
    }

    @Test
    void BE_129_나머지는_부분마다_앞뒤_공백과_소제목_줄을_빼고_센다() {
        String first = "앞".repeat(700) + "\n\n\n## Defaults\n\n\n";

        assertMinChars("SECURITY.md", 800, first + "%s\n\n\n## Reporting\n\n메일\n");
        assertMinChars("SECURITY.md", 800, first + "%s\n\n\n## Contact\n\nreport\n");
    }

    @Test
    void BE_129_신고_낱말이_없으면_길이와_상관없이_남는다() {
        assertThat(useful("SECURITY.md", "## Scope\n\n짧은 글")).isTrue();
        assertThat(useful("docs/security.md", "짧은 글")).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"# Security Policy", "# Reporting Security Issues", "Vulnerability Reporting\n==="})
    void BE_129_문서_제목이_신고_소제목이어도_아래_단계의_글은_남는다(String title) {
        assertMinChars("SECURITY.md", 1_500, title + "\n\n## Defaults\n\n%s\n\n## Disclosure\n\n" + "y".repeat(3_000));
    }

    @Test
    void BE_129_신고_소제목인_문서_제목은_자기_본문만_빠진다() {
        assertMinChars("SECURITY.md", 1_500, "# Reporting\n\n" + "y".repeat(3_000) + "\n\n## Defaults\n\n%s");
    }

    @Test
    void BE_129_신고_소제목의_아래_단계도_빠지고_같은_단계부터_다시_남는다() {
        String below = "## Reporting\n\n### Email\n\n" + "y".repeat(3_000) + "\n\n#### PGP\n\n" + "y".repeat(3_000);

        assertMinChars("SECURITY.md", 1_500, below + "\n\n## Defaults\n\n%s");
        assertMinChars("SECURITY.md", 1_500, "### Timeline\n\nyy\n\n## Defaults\n\n%s\n\n" + below);
    }

    @Test
    void BE_129_접힌_신고_안내가_닫힌_뒤의_글은_남는다() {
        String folded = "<details>\n<summary>How to report</summary>\n" + "y".repeat(3_000) + "\n</details>\n\n";

        assertThat(useful("SECURITY.md", folded + "x".repeat(1_500))).isTrue();
        assertThat(useful("SECURITY.md", folded + "x".repeat(1_400))).isFalse();
    }

    @Test
    void BE_129_신고_소제목이_없으면_신고_낱말이_든_문단만_빠진다() {
        assertMinChars(
                "SECURITY.md", 1_500, "# Security\n\nPlease report bugs\nby email. " + "y".repeat(3_000) + "\n \n%s");
        assertMinChars("docs/security.md", 500, "%s\n\n" + "y".repeat(3_000) + " vulnerable");
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "Report",
                "Reports",
                "How to report",
                "🔒 Reporting a bug",
                "For the reporter",
                "Coordinated Disclosure",
                "Vulnerabilities",
                "Our response",
                "Timeline",
                "Supported  Versions",
                "Severity",
                "Out of scope",
                "Safe Harbor",
                "Acknowledgements",
                "Recognition",
                "Hall of Fame",
                "Thanks",
                "PGP key",
                "Bug bounty",
                "Past CVEs",
                "Advisories",
                "What to include",
                "What to expect",
                "Required information",
                "Classification",
                "报告问题",
                "漏洞",
                "披露",
                "报送",
                "范围",
                "신고 방법",
                "취약점",
                "脆弱性",
                "報告",
                "開示"
            })
    void BE_129_신고_소제목의_글은_세지_않는다(String heading) {
        assertThat(useful("SECURITY.md", "## " + heading + "\n\nvulnerability " + "x".repeat(5_000)))
                .isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {"Telescope", "Reported speed", "Scoped tokens", "Responses", "Sandbox"})
    void BE_129_신고_소제목은_낱말_단위로_본다(String heading) {
        assertThat(useful("SECURITY.md", "## " + heading + "\n\n" + "x".repeat(1_500) + "\n\n## Reporting\n\n메일"))
                .isTrue();
    }

    /** future-agi 모양: 5,547자가 모두 신고 이야기다. */
    static String reportingOnlyPolicy() {
        String start = """
                # Security Policy

                ## Supported Versions

                | Version | Supported |
                | --- | --- |
                | 1.x | yes |

                ## Reporting a Vulnerability

                Please do not open a public issue. Email security@example.test.

                ### What to include

                - Steps to reproduce

                ## Our Response

                We answer within two days.

                ## Disclosure Timeline

                ```bash
                # Not a heading
                ```

                ## Scope

                """;
        return start + "x".repeat(5_546 - start.length()) + "\n";
    }

    @Test
    void BE_129_모두_신고_이야기면_5547자여도_버린다() {
        assertThat(reportingOnlyPolicy()).hasSize(5_547);
        assertThat(useful("SECURITY.md", reportingOnlyPolicy())).isFalse();
    }

    @Test
    @Timeout(60)
    void BE_129_닫히지_않은_울타리와_문단이_아주_많아도_몇_초_안에_끝난다() {
        for (String unit : List.of("```js\n", "<!--\n", "report\n\n", "a\n---\n", "\n \n")) {
            long started = System.nanoTime();
            useful("SECURITY.md", "vulnerability\n\n" + unit.repeat(40_000));
            assertThat(Duration.ofNanos(System.nanoTime() - started)).as(unit).isLessThan(Duration.ofSeconds(5));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " \n\t ", "글\u0000자"})
    void 공백뿐인_글과_DB에_저장할_수_없는_글은_버린다(String content) {
        assertThat(RepoDocSelector.isUseful(new RepoDocCandidate(FAQ, "docs/faq.md"), content))
                .isFalse();
    }
}
