package com.gitjoop.batch.describe;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.batch.detail.ReadmeTailSelector;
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

    /** BE-131: 긴 README의 뒤쪽에서 고른 부분은 전체 소개에만 넣는다 (01-backend-setup.md §5.1 "README 뒤쪽 절"). */
    @Test
    void BE_131_레포_설명_요청에는_긴_README의_뒤쪽에서_고른_부분이_없다() {
        String readme = "가".repeat(998) + "\n\n## License\n\nMIT\n";

        String user = new DescribePrompt(1_000)
                .describe(new DescribeInput("octo/cat", null, List.of(), null, null, null, readme, null, null))
                .userPrompt();

        assertThat(ReadmeTailSelector.select(readme, 1_000)).as("전체 소개라면 고를 부분").hasSize(1);
        assertThat(user)
                .contains("\n</readme>\n(글이 길어 앞 1000자만 넣었어요. 전체 " + readme.length() + "자)")
                .doesNotContain("readme_part", "골라낸 부분", "MIT");
    }

    @Test
    void 바뀜_판단_요청의_바뀐_부분은_이모지_한가운데서_자르지_않는다() {
        String user = prompt.judge("octo/cat", DIFF, CURRENT).userPrompt();

        assertThat(user).contains(CLIPPED_DIFF);
        assertThat(StandardCharsets.UTF_8.newEncoder().canEncode(user)).isTrue();
    }
}
