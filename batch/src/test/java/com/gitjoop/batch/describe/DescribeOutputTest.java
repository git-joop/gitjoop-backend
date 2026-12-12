package com.gitjoop.batch.describe;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.core.describe.DescriptionCategory;
import com.gitjoop.core.describe.RepoDescriptionContent;
import org.junit.jupiter.api.Test;

/** BE-069: 레포 설명 출력 읽기. 형식만 보고 개수는 검사하지 않는다(DEC-14, gitjoop-docs#188). */
class DescribeOutputTest {

    @Test
    void 형식이_맞으면_칸을_모두_읽는다() {
        DescribeOutput.Read read = DescribeOutput.read(FakeDescribeLlm.VALID);

        RepoDescriptionContent c = read.content();
        assertThat(read.failure()).isNull();
        assertThat(c).isNotNull();
        assertThat(c.summary()).isEqualTo("한 문장");
        assertThat(c.features()).containsExactly("기능 하나", "기능 둘", "기능 셋");
        assertThat(c.category()).isEqualTo(DescriptionCategory.DEV_TOOLS);
        assertThat(c.what()).containsExactly("무엇을 **해요**.");
        assertThat(c.how().paragraphs()).containsExactly("이렇게 `run` 해요.");
        assertThat(c.how().flow()).extracting(s -> s.name()).containsExactly("하나", "둘", "셋");
        assertThat(c.who()).containsExactly("개발자에게 맞아요.");
        assertThat(c.changeNote()).isEqualTo("설치 방법이 바뀌었어요");
    }

    @Test
    void flow가_null이거나_changeNote가_비면_null이다() {
        String text = FakeDescribeLlm.VALID
                .replaceAll("\"flow\":\\[.*?\\]\\}", "\"flow\":null}")
                .replace("\"설치 방법이 바뀌었어요\"", "\"  \"");

        RepoDescriptionContent c = DescribeOutput.read(text).content();

        assertThat(c).isNotNull();
        assertThat(c.how().flow()).isNull();
        assertThat(c.changeNote()).isNull();
    }

    @Test
    void 기능_수가_2개나_6개여도_받은_그대로_읽는다() {
        String two = FakeDescribeLlm.VALID.replace("[\"기능 하나\",\"기능 둘\",\"기능 셋\"]", "[\"a\",\"b\"]");
        String six =
                FakeDescribeLlm.VALID.replace("[\"기능 하나\",\"기능 둘\",\"기능 셋\"]", "[\"a\",\"b\",\"c\",\"d\",\"e\",\"f\"]");

        assertThat(DescribeOutput.read(two).content().features()).containsExactly("a", "b");
        assertThat(DescribeOutput.read(six).content().features()).hasSize(6);
    }

    @Test
    void 형식이_틀리면_읽을_수_없다() {
        assertThat(DescribeOutput.read("not json").failure()).isEqualTo("JSON이 아님");
        assertThat(DescribeOutput.read("[1]").failure()).isEqualTo("JSON 객체가 아님");
        assertThat(DescribeOutput.read(FakeDescribeLlm.VALID.replace("\"DEV_TOOLS\"", "\"GAMES\""))
                        .failure())
                .isEqualTo("형식이 맞지 않음: category가 정한 분류가 아님(GAMES)");
        assertThat(DescribeOutput.read(FakeDescribeLlm.VALID.replace("\"summary\":\"한 문장\"", "\"summary\":3"))
                        .failure())
                .isEqualTo("형식이 맞지 않음: summary");
        assertThat(DescribeOutput.read(FakeDescribeLlm.VALID.replace("\"features\":[", "\"features\":[1,"))
                        .failure())
                .isEqualTo("형식이 맞지 않음: features");
        assertThat(DescribeOutput.read(FakeDescribeLlm.VALID.replace("\"what\"", "\"wat\""))
                        .failure())
                .isEqualTo("형식이 맞지 않음: what");
        assertThat(DescribeOutput.read(FakeDescribeLlm.VALID.replace("\"flow\":[", "\"flow\":[3,"))
                        .failure())
                .isEqualTo("형식이 맞지 않음: how.flow[0]");
        assertThat(DescribeOutput.read(FakeDescribeLlm.VALID.replace("\"who\":[", "\"who\":\"x\",\"y\":["))
                        .failure())
                .isEqualTo("형식이 맞지 않음: who");
    }

    @Test
    void 판단_출력은_affects_불리언과_reason_문자열만_읽는다() {
        DescribeOutput.JudgeRead ok = DescribeOutput.readJudgement("{\"affects\":true,\"reason\":\" 새 기능 \"}");
        assertThat(ok.judgement()).isEqualTo(new DescribeOutput.Judgement(true, "새 기능"));
        assertThat(DescribeOutput.readJudgement("{\"affects\":\"true\",\"reason\":\"x\"}")
                        .failure())
                .isEqualTo("형식이 맞지 않음: affects");
        assertThat(DescribeOutput.readJudgement("{\"affects\":false}").failure())
                .isEqualTo("형식이 맞지 않음: reason");
        assertThat(DescribeOutput.readJudgement("x").failure()).isEqualTo("JSON이 아님");
    }
}
