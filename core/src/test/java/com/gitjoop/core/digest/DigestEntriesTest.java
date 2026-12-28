package com.gitjoop.core.digest;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.core.intro.EntryKind;
import com.gitjoop.core.intro.IntroVolume;
import com.gitjoop.core.view.CardKind;
import com.gitjoop.core.view.DigestView;
import com.gitjoop.core.view.MoleFace;
import com.gitjoop.core.view.RepoCardView;
import com.gitjoop.core.view.SiteView;
import com.gitjoop.core.view.StayLineView;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

/**
 * BE-081 수용 기준: 메일·웹 내용을 새로 들어온 레포(FIRST·RETURNED)와 계속 있는 레포(STAYING)로 나눈다. 제목·미리보기 문구·머리말 개수 문구·빈손
 * 얼굴·표정·다시 왔어요 태그·계속 있는 레포 한 줄·다시 돌아온 카드 값 (02-architecture.md §6.3, 04-ui-design.md §8.3).
 */
class DigestEntriesTest {

    private static final LocalDate DAY = LocalDate.of(2026, 12, 7);
    private final DigestAssembler assembler =
            new DigestAssembler(new SiteView("깃줍", "https://gitjoop.test", null, "Resend, Inc."));

    private static DigestRow row(
            String name,
            int rank,
            @Nullable Integer previousRank,
            IntroVolume volume,
            EntryKind kind,
            LocalDate streakStart,
            @Nullable Integer returnCount,
            @Nullable LocalDate lastIntroDate,
            @Nullable String releaseTag,
            @Nullable String hook,
            @Nullable String reason) {
        boolean introduced = volume == IntroVolume.FULL || volume == IntroVolume.RETURN;
        return new DigestRow(
                1L,
                "o",
                name,
                rank,
                previousRank,
                volume,
                kind,
                streakStart,
                returnCount,
                lastIntroDate,
                releaseTag,
                hook,
                introduced ? name + " 이름" : null,
                introduced ? name + " 한 줄" : null,
                volume == IntroVolume.FULL ? "쉽게" : null,
                reason,
                reason == null ? null : "v1 릴리스",
                volume == IntroVolume.FULL ? "자세히" : null,
                null,
                "Java",
                10,
                100,
                null);
    }

    private static DigestRow first(String name, int rank, IntroVolume volume) {
        return row(name, rank, null, volume, EntryKind.FIRST, DAY, null, null, null, name + " hook", "이유");
    }

    private static DigestRow returned(String name, int rank, IntroVolume volume, @Nullable String reason) {
        return row(
                name,
                rank,
                null,
                volume,
                EntryKind.RETURNED,
                DAY,
                2,
                LocalDate.of(2026, 12, 1),
                null,
                volume == IntroVolume.SHORT ? null : name + " hook",
                reason);
    }

    private static DigestRow stay(String name, int rank, @Nullable Integer previousRank) {
        return row(
                name,
                rank,
                previousRank,
                IntroVolume.LINE,
                EntryKind.STAYING,
                LocalDate.of(2026, 12, 3),
                null,
                null,
                null,
                null,
                null);
    }

    /** 1위 FIRST, 3위 RETURNED, 6위 FIRST, 나머지 7개 STAYING. 순서를 섞어 넘긴다. */
    private static List<DigestRow> threeNewSevenStay() {
        List<DigestRow> rows = new ArrayList<>();
        rows.add(first("a", 1, IntroVolume.FULL));
        rows.add(returned("c", 3, IntroVolume.RETURN, "돌아온 이유"));
        rows.add(first("f", 6, IntroVolume.FULL));
        for (int rank : new int[] {2, 4, 5, 7, 8, 9, 10}) {
            rows.add(stay("s" + rank, rank, rank));
        }
        Collections.reverse(rows);
        return rows;
    }

