package com.gitjoop.core.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.gitjoop.core.config.RunEnvironment;
import com.gitjoop.core.sample.AdminSamples;
import com.gitjoop.core.sample.SampleCommon;
import com.gitjoop.core.view.admin.AdminNotice;
import com.gitjoop.core.view.admin.AdminRepoCallView;
import com.gitjoop.core.view.admin.AdminRepoListRowView;
import com.gitjoop.core.view.admin.AdminRepoView;
import com.gitjoop.core.view.admin.AdminRunRowView;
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

    @Test
    void A2_레포_행의_주소는_날짜와_레포_이름으로_만든다() {
        AdminRepoView repo = samples.adminRun("failed").model().repos().getFirst();
        assertThat(repo.inputUrl()).isEqualTo("/admin/runs/2026-12-02/repos/acme/turbo-lint/input");
        assertThat(repo.reanalyzeUrl()).isEqualTo("/admin/runs/2026-12-02/repos/acme/turbo-lint/reanalyze");
        assertThat(repo.anchorId()).isEqualTo("acme--turbo-lint");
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
        assertThat(described.calls()).extracting(AdminRepoCallView::status).contains("OK", "FAILED", "SKIPPED_COST");
        var hidden = samples.adminRepo("hidden").model();
        assertThat(hidden.imageHidden()).isTrue();
        assertThat(hidden.imageUrl()).isEqualTo("/admin/repos/byte/dance-ui/image");
        var none = samples.adminRepo("none").model();
        assertThat(none.description()).isNull();
        assertThat(none.hasImage()).isFalse();
        assertThat(none.imageUrl()).isNull();
        assertThat(none.versions()).isEmpty();

        assertThatThrownBy(() -> samples.adminRepos("nope")).isInstanceOf(SampleCommon.UnknownScenarioException.class);
        assertThatThrownBy(() -> samples.adminRepo("nope")).isInstanceOf(SampleCommon.UnknownScenarioException.class);
    }
}
