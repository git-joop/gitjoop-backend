package com.gitjoop.batch.describe;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.batch.describe.ReadmeChangeJudge.Action;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/** BE-069: README 변화 판단 ⓐ~ⓓ(02-architecture.md §2.7 ②). */
class ReadmeChangeJudgeTest {

    static final String BASE =
            IntStream.rangeClosed(1, 10).mapToObj(i -> "line " + i).collect(Collectors.joining("\n"));

    static final int MAX = 20_000;

    @Test
    void 공백과_줄바꿈만_다르면_그대로_둔다() {
        String spaced = "  " + BASE.replace("\n", "\n\n  ").replace("line 3", "line\t 3") + "\n\n";

        assertThat(ReadmeChangeJudge.decide(BASE, spaced, null, MAX).action()).isEqualTo(Action.UNCHANGED);
    }

    @Test
    void 영향_없음으로_본_README와_같으면_다시_묻지_않는다() {
        String today = BASE.replace("line 4", "line four");
        String hash = ReadmeChangeJudge.decide(BASE, today, null, MAX).readmeHash();

        assertThat(ReadmeChangeJudge.decide(BASE, today + "\n  ", hash, MAX).action())
                .isEqualTo(Action.ALREADY_SEEN);
        assertThat(ReadmeChangeJudge.decide(BASE, today + " more", hash, MAX).action())
                .isEqualTo(Action.JUDGE);
    }

    @Test
    void 일부만_바뀌면_앞뒤_2줄_diff로_판단을_요청한다() {
        ReadmeChangeJudge.Decision d = ReadmeChangeJudge.decide(BASE, BASE.replace("line 5", "line five"), null, MAX);

        assertThat(d.action()).isEqualTo(Action.JUDGE);
        assertThat(d.diff())
                .contains("@@ -3,5 +3,5 @@")
                .contains(" line 3\n line 4\n-line 5\n+line five\n line 6\n line 7")
                .doesNotContain("line 2\n");
    }

    @Test
    void 바뀐_줄이_바탕_줄_수의_50퍼센트_이상이면_고쳐_쓴다() {
        String twoChanged = BASE.replace("line 1\n", "one\n").replace("line 2\n", "two\n");
        String threeChanged = twoChanged.replace("line 3\n", "three\n");

        assertThat(ReadmeChangeJudge.decide(BASE, twoChanged, null, MAX).action())
                .as("바뀐 줄 4(빠진 2 + 더한 2) < 10의 50%")
                .isEqualTo(Action.JUDGE);
        assertThat(ReadmeChangeJudge.decide(BASE, threeChanged, null, MAX).action())
                .as("바뀐 줄 6 ≥ 5")
                .isEqualTo(Action.REWRITE);
        assertThat(ReadmeChangeJudge.decide(BASE, BASE + "\nadd 1\nadd 2\nadd 3\nadd 4\nadd 5", null, MAX)
                        .action())
                .as("더한 줄 5 ≥ 5")
                .isEqualTo(Action.REWRITE);
    }

    @Test
    void 줄_비교는_앞뒤_공백과_빈_줄을_빼고_센다() {
        String today = BASE.replace("line 1", "   line 1   ").replace("line 2\n", "line 2\n\n\n") + " x";

        ReadmeChangeJudge.Decision d = ReadmeChangeJudge.decide(BASE, today, null, MAX);

        assertThat(d.action()).isEqualTo(Action.JUDGE);
    }

    @Test
    void diff가_최대_입력_길이를_넘으면_판단_없이_고쳐_쓴다() {
        String base = IntStream.range(0, 400).mapToObj(i -> "line " + i).collect(Collectors.joining("\n"));
        String today = base.replace("line 7\n", "line 7 " + "x".repeat(200) + "\n");

        assertThat(ReadmeChangeJudge.decide(base, today, null, MAX).action()).isEqualTo(Action.JUDGE);
        assertThat(ReadmeChangeJudge.decide(base, today, null, 100).action()).isEqualTo(Action.REWRITE);
    }
}