    @Test
    void 새로_들어온_레포_3개_계속_있는_레포_7개인_날() {
        DigestView d = assembler.assemble(DAY, false, threeNewSevenStay(), "o/a");

        assertThat(d.newRepos()).extracting(RepoCardView::rank).containsExactly(1, 3, 6);
        assertThat(d.stayRepos()).extracting(StayLineView::rank).containsExactly(2, 4, 5, 7, 8, 9, 10);
        assertThat(d.newCount()).isEqualTo(3);
        assertThat(d.subject()).isEqualTo("[깃줍] 12/7 오늘 주운 저장소 3개");
        assertThat(d.countLabel()).isEqualTo("오늘 주운 저장소 3개");
        assertThat(d.preheader()).isEqualTo("a hook");
        assertThat(d.emptyHandedFace()).isNull();
        assertThat(d.hasNew()).isTrue();
        assertThat(d.hasStay()).isTrue();
        assertThat(d.empty()).isFalse();
    }

    @Test
    void 새로_들어온_레포_중_최고_순위가_짧은_소개면_오늘의_새_레포_문구() {
        List<DigestRow> rows =
                List.of(stay("s1", 1, 1), first("b", 2, IntroVolume.SHORT), first("c", 3, IntroVolume.FULL));

        assertThat(assembler.assemble(DAY, false, rows, "o/s1").preheader()).isEqualTo("오늘의 새 저장소: o/b");
    }

    @Test
    void 다시_돌아온_소개의_hook도_미리보기_문구가_된다_hook이_없으면_이름() {
        assertThat(assembler
                        .assemble(DAY, false, List.of(returned("r", 2, IntroVolume.RETURN, "이유")), null)
                        .preheader())
                .isEqualTo("r hook");
        DigestRow noHook = row(
                "q",
                2,
                null,
                IntroVolume.RETURN,
                EntryKind.RETURNED,
                DAY,
                2,
                LocalDate.of(2026, 12, 1),
                null,
                null,
                null);
        assertThat(assembler.assemble(DAY, false, List.of(noHook), null).preheader())
                .isEqualTo("오늘의 새 저장소: o/q");
    }

    @Test
    void 새로_들어온_레포가_0개인_날() {
        List<DigestRow> rows = new ArrayList<>();
        for (int rank = 1; rank <= 10; rank++) {
            rows.add(stay("s" + rank, rank, rank));
        }

        DigestView d = assembler.assemble(DAY, false, rows, "o/s1");

        assertThat(d.subject()).isEqualTo("[깃줍] 12/7 오늘은 새 저장소가 없어요");
        assertThat(d.preheader()).isEqualTo("오늘 탑10은 모두 계속 있던 저장소예요");
        assertThat(d.countLabel()).isEqualTo("오늘은 새 저장소가 없어요");
        assertThat(d.newCount()).isZero();
        assertThat(d.emptyHandedFace()).isEqualTo(MoleFace.EMPTY_HANDED);
        assertThat(d.empty()).isFalse();
        assertThat(d.hasNew()).isFalse();
        assertThat(d.stayRepos()).hasSize(10);
    }

    @Test
    void 소개_행이_없는_날은_비었고_빈손_얼굴도_없다() {
        DigestView d = assembler.assemble(DAY, false, List.of(), null);

        assertThat(d.empty()).isTrue();
        assertThat(d.hasNew()).isFalse();
        assertThat(d.hasStay()).isFalse();
        assertThat(d.emptyHandedFace()).isNull();
    }

    @Test
    void 카드_표정은_1위만_CHEERING이고_나머지는_null이며_최종_분량을_보지_않는다() {
        DigestView d = assembler.assemble(
                DAY,
                false,
                List.of(
                        returned("lead", 1, IntroVolume.SHORT, null),
                        first("first-short", 2, IntroVolume.SHORT),
                        returned("back-short", 3, IntroVolume.SHORT, null),
                        first("first-full", 4, IntroVolume.FULL),
                        returned("back-return", 5, IntroVolume.RETURN, "이유"),
                        returned("back-full", 6, IntroVolume.FULL, "이유")),
                null);

        assertThat(d.newRepos())
                .extracting(RepoCardView::face)
                .containsExactly(MoleFace.CHEERING, null, null, null, null, null);
    }

    @Test
    void 계속_있는_레포가_1위인_날은_표정이_있는_카드가_없다() {
        DigestView d = assembler.assemble(DAY, false, List.of(stay("s1", 1, 1), first("b", 2, IntroVolume.FULL)), null);

        assertThat(d.newRepos()).extracting(RepoCardView::face).containsOnlyNulls();
    }

