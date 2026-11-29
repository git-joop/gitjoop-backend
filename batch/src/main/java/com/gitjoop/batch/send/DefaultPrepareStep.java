package com.gitjoop.batch.send;

import com.gitjoop.core.config.GitjoopProperties;
import com.gitjoop.core.intro.Introduction;
import com.gitjoop.core.intro.IntroductionRepository;
import com.gitjoop.core.run.DailyRun;
import com.gitjoop.core.run.DailyRunRepository;
import com.gitjoop.core.view.DigestView;
import com.gitjoop.core.view.digest.DigestService;
import jakarta.persistence.EntityManager;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 5단계 메일 준비 (02-architecture.md §2.3, DEC-12, F-007, F-031). 한 트랜잭션에서:
 *
 * <ol>
 *   <li>소개 행마다 최종 분량 확정: {@code final_volume} = 그 시점의 {@code volume} ({@code FULL} 또는 {@code SHORT}).
 *       AI 실패·마감·한도·상세 수집 실패로 짧은 소개가 된 행은 앞 단계가 이미 {@code volume = SHORT}로 바꿔 두었다.</li>
 *   <li>{@code daily_run.preview}를 설정값({@code gitjoop.mail.preview-mode})으로 고정. 이미 고정돼 있으면 그대로 둔다.
 *       준비가 다시 불려도(§2.3: 준비 뒤 {@code READY} 전에 멈춘 경우) 처음 고정한 값이 그날 대상이다.</li>
 *   <li>{@link DigestService}로 제목·미리보기 문구를 만들어 {@code daily_run}에 저장(BE-006). preview를 먼저 고정해야 한다.</li>
 * </ol>
 * {@code repository.last_full_intro_date}는 갱신하지 않는다(gitjoop-docs#41). 상태 전이는 스케줄러(BE-012)가 한다.
 */
@Service
public class DefaultPrepareStep implements PrepareStep {

    private static final Logger log = LoggerFactory.getLogger(DefaultPrepareStep.class);

    private final DailyRunRepository runs;
    private final IntroductionRepository introductions;
    private final DigestService digests;
    private final GitjoopProperties properties;
    private final EntityManager em;
    private final Clock clock;

    public DefaultPrepareStep(DailyRunRepository runs, IntroductionRepository introductions, DigestService digests,
            GitjoopProperties properties, EntityManager em, Clock clock) {
        this.runs = runs;
        this.introductions = introductions;
        this.digests = digests;
        this.properties = properties;
        this.em = em;
        this.clock = clock;
    }

    @Override
    @Transactional
    public void run(long runId) {
        DailyRun run = runs.findById(runId)
                .orElseThrow(() -> new IllegalStateException("daily_run이 없다: " + runId));
        Instant now = clock.instant();

        List<Introduction> intros = introductions.findByRunOrderByRankAsc(run);
        for (Introduction intro : intros) {
            if (intro.getFinalVolume() != intro.getVolume()) {
                intro.setFinalVolume(intro.getVolume());
                intro.setUpdatedAt(now);
            }
        }

        if (run.getPreview() == null) {
            run.setPreview(properties.mail().previewMode());
        }
        em.flush();

        DigestView digest = digests.build(run);
        run.setSubject(digest.subject());
        run.setPreheader(digest.preheader());
        run.setUpdatedAt(now);
        log.info("{} 메일 준비 완료: 소개 {}개, 미리보기 {}", run.getRunDate(), intros.size(), run.getPreview());
    }
}
