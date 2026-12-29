package com.gitjoop.core.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.gitjoop.core.config.RunEnvironment;
import com.gitjoop.core.sample.AdminSamples;
import com.gitjoop.core.sample.SampleCommon;
import com.gitjoop.core.view.admin.AdminInquiryFilterView;
import com.gitjoop.core.view.admin.AdminInquiryRowView;
import com.gitjoop.core.view.admin.AdminNotice;
import com.gitjoop.core.view.admin.AdminRepoCallView;
import com.gitjoop.core.view.admin.AdminRepoListRowView;
import com.gitjoop.core.view.admin.AdminRepoView;
import com.gitjoop.core.view.admin.AdminRunRowView;
import java.util.List;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** 05-tickets.md §10.2 "가짜 데이터": 관리 화면 시나리오가 표의 조건을 지키는지. */
class AdminSampleViewsTest {

    private final AdminSamples samples = new AdminSamples("https://gitjoop.test");

    @Test
    void A1_list는_개발_list_production은_운영_empty는_로컬이고_행이_없다() {
        var list = samples.adminRuns("list");
        assertThat(list.admin().environment()).isEqualTo(RunEnvironment.DEVELOPMENT);
        assertThat(list.model().rows()).isNotEmpty().anyMatch(AdminRunRowView::running);
        assertThat(list.model().rows()).extracting(AdminRunRowView::date).isSortedAccordingTo((a, b) -> b.compareTo(a));

        var production = samples.adminRuns("list-production");
        assertThat(production.admin().environment()).isEqualTo(RunEnvironment.PRODUCTION);
        assertThat(production.admin().production()).isTrue();
        assertThat(production.model().rows()).isNotEmpty();

        var empty = samples.adminRuns("empty");
        assertThat(empty.admin().environment()).isEqualTo(RunEnvironment.LOCAL);
        assertThat(empty.model().rows()).isEmpty();
    }

    /** A2 AI 원본 출력 샘플의 detail은 새 형식 객체다 (BE-044, 02-architecture.md §6.6 ①). */
    @Test
    void A2_AI_원본_출력의_detail은_새_형식_객체다() {
        assertThat(samples.adminRun("sent").model().repos())
                .filteredOn(r -> r.aiRawOutput() != null)
                .isNotEmpty()
                .allSatisfy(r -> {
                    JsonNode detail = JsonMapper.builder()
                            .build()
                            .readTree(r.aiRawOutput())
                            .get("detail");
                    assertThat(detail.isObject()).isTrue();
                    assertThat(detail.get("overview").get("paragraphs").isArray())
                            .isTrue();
                    assertThat(detail.get("sections").isArray()).isTrue();
                    assertThat(detail.has("recentChanges")).isTrue();
                    assertThat(detail.has("notes")).isTrue();
                });
    }

    @Test
    void A2_시나리오() {
        var sent = samples.adminRun("sent");
        assertThat(sent.admin().environment()).isEqualTo(RunEnvironment.DEVELOPMENT);
        assertThat(sent.notice()).isEqualTo(AdminNotice.REANALYZED);
        assertThat(sent.model().exists()).isTrue();

        var failed = samples.adminRun("failed");
        assertThat(failed.admin().environment()).isEqualTo(RunEnvironment.PRODUCTION);
        assertThat(failed.notice()).isEqualTo(AdminNotice.REANALYZE_AI_FAILED);
        assertThat(failed.model().repos())
                .anyMatch(r -> r.volumeLabel().equals("짧은 소개"))
                .anyMatch(r -> r.shortReasonDetail() != null)
                .anyMatch(r -> r.aiRawOutput() == null)
                .anyMatch(r -> r.aiRawOutput() != null);
        assertThat(failed.model().repos())
                .filteredOn(r -> r.volumeLabel().equals("전체 소개"))
                .allSatisfy(r -> assertThat(r.shortReasonLabel()).isNull());

        var running = samples.adminRun("running");
        assertThat(running.model().summary().running()).isTrue();
        assertThat(running.model().batchRunnable()).isFalse();

        var none = samples.adminRun("none");
        assertThat(none.model().exists()).isFalse();
        assertThat(none.model().repos()).isEmpty();
        assertThat(none.model().mailUrl()).isNull();
        assertThat(none.model().summary().status()).isNull();
        assertThat(none.model().summary().statusLabel()).isEqualTo("기록 없음");
        assertThat(none.model().batchRunnable()).isTrue();
    }

