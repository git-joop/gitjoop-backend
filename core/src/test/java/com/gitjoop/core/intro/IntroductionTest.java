package com.gitjoop.core.intro;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.core.repo.Repo;
import com.gitjoop.core.run.DailyRun;
import com.gitjoop.core.run.DailyRunStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

/** 소개 행의 의도 단위 메서드 (BE-030). DB 없이 엔티티만 확인한다. */
class IntroductionTest {

    private static final Instant CREATED = Instant.parse("2026-11-25T21:00:00Z");
    private static final Instant LATER = Instant.parse("2026-11-25T22:30:00Z");

    private static Introduction intro(IntroVolume planned) {
        DailyRun run = new DailyRun(LocalDate.of(2026, 11, 26), DailyRunStatus.ANALYZING, CREATED);
        Repo repo = new Repo("octo", "cat", LocalDate.of(2026, 11, 26), CREATED);
        return new Introduction(run, repo, 1, planned, CREATED);
    }

    @Test
    void 짧은_소개로_바꾸면_분량_사유_상태와_updated_at이_바뀐다() {
        Introduction i = intro(IntroVolume.FULL);

        i.downgradeToShort(ShortReason.AI_FAILED, AnalysisStatus.FAILED, LATER);

        assertThat(i.getVolume()).isEqualTo(IntroVolume.SHORT);
        assertThat(i.getShortReason()).isEqualTo(ShortReason.AI_FAILED);
        assertThat(i.getAnalysisStatus()).isEqualTo(AnalysisStatus.FAILED);
        assertThat(i.getUpdatedAt()).isEqualTo(LATER);
        assertThat(i.getPlannedVolume()).as("처음 판정은 이력으로 남음").isEqualTo(IntroVolume.FULL);
        assertThat(i.getCreatedAt()).isEqualTo(CREATED);
    }

    @Test
    void 분석_결과를_저장하면_DONE이고_분석_시각과_updated_at이_바뀐다() {
        Introduction i = intro(IntroVolume.FULL);

        i.setDetail("이전 줄글");
        i.recordAnalysis("hook", "한 줄", "쉬운 설명", "이유", "[\"readme\"]", "{\"version\":1,\"sections\":[]}", LATER);

        assertThat(i.getHook()).isEqualTo("hook");
        assertThat(i.getOneLiner()).isEqualTo("한 줄");
        assertThat(i.getEasyExplanation()).isEqualTo("쉬운 설명");
        assertThat(i.getReason()).isEqualTo("이유");
        assertThat(i.getEvidenceIds()).isEqualTo("[\"readme\"]");
        assertThat(i.getDetailDoc()).isEqualTo("{\"version\":1,\"sections\":[]}");
        assertThat(i.getDetail()).as("이전 줄글은 건드리지 않음 (BE-043)").isEqualTo("이전 줄글");
        assertThat(i.getAnalysisStatus()).isEqualTo(AnalysisStatus.DONE);
        assertThat(i.getAnalyzedAt()).isEqualTo(LATER);
        assertThat(i.getUpdatedAt()).isEqualTo(LATER);
        assertThat(i.getVolume()).isEqualTo(IntroVolume.FULL);
    }

    @Test
    void 응답의_토큰_비용_본문을_남겨도_분량과_상태는_그대로다() {
        Introduction i = intro(IntroVolume.FULL);

        i.recordResponse(1200, 300, new BigDecimal("0.0123"), "{\"hook\":\"h\"}", LATER);

        assertThat(i.getAiRawOutput()).isEqualTo("{\"hook\":\"h\"}");
        assertThat(i.getAiFailureReason()).isNull();
        assertThat(i.getInputTokens()).isEqualTo(1200);
        assertThat(i.getOutputTokens()).isEqualTo(300);
        assertThat(i.getCostUsd()).isEqualByComparingTo("0.0123");
        assertThat(i.getAnalyzedAt()).isEqualTo(LATER);
        assertThat(i.getUpdatedAt()).isEqualTo(LATER);
        assertThat(i.getAnalysisStatus()).isEqualTo(AnalysisStatus.PENDING);
        assertThat(i.getVolume()).isEqualTo(IntroVolume.FULL);
    }