    @Test
    void 다시_왔어요_태그는_RETURNED_카드_모두_FIRST는_null() {
        DigestView d = assembler.assemble(
                DAY,
                false,
                List.of(
                        returned("lead-return", 1, IntroVolume.RETURN, "이유"),
                        returned("full-no-last", 2, IntroVolume.FULL, "이유"),
                        returned("back-short", 3, IntroVolume.SHORT, null),
                        first("first-full", 4, IntroVolume.FULL),
                        first("first-short", 5, IntroVolume.SHORT)),
                null);

        assertThat(d.newRepos())
                .extracting(RepoCardView::entryTag)
                .containsExactly("다시 왔어요", "다시 왔어요", "다시 왔어요", null, null);
    }

    @Test
    void 계속_있는_레포_한_줄의_값() {
        DigestRow moved = row(
                "moved",
                4,
                2,
                IntroVolume.LINE,
                EntryKind.STAYING,
                LocalDate.of(2026, 12, 3),
                null,
                null,
                "v2.0",
                null,
                null);
        DigestRow same = stay("same", 5, 5);
        DigestRow noPrevious = stay("gap", 6, null);

        DigestView d = assembler.assemble(DAY, false, List.of(moved, same, noPrevious), null);

        StayLineView line = d.stayRepos().getFirst();
        assertThat(line.dayLabel()).isEqualTo("5일째");
        assertThat(line.rankMove()).isEqualTo("2위→4위");
        assertThat(line.releaseLabel()).isEqualTo("v2.0 릴리스");
        assertThat(line.rankLabel()).isEqualTo("4위");
        assertThat(line.fullName()).isEqualTo("o/moved");
        assertThat(line.githubUrl()).isEqualTo("https://github.com/o/moved");
        assertThat(line.anchorId()).isEqualTo("o--moved");
        assertThat(line.detailUrl()).isEqualTo("https://gitjoop.test/archive/2026-12-07#o--moved");
        assertThat(d.stayRepos().get(1).rankMove()).isEqualTo("순위 그대로");
        assertThat(d.stayRepos().get(1).releaseLabel()).isNull();
        assertThat(d.stayRepos().get(2).rankMove()).isNull();
    }

    @Test
    void 다시_돌아온_카드의_값() {
        DigestView d = assembler.assemble(
                DAY,
                false,
                List.of(
                        returned("with-reason", 2, IntroVolume.RETURN, "돌아온 이유"),
                        returned("no-reason", 3, IntroVolume.RETURN, null)),
                null);

        RepoCardView withReason = d.newRepos().getFirst();
        assertThat(withReason.kind()).isEqualTo(CardKind.RETURN);
        assertThat(withReason.returned()).isTrue();
        assertThat(withReason.full()).isFalse();
        assertThat(withReason.returnNote()).isEqualTo("12/1 이후 2번째로 탑10에 돌아왔어요.");
        assertThat(withReason.hook()).isEqualTo("with-reason hook");
        assertThat(withReason.oneLiner()).isEqualTo("with-reason 한 줄");
        assertThat(withReason.reason()).isEqualTo("돌아온 이유");
        assertThat(withReason.evidenceText()).isEqualTo("v1 릴리스");
        assertThat(withReason.easyExplanation()).isNull();
        assertThat(withReason.detail()).isNull();
        assertThat(withReason.detailView()).isNull();
        assertThat(withReason.hasDetail()).isFalse();

        assertThat(d.newRepos().get(1).returnNote()).isEqualTo("12/1 이후 2번째로 탑10에 돌아왔어요. 이번에 돌아온 이유는 확인하지 못했어요.");
    }

    @Test
    void 마지막_소개일이_없어_FULL인_다시_돌아온_레포는_전체_소개_카드이고_returnNote가_없다() {
        DigestRow fullBack =
                row("full-back", 2, null, IntroVolume.FULL, EntryKind.RETURNED, DAY, 1, null, null, "hook", "이유");

        RepoCardView card = assembler
                .assemble(DAY, false, List.of(fullBack), null)
                .newRepos()
                .getFirst();

        assertThat(card.kind()).isEqualTo(CardKind.FULL);
        assertThat(card.returnNote()).isNull();
        assertThat(card.entryTag()).isEqualTo("다시 왔어요");
        assertThat(card.face()).isNull();
        assertThat(card.easyExplanation()).isEqualTo("쉽게");
    }

