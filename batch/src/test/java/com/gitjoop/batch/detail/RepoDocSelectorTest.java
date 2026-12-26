package com.gitjoop.batch.detail;

import static com.gitjoop.core.repo.RepoDocumentKind.COST;
import static com.gitjoop.core.repo.RepoDocumentKind.EXAMPLE;
import static com.gitjoop.core.repo.RepoDocumentKind.FAQ;
import static com.gitjoop.core.repo.RepoDocumentKind.SECURITY;
import static com.gitjoop.core.repo.RepoDocumentKind.START;
import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.core.repo.RepoDocumentKind;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;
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
                "credits",
                "token-usage",
                "usage-tracking"
            })
    void 요금_낱말은_이름이_같거나_낱말로_들어_있으면_된다(String word) {
        assertKindByWord(COST, word);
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

    static final String REPORT_ONLY = "Please report a vulnerability by email.";

    @ParameterizedTest
    @CsvSource({
        "SECURITY.md, Please REPORT any Vulnerability, false",
        "SECURITY.md, Report a security issue to us, false",
        "SECURITY.md, We keep your data on your machine, true",
        "SECURITY.md, Known vulnerability list, true",
        "docs/security.md, Please report any vulnerability, true",
        "privacy.md, Please report any vulnerability, true"
    })
    void 맨_위_SECURITY가_취약점_신고_방법만_적힌_글이면_버린다(String path, String content, boolean useful) {
        assertThat(RepoDocSelector.isUseful(new RepoDocCandidate(SECURITY, path), content))
                .isEqualTo(useful);
    }

    @Test
    void 신고_문구가_있어도_5000자부터는_버리지_않는다() {
        RepoDocCandidate root = new RepoDocCandidate(SECURITY, "SECURITY.md");
        assertThat(RepoDocSelector.isUseful(root, REPORT_ONLY + "x".repeat(4_999 - REPORT_ONLY.length())))
                .isFalse();
        assertThat(RepoDocSelector.isUseful(root, REPORT_ONLY + "x".repeat(5_000 - REPORT_ONLY.length())))
                .isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " \n\t ", "글\u0000자"})
    void 공백뿐인_글과_DB에_저장할_수_없는_글은_버린다(String content) {
        assertThat(RepoDocSelector.isUseful(new RepoDocCandidate(FAQ, "docs/faq.md"), content))
                .isFalse();
    }
}
