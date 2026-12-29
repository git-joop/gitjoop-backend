package com.gitjoop.core.testsupport;

import com.gitjoop.core.intro.AnalysisStatus;
import com.gitjoop.core.intro.DetailDoc;
import com.gitjoop.core.intro.DetailDocJson;
import com.gitjoop.core.intro.IntroVolume;
import com.gitjoop.core.intro.Introduction;
import com.gitjoop.core.intro.ShortReason;
import com.gitjoop.core.repo.Repo;
import com.gitjoop.core.run.DailyRun;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;

/**
 * 테스트 준비용 소개 행({@link Introduction}) 빌더 (BE-086, design/06-code-rules.md B-17).
 *
 * <p>엔티티에는 운영 코드가 부르는 변경 메서드만 있다. 이 빌더는 리플렉션을 쓰지 않고 두 가지로 행을 만든다.
 *
 * <ul>
 *   <li>공개 생성자와 운영 변경 메서드: {@link #previousRank}·{@link #newReleaseTag}와
 *       {@link #with}({@code recordEntry}·{@code downgradeToShort}·{@code fixFinalVolume} 등).
 *   <li>운영 메서드로 만들 수 없는 칸 값(분석 글만 일부 채운 행 등): 저장한 뒤
 *       JPQL 갱신으로 DB에 쓰고 엔티티를 다시 읽는다({@link #save}).
 * </ul>
 *
 * <p>칸 값을 쓰는 {@link #save}는 트랜잭션 안에서 부른다({@code @DataJpaTest}의 테스트 메서드,
 * {@code TransactionTemplate} 등). 칸 값 없이 운영 메서드만 쓰면 {@link #build}로 저장하지 않은 엔티티를 받을 수 있다.
 */
public final class IntroductionBuilder {

    private final @Nullable Introduction saved;
    private final @Nullable DailyRun run;
    private final @Nullable Repo repo;
    private final int rank;
    private final @Nullable IntroVolume plannedVolume;
    private final @Nullable Instant now;
    private final List<Consumer<Introduction>> operations = new ArrayList<>();
    private final Map<String, @Nullable Object> columns = new LinkedHashMap<>();

    private IntroductionBuilder(
            @Nullable Introduction saved,
            @Nullable DailyRun run,
            @Nullable Repo repo,
            int rank,
            @Nullable IntroVolume plannedVolume,
            @Nullable Instant now) {
        this.saved = saved;
        this.run = run;
        this.repo = repo;
        this.rank = rank;
        this.plannedVolume = plannedVolume;
        this.now = now;
    }

    /** {@code new Introduction(run, repo, rank, plannedVolume, now)}로 시작하는 새 행. */
    public static IntroductionBuilder introduction(
            DailyRun run, Repo repo, int rank, IntroVolume plannedVolume, Instant now) {
        return new IntroductionBuilder(
                null,
                Objects.requireNonNull(run, "run"),
                Objects.requireNonNull(repo, "repo"),
                rank,
                Objects.requireNonNull(plannedVolume, "plannedVolume"),
                Objects.requireNonNull(now, "now"));
    }

    /** 이미 저장된(영속 상태의) 행의 칸을 바꾼다. {@link #save}로 반영한다. */
    public static IntroductionBuilder saved(Introduction introduction) {
        Objects.requireNonNull(introduction, "introduction");
        if (introduction.getId() == null) {
            throw new IllegalArgumentException("저장된 소개 행만 받습니다: id가 없습니다");
        }
        return new IntroductionBuilder(introduction, null, null, 0, null, null);
    }

    /** 운영 변경 메서드를 부른다(예: {@code i -> i.downgradeToShort(…)}). 적은 순서대로 부른다. */
    public IntroductionBuilder with(Consumer<Introduction> operation) {
        operations.add(Objects.requireNonNull(operation, "operation"));
        return this;
    }

    public IntroductionBuilder previousRank(@Nullable Integer previousRank) {
        return with(i -> i.setPreviousRank(previousRank));
    }