    /** BE-101: 글자 그대로 보여 주는 칸의 꾸밈 기호는 화면 값을 만들 때 지운다 (02-architecture.md §6.3). */
    private static DigestRow markedFull() {
        return new DigestRow(
                1L,
                "o",
                "plugins",
                1,
                null,
                IntroVolume.FULL,
                EntryKind.FIRST,
                DAY,
                null,
                null,
                null,
                "**Codex** hook `plugins`",
                "**Codex** 이름 `plugins`",
                "**Codex** 한 줄 `plugins`",
                "**Codex** 쉽게 `plugins`",
                "**Codex** 이유 `plugins`",
                "v1 릴리스",
                "자세히",
                null,
                "Java",
                10,
                100,
                null);
    }

    @Test
    void 카드의_다섯_칸과_미리보기_문구에는_꾸밈_기호가_없다() {
        DigestView d = assembler.assemble(DAY, false, List.of(markedFull()), null);

        RepoCardView card = d.newRepos().getFirst();
        assertThat(card.hook()).isEqualTo("Codex hook plugins");
        assertThat(card.label()).isEqualTo("Codex 이름 plugins");
        assertThat(card.contentsLabel()).isEqualTo("Codex 이름 plugins");
        assertThat(card.oneLiner()).isEqualTo("Codex 한 줄 plugins");
        assertThat(card.easyExplanation()).isEqualTo("Codex 쉽게 plugins");
        assertThat(card.reason()).isEqualTo("Codex 이유 plugins");
        assertThat(d.preheader()).isEqualTo("Codex hook plugins");
    }

    /** BE-103 (02 §6.3 목차 이름): label은 FULL·RETURN 카드에만 있고 SHORT는 저장된 값이 있어도 null이다. */
    @Test
    void label은_전체_소개와_다시_돌아온_소개에만_있고_짧은_소개는_레포_이름이_목차_이름이다() {
        DigestRow full = first("full", 1, IntroVolume.FULL);
        DigestRow back = returned("back", 2, IntroVolume.RETURN, "이유");
        DigestRow marked = markedFull();
        DigestRow shortRow = new DigestRow(
                1L,
                "o",
                "short",
                3,
                null,
                IntroVolume.SHORT,
                EntryKind.FIRST,
                DAY,
                null,
                null,
                null,
                null,
                marked.label(),
                null,
                null,
                null,
                null,
                null,
                null,
                "Java",
                10,
                100,
                null);

        List<RepoCardView> cards = assembler
                .assemble(DAY, false, List.of(full, back, shortRow), null)
                .newRepos();

        assertThat(cards).extracting(RepoCardView::label).containsExactly("full 이름", "back 이름", null);
        assertThat(cards).extracting(RepoCardView::contentsLabel).containsExactly("full 이름", "back 이름", "o/short");
    }

    @Test
    void hook에_꾸밈_기호만_있으면_hook은_null이고_미리보기_문구는_레포_이름이다() {
        DigestRow onlyMarks = row("a", 1, null, IntroVolume.FULL, EntryKind.FIRST, DAY, null, null, null, "****", "이유");

        DigestView d = assembler.assemble(DAY, false, List.of(onlyMarks), null);

        assertThat(d.newRepos().getFirst().hook()).isNull();
        assertThat(d.preheader()).isEqualTo("오늘의 새 저장소: o/a");
    }

    @Test
    void 돌아온_이유에_꾸밈_기호만_있으면_이유를_확인하지_못한_안내다() {
        RepoCardView card = assembler.card(returned("c", 3, IntroVolume.RETURN, "****"), DAY);

        assertThat(card.reason()).isNull();
        assertThat(card.evidenceText()).isNull();
        assertThat(card.returnNote()).endsWith(" 이번에 돌아온 이유는 확인하지 못했어요.");
    }
}