    /** BE-082: 가짜 데이터에 새로 들어온 레포가 0개인 날과 구분 3가지·변화 없는 다시 돌아온 레포가 있다. */
    @Test
    void 구분_시나리오() {
        assertThat(samples.adminRuns("list").model().rows())
                .anyMatch(r -> r.newCount() == 0 && r.stayCount() > 0)
                .allSatisfy(r -> assertThat(r.newCount()).isEqualTo(r.fullCount() + r.returnCount() + r.shortCount()));
        List<AdminRepoView> repos = samples.adminRun("failed").model().repos();
        assertThat(repos).extracting(AdminRepoView::kindLabel).contains("처음 들어온 저장소", "다시 돌아온 저장소", "계속 있는 저장소");
        assertThat(repos)
                .extracting(AdminRepoView::skipLabel)
                .contains("계속 있는 저장소라 AI를 부르지 않아요", "마지막 소개일 이후 변화가 없어 AI를 부르지 않았어요");
        assertThat(repos).filteredOn(r -> r.skipLabel() != null).noneMatch(AdminRepoView::reanalyzable);
    }

    @Test
    void A2_레포_행의_주소는_날짜와_레포_이름으로_만든다() {
        AdminRepoView repo = samples.adminRun("failed").model().repos().getFirst();
        assertThat(repo.inputUrl()).isEqualTo("/admin/runs/2026-12-02/repos/acme/turbo-lint/input");
        assertThat(repo.reanalyzeUrl()).isEqualTo("/admin/runs/2026-12-02/repos/acme/turbo-lint/reanalyze");
        assertThat(repo.anchorId()).isEqualTo("acme--turbo-lint");
    }

    /** BE-107: failed 시나리오에 거절 뒤 다시 요청이 성공한 행과 둘 다 거절한 행, A7 hidden에 거절·다시 요청 호출 행이 있다 (DEC-45). */
    @Test
    void 거절과_다시_요청_시나리오() {
        List<AdminRepoView> repos = samples.adminRun("failed").model().repos();
        assertThat(repos)
                .anySatisfy(r -> {
                    assertThat(r.volumeLabel()).isEqualTo("전체 소개");
                    assertThat(r.aiModel()).isEqualTo("claude-opus-4-8");
                    assertThat(r.refusal()).startsWith("claude-opus-5-5 거절 · cyber · ");
                })
                .anySatisfy(r -> {
                    assertThat(r.shortReasonLabel()).isEqualTo("AI 실패");
                    assertThat(r.aiModel()).isEqualTo("claude-opus-4-8");
                    assertThat(r.refusal()).isNotNull();
                    assertThat(r.aiFailureReason()).contains("claude-opus-4-8: 거절(");
                })
                .anyMatch(r -> r.refusal() == null && r.aiModel() != null)
                .anyMatch(r -> r.aiModel() == null);
        assertThat(samples.adminRun("sent").model().repos())
                .allSatisfy(r -> assertThat(r.aiModel()).isEqualTo("claude-opus-5-5"));

        List<AdminRepoCallView> calls = samples.adminRepo("hidden").model().calls();
        assertThat(calls)
                .anyMatch(c -> "claude-opus-4-8 (거절 뒤 다시 요청)".equals(c.model()))
                .anyMatch(c -> c.refusal() != null && c.statusLabel().equals("실패"));
        assertThat(samples.adminSettings("production").model().llmFallbackModel())
                .isEqualTo("claude-opus-4-8");
    }