    @Test
    void 최종_분량은_지금_분량으로_고정되고_같으면_바꾸지_않는다() {
        Introduction i = intro(IntroVolume.FULL);
        i.downgradeToShort(ShortReason.DEADLINE_PASSED, AnalysisStatus.DEADLINE_PASSED, CREATED);

        assertThat(i.fixFinalVolume(LATER)).isTrue();
        assertThat(i.getFinalVolume()).isEqualTo(IntroVolume.SHORT);
        assertThat(i.getUpdatedAt()).isEqualTo(LATER);

        Instant evenLater = LATER.plusSeconds(60);
        assertThat(i.fixFinalVolume(evenLater)).as("이미 같으면 그대로").isFalse();
        assertThat(i.getUpdatedAt()).isEqualTo(LATER);
    }

    @Test
    void 화면_분량은_최종_분량이_있으면_그것이고_없으면_지금_분량이다() {
        Introduction i = intro(IntroVolume.FULL);
        assertThat(i.getFinalVolume()).isNull();
        assertThat(i.effectiveVolume()).as("고정 전").isEqualTo(IntroVolume.FULL);

        i.fixFinalVolume(LATER);
        i.downgradeToShort(ShortReason.AI_FAILED, AnalysisStatus.FAILED, LATER); // 고정 뒤 바뀌어도 화면은 최종 분량
        assertThat(i.effectiveVolume()).isEqualTo(IntroVolume.FULL);

        assertThat(Introduction.effectiveVolume(null, IntroVolume.SHORT)).isEqualTo(IntroVolume.SHORT);
        assertThat(Introduction.effectiveVolume(IntroVolume.SHORT, IntroVolume.FULL))
                .isEqualTo(IntroVolume.SHORT);
        assertThat(Introduction.effectiveVolume(null, null)).isNull();
    }

    @Test
    void AI_실패로_바꾸면_AI_FAILED_짧은_소개이고_실패_이유를_남긴다() {
        Introduction i = intro(IntroVolume.FULL);

        i.failAnalysis("응답이 REFUSAL로 끝남", LATER);

        assertThat(i.getVolume()).isEqualTo(IntroVolume.SHORT);
        assertThat(i.getShortReason()).isEqualTo(ShortReason.AI_FAILED);
        assertThat(i.getAnalysisStatus()).isEqualTo(AnalysisStatus.FAILED);
        assertThat(i.getAiFailureReason()).isEqualTo("응답이 REFUSAL로 끝남");
        assertThat(i.getUpdatedAt()).isEqualTo(LATER);
    }

    @Test
    void 분석_결과를_저장하면_실패_이유가_비워진다() {
        Introduction i = intro(IntroVolume.FULL);
        i.failAnalysis("호출 실패: timeout", CREATED);

        i.recordAnalysis("hook", "한 줄", "쉬운 설명", null, "[]", null, LATER);

        assertThat(i.getAiFailureReason()).isNull();
    }

    // ── BE-053(C-5 ①): 관리 페이지 다시 분석 (F-038, 02 §6.5) ──────────

    @Test
    void 다시_분석이_성공하면_전체_소개가_되고_사유와_실패_이유가_비워지며_최종_분량도_전체_소개다() {
        Introduction i = intro(IntroVolume.FULL);
        i.failAnalysis("호출 실패: timeout", CREATED);
        i.fixFinalVolume(CREATED);

        i.setDetail("이전 줄글");
        i.recordReanalysis("hook", "한 줄", "쉬운 설명", "이유", "[\"readme\"]", "{\"version\":1,\"sections\":[]}", LATER);

        assertThat(i.getDetailDoc()).isEqualTo("{\"version\":1,\"sections\":[]}");
        assertThat(i.getDetail()).as("이전 줄글은 건드리지 않음 (BE-043)").isEqualTo("이전 줄글");
        assertThat(i.getVolume()).isEqualTo(IntroVolume.FULL);
        assertThat(i.getFinalVolume()).isEqualTo(IntroVolume.FULL);
        assertThat(i.getShortReason()).isNull();
        assertThat(i.getAiFailureReason()).isNull();
        assertThat(i.getAnalysisStatus()).isEqualTo(AnalysisStatus.DONE);
        assertThat(i.getHook()).isEqualTo("hook");
        assertThat(i.getEvidenceIds()).isEqualTo("[\"readme\"]");
        assertThat(i.getAnalyzedAt()).isEqualTo(LATER);
        assertThat(i.getUpdatedAt()).isEqualTo(LATER);
    }

