package com.gitjoop.core.digest;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.core.describe.DescriptionCategory;
import com.gitjoop.core.describe.DescriptionHow;
import com.gitjoop.core.describe.DescriptionKind;
import com.gitjoop.core.describe.RepoDescription;
import com.gitjoop.core.describe.RepoDescriptionContent;
import com.gitjoop.core.intro.EntryKind;
import com.gitjoop.core.intro.IntroVolume;
import com.gitjoop.core.repo.Repo;
import com.gitjoop.core.repo.RepoDetailSnapshot;
import com.gitjoop.core.run.DailyRun;
import com.gitjoop.core.run.DailyRunStatus;
import com.gitjoop.core.testsupport.IntroductionBuilder;
import com.gitjoop.core.testsupport.PostgresContainerConfiguration;
import com.gitjoop.core.view.RepoCardView;
import com.gitjoop.core.view.RepoLinkView;
import com.gitjoop.core.view.SiteView;
import com.gitjoop.core.view.StayLineView;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;

/** BE-118: 레포 상세 링크와 계속 있는 레포의 제목은 그날 기준 가장 최근 전체 소개를 따른다 (02 §6.3 "레포 상세 링크"). */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({
    PostgresContainerConfiguration.class,
    DigestRepoLinkTest.Beans.class,
    DigestLoader.class,
    DigestAssembler.class,
    DigestService.class
})
class DigestRepoLinkTest {

    private static final Instant NOW = Instant.parse("2026-12-20T00:00:00Z");
    private static final LocalDate DEC_18 = LocalDate.of(2026, 12, 18);
    private static final LocalDate DEC_19 = LocalDate.of(2026, 12, 19);
    private static final LocalDate DEC_20 = LocalDate.of(2026, 12, 20);
    private static final LocalDate DEC_28 = LocalDate.of(2026, 12, 28);
    private static final RepoLinkView PLAIN = new RepoLinkView("저장소 보기", "https://gitjoop.test/repos/o/r");

    @TestConfiguration(proxyBeanMethods = false)
    static class Beans {
        @Bean
        SiteView siteView() {
            return new SiteView("깃줍", "https://gitjoop.test", null, "Resend, Inc.");
        }
    }

    @Autowired
    EntityManager em;

    @Autowired
    DigestService digests;

    private Repo repo;

    @BeforeEach
    void setUp() {
        repo = new Repo("o", "r", DEC_18, NOW);
        em.persist(repo);
    }

    private static RepoLinkView detail(LocalDate date) {
        return new RepoLinkView("자세한 분석 보기", "https://gitjoop.test/repos/o/r?date=" + date);
    }

    private DailyRun day(LocalDate date, DailyRunStatus status, EntryKind kind, IntroVolume volume, String hook) {
        DailyRun run = new DailyRun(date, status, NOW);
        em.persist(run);
        IntroductionBuilder.introduction(run, repo, 1, volume, NOW)
                .with(i -> i.recordEntry(kind, date, null, null))
                .with(i -> i.fixFinalVolume(NOW))
                .hook(hook)
                .save(em);
        return run;
    }

    private DailyRun sent(LocalDate date, EntryKind kind, IntroVolume volume, String hook) {
        return day(date, DailyRunStatus.SENT, kind, volume, hook);
    }

    private DailyRun staying(LocalDate date) {
        return sent(date, EntryKind.STAYING, IntroVolume.LINE, null);
    }

    private void describe(String summary) {
        DailyRun run = new DailyRun(LocalDate.of(2026, 12, 1), DailyRunStatus.SENT, NOW);
        em.persist(run);
        RepoDetailSnapshot snapshot = new RepoDetailSnapshot(repo, run, true, NOW);
        em.persist(snapshot);
        em.persist(new RepoDescription(
                Objects.requireNonNull(repo.getId()),
                DescriptionKind.NEW,
                run.getRunDate(),
                new RepoDescriptionContent(
                        summary,
                        List.of("a"),
                        DescriptionCategory.AI_LLM,
                        List.of("무엇"),
                        new DescriptionHow(List.of("어떻게"), null),
                        List.of("누구"),
                        null),
                Objects.requireNonNull(snapshot.getId()),
                NOW));
    }

    private StayLineView stay(DailyRun run) {
        em.flush();
        em.clear();
        return digests.build(run).stayRepos().getFirst();
    }

    private RepoCardView card(DailyRun run) {
        em.flush();
        em.clear();
        return digests.build(run).newRepos().getFirst();
    }

    @Test
    void 계속_있는_레포는_앞선_전체_소개의_날짜와_hook을_쓰고_나중에_다시_소개돼도_그대로다() {
        describe("레포 설명");
        sent(DEC_18, EntryKind.FIRST, IntroVolume.FULL, "12/18 제목");
        DailyRun dec20 = staying(DEC_20);

        StayLineView before = stay(dec20);
        assertThat(before.repoLink()).isEqualTo(detail(DEC_18));
        assertThat(before.title()).isEqualTo("12/18 제목");

        DailyRun dec28 = sent(DEC_28, EntryKind.RETURNED, IntroVolume.FULL, "12/28 제목");
        assertThat(stay(dec20)).isEqualTo(before);
        assertThat(card(dec28).repoLink()).isEqualTo(detail(DEC_28));
    }

    @Test
    void 전체_소개가_여러_번이면_그날보다_앞선_것_중_가장_최근_것이다() {
        sent(DEC_18, EntryKind.FIRST, IntroVolume.FULL, "12/18 제목");
        sent(DEC_19, EntryKind.RETURNED, IntroVolume.FULL, "12/19 제목");

        StayLineView stay = stay(staying(DEC_20));

        assertThat(stay.repoLink()).isEqualTo(detail(DEC_19));
        assertThat(stay.title()).isEqualTo("12/19 제목");
    }