    @Test
    void A4_A5_확인_시나리오() {
        assertThat(samples.adminInput("default").model().systemPrompt()).isNotBlank();
        assertThat(samples.adminInput("none").model().systemPrompt()).isNull();
        assertThat(samples.adminInput("none").model().userPrompt()).isNull();

        assertThat(samples.adminSettings("production").admin().production()).isTrue();
        assertThat(samples.adminSettings("production").model().secrets()).hasSize(5);
        assertThat(samples.adminSettings("development").admin().environment()).isEqualTo(RunEnvironment.DEVELOPMENT);

        var confirm = samples.adminConfirm("default");
        assertThat(confirm.admin().environment()).isEqualTo(RunEnvironment.PRODUCTION);
        assertThat(confirm.model().actionUrl()).isEqualTo("/admin/batch");
    }

    @Test
    void 없는_시나리오는_예외다() {
        assertThatThrownBy(() -> samples.adminRuns("nope")).isInstanceOf(SampleCommon.UnknownScenarioException.class);
        assertThatThrownBy(() -> samples.adminRun("nope")).isInstanceOf(SampleCommon.UnknownScenarioException.class);
        assertThatThrownBy(() -> samples.adminInput("nope")).isInstanceOf(SampleCommon.UnknownScenarioException.class);
        assertThatThrownBy(() -> samples.adminSettings("nope"))
                .isInstanceOf(SampleCommon.UnknownScenarioException.class);
        assertThatThrownBy(() -> samples.adminConfirm("nope"))
                .isInstanceOf(SampleCommon.UnknownScenarioException.class);
    }

    /** BE-152: default는 기록 없는 날·비용 0인 날·놓친 날이 섞인 운영, empty는 기록이 하나도 없다 (02-architecture.md §6.5). */
    @Test
    void A8_시나리오() {
        var recorded = samples.adminOverview("default");
        assertThat(recorded.admin().environment()).isEqualTo(RunEnvironment.PRODUCTION);
        assertThat(recorded.admin().uncheckedInquiries()).isEqualTo("2");
        assertThat(recorded.model().costChart().days())
                .hasSize(30)
                .anyMatch(d -> d.tip().endsWith(" · 기록 없음"))
                .anyMatch(d -> d.tip().endsWith(" · 합계 $0.00") && d.bars().isEmpty())
                .anyMatch(d -> d.bars().size() == 2);
        assertThat(recorded.model().subscriberChart().sinceLabel()).isEqualTo("11/29부터 기록이 있어요.");
        assertThat(recorded.model().tiles())
                .anyMatch(t -> String.valueOf(t.note()).startsWith("수집 실패·놓침 2일"));
        assertThat(recorded.model().days()).hasSize(7).anyMatch(d -> d.active().equals("기록 없음"));

        var empty = samples.adminOverview("empty").model();
        assertThat(empty.costChart().sinceLabel()).isEqualTo("아직 기록이 없어요.");
        assertThat(empty.costChart().days())
                .hasSize(30)
                .allMatch(d -> d.tip().endsWith(" · 기록 없음") && d.bars().isEmpty());
        assertThat(empty.days()).allMatch(d -> d.totalCost().equals("기록 없음"));
        assertThatThrownBy(() -> samples.adminOverview("nope"))
                .isInstanceOf(SampleCommon.UnknownScenarioException.class);
    }

    /** BE-151: 문의 샘플에 확인한 것과 안 한 것, 여러 줄, HTML 글자가 있고 거르기·빈 목록이 있다 (02-architecture.md §6.5). */
    @Test
    void A9_시나리오() {
        var list = samples.adminInquiries("list");
        assertThat(list.admin().uncheckedInquiries()).isEqualTo("2");
        assertThat(list.notice()).isEqualTo(AdminNotice.INQUIRY_CHECKED);
        assertThat(list.model().rows())
                .extracting(AdminInquiryRowView::checked)
                .containsExactly(false, true, false, true);
        assertThat(list.model().rows())
                .extracting(AdminInquiryRowView::content)
                .anyMatch(c -> c.contains("\n"))
                .anyMatch(c -> c.contains("<script>"));
        assertThat(list.model().pager()).isNotNull();

        var filtered = samples.adminInquiries("filtered").model();
        assertThat(filtered.filter()).isEqualTo("unchecked");
        assertThat(filtered.filters())
                .filteredOn(AdminInquiryFilterView::current)
                .extracting(AdminInquiryFilterView::label)
                .containsExactly("확인 안 함");
        assertThat(filtered.rows()).noneMatch(AdminInquiryRowView::checked);

        var empty = samples.adminInquiries("empty");
        assertThat(empty.admin().uncheckedInquiries()).isNull();
        assertThat(empty.model().rows()).isEmpty();
        assertThat(empty.model().filters())
                .extracting(AdminInquiryFilterView::label)
                .containsExactly("전체", "확인 안 함", "오류 신고", "의견", "기타");
        assertThatThrownBy(() -> samples.adminInquiries("nope"))
                .isInstanceOf(SampleCommon.UnknownScenarioException.class);
    }

