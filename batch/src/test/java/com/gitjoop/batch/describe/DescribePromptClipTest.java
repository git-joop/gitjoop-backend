package com.gitjoop.batch.describe;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.core.describe.DescriptionCategory;
import com.gitjoop.core.describe.DescriptionHow;
import com.gitjoop.core.describe.RepoDescriptionContent;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.Test;

/** BE-117: 레포 설명·바뀜 판단 요청도 글을 이모지 한가운데서 자르지 않는다 (01-backend-setup.md §5.1 "입력 최대 길이"). */
class DescribePromptClipTest {

    static final RepoDescriptionContent CURRENT = new RepoDescriptionContent(
            "한 줄 요약",
            List.of("기능 하나", "기능 둘"),
            DescriptionCategory.DEV_TOOLS,
            List.of("무엇 문단"),
            new DescriptionHow(List.of("어떻게 문단"), null),
            List.of("누구 문단"),
            null);
    static final String README = "가".repeat(9) + "🚀";
    static final String DIFF = "나".repeat(9) + "🚀";
    static final String CLIPPED_DIFF =
            "<readme_diff>\n" + "나".repeat(9) + "\n</readme_diff>\n(글이 길어 앞 10자만 넣었어요. 전체 11자)";

    final DescribePrompt prompt = new DescribePrompt(10);

    @Test
    void 레포_설명_요청의_README와_바뀐_부분은_이모지_한가운데서_자르지_않는다() {
        String user = prompt.describe(
                        new DescribeInput("octo/cat", null, List.of(), null, null, null, README, CURRENT, DIFF))
                .userPrompt();

        assertThat(user)
                .contains("<readme>\n" + "가".repeat(9) + "\n</readme>\n(글이 길어 앞 10자만 넣었어요. 전체 11자)", CLIPPED_DIFF);
        assertThat(StandardCharsets.UTF_8.newEncoder().canEncode(user)).isTrue();
    }

    @Test
    void 바뀜_판단_요청의_바뀐_부분은_이모지_한가운데서_자르지_않는다() {
        String user = prompt.judge("octo/cat", DIFF, CURRENT).userPrompt();

        assertThat(user).contains(CLIPPED_DIFF);
        assertThat(StandardCharsets.UTF_8.newEncoder().canEncode(user)).isTrue();
    }
}
