package com.gitjoop.core.admin;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.core.delivery.DeliveryCount;
import com.gitjoop.core.delivery.DeliveryStatus;
import com.gitjoop.core.delivery.RecipientKind;
import com.gitjoop.core.describe.DescriptionCallKind;
import com.gitjoop.core.describe.DescriptionCallStatus;
import com.gitjoop.core.describe.DescriptionKind;
import com.gitjoop.core.intro.ShortReason;
import com.gitjoop.core.run.DailyRun;
import com.gitjoop.core.run.DailyRunStatus;
import com.gitjoop.core.trending.TrendingPeriod;
import com.gitjoop.core.trending.TrendingSnapshot;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** BE-053(C-5 ①): 관리 화면 표시 문구 중 {@code AdminQueryServiceTest}가 보지 않던 경우 (05 §10.2, 04 §11.3). */
class AdminTextTest {

    private static final Instant AT = Instant.parse("2026-12-02T21:12:00Z");

    @Test
    void 수집_실패_이유가_비어_있으면_실패만_쓴다() {
        DailyRun run = new DailyRun(LocalDate.of(2026, 12, 3), DailyRunStatus.COLLECT_FAILED, AT);
        TrendingSnapshot blank = new TrendingSnapshot(run, TrendingPeriod.DAILY, false, 0, AT);
        blank.setFailureReason(" ");
        TrendingSnapshot none = new TrendingSnapshot(run, TrendingPeriod.DAILY, false, 0, AT);

        assertThat(AdminText.collectSummary(blank)).isEqualTo("실패");
        assertThat(AdminText.collectSummary(none)).isEqualTo("실패");
        assertThat(AdminText.collectSummary(null)).isEqualTo("수집 전");
    }

    @Test
    void 비용은_소수_둘째_자리에서_반올림한다() {
        assertThat(AdminText.cost(new BigDecimal("0.125"))).isEqualTo("$0.13");
        assertThat(AdminText.cost(new BigDecimal("0.135"))).isEqualTo("$0.14");
        assertThat(AdminText.cost(new BigDecimal("0.124"))).isEqualTo("$0.12");
        assertThat(AdminText.cost(null)).isNull();
        assertThat(AdminText.dayCost(null)).isEqualTo("$0.00");
    }

    @Test
    void 발송_행이_없으면_SENT인_날은_구독자_0통이고_아니면_발송_전이다() {
        assertThat(AdminText.sendSummary(List.of(), DailyRunStatus.SENT, false)).isEqualTo("구독자 0통 보냄");
        assertThat(AdminText.sendSummary(List.of(), DailyRunStatus.READY, false))
                .isEqualTo("발송 전");
        assertThat(AdminText.sendSummary(List.of(), DailyRunStatus.SENT, true)).isEqualTo("중단 · 구독자 0통 보냄");
    }

    @Test
    void 받는_사람_종류마다_보낸_수를_적고_PENDING과_SENDING은_남음이다() {
        List<DeliveryCount> counts = List.of(
                new DeliveryCount(1, RecipientKind.OPERATOR, DeliveryStatus.SENT, 1),
                new DeliveryCount(1, RecipientKind.SUBSCRIBER, DeliveryStatus.PENDING, 2),
                new DeliveryCount(1, RecipientKind.SUBSCRIBER, DeliveryStatus.SENDING, 1));

        assertThat(AdminText.sendSummary(counts, DailyRunStatus.SENDING, false))
                .isEqualTo("구독자 0통 보냄 · 남음 3 · 미리보기 1통 보냄");
    }

    @Test
    void 짧은_소개_사유가_없으면_null이다() {
        assertThat(AdminText.shortReasons(Map.of())).isNull();
        assertThat(AdminText.shortReasons(Map.of(ShortReason.AI_FAILED, 0L))).isNull();
    }

    @Test
    void 분석_시각과_알림_시각은_KST로_쓴다() {
        assertThat(AdminText.analyzedAt(AT)).isEqualTo("12/3 06:12");
        assertThat(AdminText.analyzedAt(null)).isNull();
        assertThat(AdminText.alert("ALL_SHORT", AT)).isEqualTo("ALL_SHORT 06:12");
    }

    @Test
    void 판_종류는_모든_값에_04_표의_라벨이_있다() {
        assertThat(Arrays.stream(DescriptionKind.values()).map(AdminText::kindLabel))
                .containsExactly("새로 만들기", "고쳐 쓰기", "관리자 다시 만들기");
    }

    @Test
    void 호출_종류는_모든_값에_04_표의_라벨이_있다() {
        assertThat(Arrays.stream(DescriptionCallKind.values()).map(AdminText::kindLabel))
                .containsExactly("새로 만들기", "고쳐 쓸지 판단", "고쳐 쓰기", "관리자 다시 만들기");
    }

    @Test
    void 호출_상태는_모든_값에_04_표의_라벨이_있다() {
        assertThat(Arrays.stream(DescriptionCallStatus.values()).map(AdminText::statusLabel))
                .containsExactly("성공", "실패", "한도로 미룸");
    }

    /** BE-107: 거절 문구는 {모델} 거절 · {분류 또는 "분류 없음"} · {설명}이고 설명이 없으면 뒤를 뺀다 (02 §6.5). */
    @Test
    void 거절_문구() {
        assertThat(AdminText.refusal("m", "cyber", "설명")).isEqualTo("m 거절 · cyber · 설명");
        assertThat(AdminText.refusal("m", null, "설명")).isEqualTo("m 거절 · 분류 없음 · 설명");
        assertThat(AdminText.refusal("m", " ", null)).isEqualTo("m 거절 · 분류 없음");
        assertThat(AdminText.refusal("m", "cyber", "")).isEqualTo("m 거절 · cyber");
        assertThat(AdminText.refusal(null, "cyber", "설명")).isNull();
        assertThat(AdminText.callRefusal("m", false, null, null)).isNull();
        assertThat(AdminText.callRefusal("m", true, "cyber", null)).isEqualTo("m 거절 · cyber");
    }

    @Test
    void 호출_모델은_다시_요청이면_표시를_붙인다() {
        assertThat(AdminText.callModel("m", false)).isEqualTo("m");
        assertThat(AdminText.callModel("m", true)).isEqualTo("m (거절 뒤 다시 요청)");
        assertThat(AdminText.callModel(null, true)).isNull();
    }
}