    public IntroductionBuilder newReleaseTag(@Nullable String newReleaseTag) {
        return with(i -> i.setNewReleaseTag(newReleaseTag));
    }

    public IntroductionBuilder volume(IntroVolume volume) {
        return column("volume", Objects.requireNonNull(volume, "volume"));
    }

    public IntroductionBuilder finalVolume(@Nullable IntroVolume finalVolume) {
        return column("finalVolume", finalVolume);
    }

    public IntroductionBuilder shortReason(@Nullable ShortReason shortReason) {
        return column("shortReason", shortReason);
    }

    public IntroductionBuilder analysisStatus(AnalysisStatus analysisStatus) {
        return column("analysisStatus", Objects.requireNonNull(analysisStatus, "analysisStatus"));
    }

    public IntroductionBuilder hook(@Nullable String hook) {
        return column("hook", hook);
    }

    public IntroductionBuilder oneLiner(@Nullable String oneLiner) {
        return column("oneLiner", oneLiner);
    }

    public IntroductionBuilder easyExplanation(@Nullable String easyExplanation) {
        return column("easyExplanation", easyExplanation);
    }

    public IntroductionBuilder reason(@Nullable String reason) {
        return column("reason", reason);
    }

    public IntroductionBuilder evidenceIds(@Nullable String evidenceIds) {
        return column("evidenceIds", evidenceIds);
    }

    public IntroductionBuilder detailDoc(@Nullable String detailDoc) {
        return column("detailDoc", detailDoc);
    }

    /** 문단 하나짜리 자세한 분석({@code detail_doc}). 화면에는 {@code text}가 한 문단으로 보인다. */
    public IntroductionBuilder detailParagraph(String text) {
        return detailDoc(DetailDocJson.write(new DetailDoc(
                DetailDoc.BLOCKS,
                List.of(new DetailDoc.Section("어떤 프로젝트인가요", List.of(new DetailDoc.Paragraph(text)))))));
    }

    public IntroductionBuilder costUsd(@Nullable BigDecimal costUsd) {
        return column("costUsd", costUsd);
    }

    public IntroductionBuilder analyzedAt(@Nullable Instant analyzedAt) {
        return column("analyzedAt", analyzedAt);
    }

    /**
     * 생성자와 운영 메서드로만 만든, 저장하지 않은 엔티티. 칸 값({@link #hook} 등)을 정했으면 쓸 수 없다({@link #save}를 쓴다).
     */
    public Introduction build() {
        if (!columns.isEmpty()) {
            throw new IllegalStateException("칸 값 " + columns.keySet() + "은 DB에 써야 합니다: save(EntityManager)를 쓰세요");
        }
        return apply(newIntroduction());
    }

    /**
     * 행을 저장하고(새 행이면 {@code persist}) 칸 값을 DB에 쓴 뒤, 엔티티를 DB 값으로 다시 읽어 돌려준다. 트랜잭션 안에서 부른다.
     */
    public Introduction save(EntityManager em) {
        Objects.requireNonNull(em, "em");
        Introduction intro = apply(saved != null ? saved : newIntroduction());
        if (intro.getId() == null) {
            em.persist(intro);
        }
        if (!columns.isEmpty()) {
            em.flush();
            String assignments = columns.keySet().stream()
                    .map(name -> "i." + name + " = :" + name)
                    .collect(Collectors.joining(", "));
            Query update = em.createQuery("update Introduction i set " + assignments + " where i.id = :id");
            columns.forEach(update::setParameter);
            update.setParameter("id", intro.getId());
            update.executeUpdate();
            em.refresh(intro);
        }
        return intro;
    }

    private Introduction newIntroduction() {
        return new Introduction(
                Objects.requireNonNull(run),
                Objects.requireNonNull(repo),
                rank,
                Objects.requireNonNull(plannedVolume),
                Objects.requireNonNull(now));
    }

    private Introduction apply(Introduction intro) {
        operations.forEach(operation -> operation.accept(intro));
        return intro;
    }

    private IntroductionBuilder column(String attribute, @Nullable Object value) {
        columns.put(attribute, value);
        return this;
    }
}
