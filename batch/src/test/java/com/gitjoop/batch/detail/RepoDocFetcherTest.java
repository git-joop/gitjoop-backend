package com.gitjoop.batch.detail;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

/** BE-121: 레포 문서를 받는 순서·개수·요청 수·실패 처리 (02-architecture.md §2.5 ⑤·⑥). */
@ExtendWith(OutputCaptureExtension.class)
class RepoDocFetcherTest {

    final FakeGitHubClient gitHub = new FakeGitHubClient();
    final FakeGitHubClient.RepoState cat = gitHub.repo("octo/cat");
    final RepoDocFetcher fetcher = new RepoDocFetcher(gitHub);

    @AfterEach
    void clearInterrupt() {
        Thread.interrupted();
    }

    void docs(String... paths) {
        for (String path : paths) {
            cat.docs.put(path, "글 " + path);
        }
    }

    List<String> fetch() {
        return fetcher.fetch("octo", "cat", "# 고양이").stream()
                .map(FetchedRepoDoc::path)
                .toList();
    }

    @Test
    void 종류마다_3개씩_있으면_종류_순서로_1개씩_5개를_받는다() {
        for (String folder : List.of("docs/", "docs/a/", "docs/b/")) {
            docs(folder + "examples.md", folder + "guide.md", folder + "faq.md", folder + "pricing.md");
            docs(folder + "security.md");
        }

        assertThat(fetch())
                .containsExactly(
                        "docs/security.md", "docs/pricing.md", "docs/faq.md", "docs/guide.md", "docs/examples.md");
        assertThat(gitHub.docCalls).hasSize(6);
    }

    @Test
    void 보안_3개와_시작하기_1개면_보안_2개와_시작하기_1개다() {
        docs("docs/security.md", "docs/a/security.md", "docs/b/security.md", "docs/guide.md");

        assertThat(fetch()).containsExactly("docs/security.md", "docs/guide.md", "docs/a/security.md");
    }

    @Test
    void 두_바퀴째에도_5개가_차면_멈춘다() {
        docs("docs/security.md", "docs/a/security.md", "docs/pricing.md", "docs/a/pricing.md");
        docs("docs/faq.md", "docs/a/faq.md");

        assertThat(fetch())
                .containsExactly(
                        "docs/security.md",
                        "docs/pricing.md",
                        "docs/faq.md",
                        "docs/a/security.md",
                        "docs/a/pricing.md");
    }

    @Test
    void 신고_방법만_적힌_맨_위_SECURITY는_버리고_다음_보안_후보를_받는다() {
        cat.docs.put("SECURITY.md", "Please report any vulnerability by email.");
        cat.docs.put("docs/security.md", "데이터는 내 컴퓨터에만 저장합니다.");
        docs("docs/guide.md");

        assertThat(fetch()).containsExactly("docs/security.md", "docs/guide.md");
    }

    @Test
    void BE_129_신고_이야기뿐이면_길어도_버리고_다음_보안_후보를_받는다() {
        cat.docs.put("SECURITY.md", RepoDocSelectorTest.reportingOnlyPolicy());
        docs("docs/permissions.md");

        assertThat(fetch()).containsExactly("docs/permissions.md");
        assertThat(gitHub.docCalls)
                .containsExactly("files octo/cat", "SECURITY.md octo/cat", "docs/permissions.md octo/cat");
    }

    @Test
    void 받기_시도는_404와_버린_것까지_8번이다() {
        for (int i = 0; i < 10; i++) {
            cat.docs.put("docs/f" + i + "/security.md", i % 2 == 0 ? null : " ");
        }
        docs("docs/guide.md");

        assertThat(fetch()).isEmpty();
        assertThat(gitHub.docCalls).as("파일 목록 1번 + 문서 8번").hasSize(9);
    }

    @Test
    void 문서를_받다_실패하면_더_요청하지_않고_받은_것만_돌려주며_경고_한_줄에_외부_글이_없다(CapturedOutput output) {
        docs("docs/security.md", "docs/pricing.md", "docs/faq.md", "docs/guide.md");
        cat.onDocCall = what -> {
            if (what.equals("docs/faq.md")) {
                throw new GitHubClientException("외부 응답 글", new IllegalStateException("비밀 본문"));
            }
        };

        assertThat(fetch()).containsExactly("docs/security.md", "docs/pricing.md");
        assertThat(gitHub.docCalls).doesNotContain("docs/guide.md octo/cat");
        assertThat(output.getAll().lines().filter(line -> line.contains("레포 문서를 받지 못함")))
                .singleElement()
                .satisfies(line -> assertThat(line)
                        .contains("WARN", "(octo/cat)", "GitHubClientException ← IllegalStateException"));
        assertThat(output.getAll()).doesNotContain("외부 응답 글", "비밀 본문", "faq.md");
    }

    @Test
    void 파일_목록을_받지_못하면_문서가_0개다() {
        cat.onDocCall = what -> {
            throw new GitHubClientException("403");
        };

        assertThat(fetch()).isEmpty();
        assertThat(gitHub.docCalls).containsExactly("files octo/cat");
    }

    @Test
    void 인터럽트된_실패는_삼키지_않는다() {
        docs("docs/security.md");
        cat.onDocCall = what -> {
            Thread.currentThread().interrupt();
            throw new GitHubClientException("인터럽트");
        };

        assertThatThrownBy(this::fetch).isInstanceOf(GitHubClientException.class);
        assertThat(Thread.currentThread().isInterrupted()).isTrue();
    }
}