    @ParameterizedTest
    @EnumSource(
            value = DailyRunStatus.class,
            names = {"READY", "SENDING", "SENT"})
    void 그날_전체_소개한_레포는_그날이_SENT가_아니어도_그날_날짜다(DailyRunStatus status) {
        sent(DEC_18, EntryKind.FIRST, IntroVolume.FULL, "12/18 제목");

        assertThat(card(day(DEC_20, status, EntryKind.RETURNED, IntroVolume.FULL, "오늘"))
                        .repoLink())
                .isEqualTo(detail(DEC_20));
    }

    @ParameterizedTest
    @EnumSource(
            value = IntroVolume.class,
            names = {"RETURN", "SHORT"})
    void 다시_돌아온_소개와_짧은_소개로_바뀐_레포는_앞선_전체_소개의_날짜다(IntroVolume volume) {
        sent(DEC_18, EntryKind.FIRST, IntroVolume.FULL, "12/18 제목");

        assertThat(card(day(DEC_20, DailyRunStatus.READY, EntryKind.RETURNED, volume, null))
                        .repoLink())
                .isEqualTo(detail(DEC_18));
    }

    @Test
    void 전체_소개가_한_번도_없으면_레포_보기이고_날짜와_앵커가_없다() {
        assertThat(card(sent(DEC_18, EntryKind.FIRST, IntroVolume.SHORT, null)).repoLink())
                .isEqualTo(PLAIN);
        assertThat(stay(staying(DEC_19)).repoLink()).isEqualTo(PLAIN);
    }

    @Test
    void 최종_분량이_없으면_현재_분량으로_전체_소개를_가린다() {
        DailyRun run = new DailyRun(DEC_18, DailyRunStatus.SENT, NOW);
        em.persist(run);
        IntroductionBuilder.introduction(run, repo, 1, IntroVolume.FULL, NOW)
                .hook("제목")
                .save(em);

        StayLineView stay = stay(staying(DEC_20));

        assertThat(stay.repoLink()).isEqualTo(detail(DEC_18));
        assertThat(stay.title()).isEqualTo("제목");
    }

    @Test
    void 공개되지_않은_날에만_전체_소개한_계속_있는_레포는_링크가_없고_그_hook을_쓰지_않는다() {
        day(DEC_18, DailyRunStatus.SEND_MISSED, EntryKind.FIRST, IntroVolume.FULL, "못 나간 제목");
        DailyRun first = staying(DEC_19);
        DailyRun second = staying(DEC_20);

        assertThat(stay(first).repoLink()).isNull();
        assertThat(stay(first).title()).isNull();
        assertThat(stay(second).repoLink()).as("공개된 계속 있는 레포 한 줄은 소개로 세지 않음").isNull();

        describe("레포 설명");
        assertThat(stay(second).repoLink()).isNull();
        assertThat(stay(second).title()).isEqualTo("레포 설명");
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"**``**", "  "})
    void 전체_소개의_hook이_없거나_기호뿐이면_제목은_레포_설명이고_그것도_없으면_null이다(String hook) {
        sent(DEC_18, EntryKind.FIRST, IntroVolume.FULL, hook);
        DailyRun run = staying(DEC_20);

        assertThat(stay(run).title()).isNull();

        describe("**표**를 `csv`로 바꿔 줘요");
        assertThat(stay(run).title()).isEqualTo("표를 csv로 바꿔 줘요");
        assertThat(stay(run).repoLink()).isEqualTo(detail(DEC_18));
    }

    /** BE-153: 제목으로 레포 설명을 쓸 때는 운영자가 고친 값이 먼저다 (02 §4.9, §6.3). */
    @Test
    void 레포_설명을_제목으로_쓰면_고친_값이_먼저이고_hook이_있으면_hook이다() {
        describe("AI가 쓴 설명");
        DailyRun staying = staying(DEC_20);
        em.flush();
        em.createNativeQuery("insert into repo_correction (repo_id, summary, summary_date) values (?1, ?2, ?3)")
                .setParameter(1, repo.getId())
                .setParameter(2, "**운영자**가 쓴 설명")
                .setParameter(3, DEC_20)
                .executeUpdate();

        assertThat(stay(staying).title()).isEqualTo("운영자가 쓴 설명");

        sent(DEC_18, EntryKind.FIRST, IntroVolume.FULL, "12/18 제목");
        assertThat(stay(staying).title()).isEqualTo("12/18 제목");
    }

    @Test
    void 제목에서_꾸밈_기호를_지운다() {
        sent(DEC_18, EntryKind.FIRST, IntroVolume.FULL, "**빠른** `lint` 도구");

        assertThat(stay(staying(DEC_20)).title()).isEqualTo("빠른 lint 도구");
    }

    @Test
    void 다시_돌아온_소개의_hook은_제목으로_쓰지_않는다() {
        sent(DEC_18, EntryKind.FIRST, IntroVolume.FULL, "전체 소개 제목");
        sent(DEC_19, EntryKind.RETURNED, IntroVolume.RETURN, "돌아온 제목");

        StayLineView stay = stay(staying(DEC_20));

        assertThat(stay.title()).isEqualTo("전체 소개 제목");
        assertThat(stay.repoLink()).isEqualTo(detail(DEC_18));
    }

    @Test
    void 다시_돌아온_소개만_공개된_레포는_레포_설명과_레포_보기다() {
        describe("레포 설명");
        sent(DEC_19, EntryKind.RETURNED, IntroVolume.RETURN, "돌아온 제목");

        StayLineView stay = stay(staying(DEC_20));

        assertThat(stay.title()).isEqualTo("레포 설명");
        assertThat(stay.repoLink()).isEqualTo(PLAIN);
    }
}
