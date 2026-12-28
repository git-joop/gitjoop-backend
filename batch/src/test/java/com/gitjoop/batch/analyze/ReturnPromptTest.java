package com.gitjoop.batch.analyze;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

/** BE-080: 다시 돌아온 소개 형식의 입력·출력 (02-architecture.md §2.5 "4단계 다시 돌아온 소개"). */
class ReturnPromptTest {

    static ReturnInput input(String oneLiner, String readmeDiff, List<AnalysisInput.ReleaseNote> releases) {
        return new ReturnInput(
                "octo/cat",
                LocalDate.of(2026, 12, 13),
                3,
                321,
                54_321,
                LocalDate.of(2026, 12, 1),
                null,
                oneLiner,
                readmeDiff,
                null,
                releases);
    }

    @Test
    void 레포_설명이_없으면_한_문장_설명을_넣고_그것도_없으면_없음이다() {
        AnalysisPrompt prompt = new AnalysisPrompt(20_000);

        String withLine = prompt.userPrompt(input("회의록을\n정리해요", "+새 줄", List.of()));
        String without = prompt.userPrompt(input(null, "+새 줄", List.of()));

        assertThat(withLine)
                .contains(
                        "- 이름: octo/cat\n",
                        "- 오늘 순위: 3위\n",
                        "- 오늘 받은 스타: 321\n",
                        "- 총 스타: 54,321 (글에 쓸 때는 54.3k)\n",
                        "- 마지막 소개일: 2026-12-01 (오늘 기준 12일 전)\n",
                        "## 한 문장 설명\n회의록을 정리해요\n",
                        "## CHANGELOG 추가분 (마지막 소개일의 상세 수집 이후)\n(추가분 없음)",
                        "## 릴리스 노트 (마지막 소개일의 상세 수집 이후 나온 정식 릴리스)\n(없음)",
                        "## 근거 ID로 쓸 수 있는 값\n- readme\n")
                .doesNotContain("지금 저장소 설명", "직전 순위", "## README\n");
        assertThat(without).contains("## 한 문장 설명\n(없음)\n");
    }

    @Test
    void 릴리스는_최신_5개만_넣고_근거도_그_5개만_허용한다() {
        List<AnalysisInput.ReleaseNote> releases = List.of(
                note("v1", "2026-12-02"),
                note("v2", "2026-12-03"),
                note("v3", "2026-12-04"),
                note("v4", "2026-12-05"),
                note("v5", "2026-12-06"),
                note("v6", "2026-12-07"));

        ReturnInput in = input(null, null, releases);

        assertThat(AnalysisPrompt.allowedEvidenceIds(in))
                .containsExactly("release:v6", "release:v5", "release:v4", "release:v3", "release:v2");
        assertThat(new AnalysisPrompt(20_000).userPrompt(in)).contains("(최신 릴리스 5개만 넣었어요. 전체 6개)");
    }

    /** BE-108: 머리줄에 나이는 적지만 14일 기준은 없다 (01-backend-setup.md §5.1). */
    @Test
    void 삼십일_전_릴리스도_근거로_허용하고_머리줄에_며칠_전인지_적는다() {
        ReturnInput in = input(null, null, List.of(note("v1", "2026-11-13")));

        assertThat(AnalysisPrompt.allowedEvidenceIds(in)).containsExactly("release:v1");
        assertThat(new AnalysisPrompt(20_000).userPrompt(in))
                .contains("### v1 (2026-11-13, 오늘 기준 30일 전)\n", "- release:v1\n")
                .doesNotContain("14일보다 오래된");
    }

    @Test
    void 출력은_hook이_문자열이면_읽고_reason과_근거는_없어도_된다() {
        assertThat(ReturnOutput.read("{\"hook\":\"돌아왔어요\"}").output())
                .isEqualTo(new ReturnOutput("돌아왔어요", null, List.of()));
        assertThat(ReturnOutput.read("{\"hook\":\"h\",\"reason\":\" \",\"evidenceIds\":[\"readme\",3]}")
                        .output())
                .isEqualTo(new ReturnOutput("h", null, List.of("readme")));
        assertThat(ReturnOutput.read("").failure()).isEqualTo("본문이 비어 있음");
        assertThat(ReturnOutput.read("{\"reason\":\"r\"}").failure()).isEqualTo("문자열 필드가 없음 (hook)");
        assertThat(ReturnOutput.read("\"hook\"").failure()).isEqualTo("JSON 객체가 아님");
        assertThat(ReturnOutput.read("hook:").failure()).startsWith("JSON이 아님 (");
    }

    static AnalysisInput.ReleaseNote note(String tag, String date) {
        return new AnalysisInput.ReleaseNote(tag, tag, Instant.parse(date + "T00:00:00Z"), tag + " 노트");
    }

    /** BE-117: 최대 길이 40(릴리스 노트는 10)의 자리가 이모지 한가운데인 글. */
    @Test
    void 다시_돌아온_소개_요청의_모든_글은_이모지_한가운데서_자르지_않는다() {
        ReturnInput in = new ReturnInput(
                "octo/cat",
                LocalDate.of(2026, 12, 13),
                3,
                321,
                54_321,
                LocalDate.of(2026, 12, 1),
                null,
                null,
                "가".repeat(39) + "🚀",
                "나".repeat(39) + "🚀",
                List.of(new AnalysisInput.ReleaseNote(
                        "v1", "v1", Instant.parse("2026-12-02T00:00:00Z"), "다".repeat(9) + "🚀")));

        String user = new AnalysisPrompt(40).request(in).userPrompt();

        assertThat(user)
                .contains(
                        "가".repeat(39) + "\n</readme_diff>\n(글이 길어 앞 40자만 넣었어요. 전체 41자)",
                        "나".repeat(39) + "\n</changelog_added>\n(글이 길어 앞 40자만 넣었어요. 전체 41자)",
                        "다".repeat(9) + "\n</release_note>\n(글이 길어 앞 10자만 넣었어요. 전체 11자)");
        assertThat(StandardCharsets.UTF_8.newEncoder().canEncode(user)).isTrue();
    }
}