    @Test
    void 최종_분량이_없으면_다시_분석이_성공해도_최종_분량은_비어_있다() {
        Introduction i = intro(IntroVolume.FULL);
        i.failAnalysis("호출 실패: timeout", CREATED);

        i.recordReanalysis("hook", "한 줄", "쉬운 설명", null, "[]", null, LATER);

        assertThat(i.getVolume()).isEqualTo(IntroVolume.FULL);
        assertThat(i.getFinalVolume()).isNull();
    }

    @Test
    void 다시_분석이_실패하면_실패_이유와_updated_at만_바뀐다() {
        Introduction i = intro(IntroVolume.FULL);
        i.failAnalysis("호출 실패: timeout", CREATED);
        i.fixFinalVolume(CREATED);

        i.recordReanalysisFailure("응답이 REFUSAL로 끝남", LATER);

        assertThat(i.getAiFailureReason()).isEqualTo("응답이 REFUSAL로 끝남");
        assertThat(i.getUpdatedAt()).isEqualTo(LATER);
        assertThat(i.getVolume()).isEqualTo(IntroVolume.SHORT);
        assertThat(i.getFinalVolume()).isEqualTo(IntroVolume.SHORT);
        assertThat(i.getShortReason()).isEqualTo(ShortReason.AI_FAILED);
        assertThat(i.getAnalysisStatus()).isEqualTo(AnalysisStatus.FAILED);
        assertThat(i.getHook()).isNull();
        assertThat(i.getAnalyzedAt()).isNull();
    }

    @Test
    void 다시_분석_응답은_토큰과_비용을_더하고_본문을_바꾸며_분량과_상태는_그대로다() {
        Introduction i = intro(IntroVolume.FULL);
        i.recordResponse(1000, 200, new BigDecimal("0.10"), "{\"hook\":\"첫\"}", CREATED);
        i.failAnalysis("응답을 읽을 수 없음", CREATED);

        i.addResponse(500, 100, new BigDecimal("0.05"), "{\"hook\":\"둘\"}", LATER);

        assertThat(i.getInputTokens()).isEqualTo(1500);
        assertThat(i.getOutputTokens()).isEqualTo(300);
        assertThat(i.getCostUsd()).isEqualByComparingTo("0.15");
        assertThat(i.getAiRawOutput()).isEqualTo("{\"hook\":\"둘\"}");
        assertThat(i.getAnalyzedAt()).isEqualTo(LATER);
        assertThat(i.getUpdatedAt()).isEqualTo(LATER);
        assertThat(i.getVolume()).isEqualTo(IntroVolume.SHORT);
        assertThat(i.getAnalysisStatus()).isEqualTo(AnalysisStatus.FAILED);
        assertThat(i.getAiFailureReason()).isEqualTo("응답을 읽을 수 없음");
    }

    @Test
    void 응답이_없던_행의_다시_분석_응답은_0에서_더한다() {
        Introduction i = intro(IntroVolume.FULL);

        i.addResponse(500, 100, new BigDecimal("0.05"), "{}", LATER);

        assertThat(i.getInputTokens()).isEqualTo(500);
        assertThat(i.getOutputTokens()).isEqualTo(100);
        assertThat(i.getCostUsd()).isEqualByComparingTo("0.05");
    }
}