    /** BE-070: A6·A7 샘플이 04-ui-design.md §10.2·§10.3 값(설명 상태 4가지, 이미지 3가지, 못 받은 날)을 모두 보인다. */
    @Test
    void A6_A7_시나리오() {
        var list = samples.adminRepos("list");
        assertThat(list.notice()).isEqualTo(AdminNotice.REPO_INFO_STARTED);
        assertThat(list.model().rows())
                .extracting(AdminRepoListRowView::descriptionLabel)
                .anyMatch(l -> l.startsWith("있음 "))
                .anyMatch(l -> l.equals("없음"))
                .anyMatch(l -> l.startsWith("한도로 미룸 "))
                .anyMatch(l -> l.startsWith("실패 "));
        assertThat(list.model().rows())
                .extracting(AdminRepoListRowView::imageLabel)
                .contains("있음", "숨김", "없음");
        assertThat(list.model().rows()).anyMatch(r -> r.infoFailLabel() != null && r.infoDateLabel() != null);
        assertThat(list.model().rows()).anyMatch(r -> r.infoDateLabel() == null);
        assertThat(list.model().rows())
                .extracting(AdminRepoListRowView::lastIntroDate)
                .isSortedAccordingTo((a, b) -> b.compareTo(a));
        assertThat(samples.adminRepos("search").model().query()).isEqualTo("turbo");
        assertThat(samples.adminRepos("empty").model().rows()).isEmpty();

        var described = samples.adminRepo("described").model();
        assertThat(described.description()).isNotNull();
        assertThat(described.hasImage()).isTrue();
        assertThat(described.imageHidden()).isFalse();
        assertThat(described.calls()).extracting(AdminRepoCallView::statusLabel).contains("성공", "실패", "한도로 미룸");
        var hidden = samples.adminRepo("hidden").model();
        assertThat(hidden.imageHidden()).isTrue();
        assertThat(hidden.imageUrl()).isEqualTo("/admin/repos/byte/dance-ui/image");
        var none = samples.adminRepo("none").model();
        assertThat(none.description()).isNull();
        assertThat(none.hasImage()).isFalse();
        assertThat(none.imageUrl()).isNull();
        assertThat(none.versions()).isEmpty();
        assertThat(none.correction()).isNull();
        assertThat(described.correction().corrected()).isFalse();
        var corrected = samples.adminRepo("corrected").model().correction();
        assertThat(corrected.corrected()).isTrue();
        assertThat(corrected.summary()).isNotEqualTo(corrected.aiSummary());
        assertThat(corrected.statusLabel()).isEqualTo("운영자가 고친 값: 한 문장 설명(12/3)");
        assertThat(corrected.summaryError()).isNull();
        var rejected = samples.adminRepo("correction-error").model().correction();
        assertThat(rejected.summary()).hasSize(201);
        assertThat(rejected.summaryError()).isEqualTo("한 문장 설명은 200자까지 적을 수 있어요.");

        assertThatThrownBy(() -> samples.adminRepos("nope")).isInstanceOf(SampleCommon.UnknownScenarioException.class);
        assertThatThrownBy(() -> samples.adminRepo("nope")).isInstanceOf(SampleCommon.UnknownScenarioException.class);
    }
}
