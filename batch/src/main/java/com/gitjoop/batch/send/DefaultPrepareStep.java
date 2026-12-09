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

@Service
public class DefaultPrepareStep implements PrepareStep {

    private static final Logger log = LoggerFactory.getLogger(DefaultPrepareStep.class);

    private final DailyRunRepository runs;
    private final IntroductionRepository introductions;
    private final DigestService digests;
    private final GitjoopProperties properties;
    private final EntityManager em;
    private final Clock clock;

    public DefaultPrepareStep(
            DailyRunRepository runs,
            IntroductionRepository introductions,
            DigestService digests,
            GitjoopProperties properties,
            EntityManager em,
            Clock clock) {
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
        DailyRun run = runs.findById(runId).orElseThrow(() -> new IllegalStateException("daily_run이 없다: " + runId));
        Instant now = clock.instant();

        List<Introduction> intros = introductions.findByRunOrderByRankAsc(run);
        for (Introduction intro : intros) {
            intro.fixFinalVolume(now);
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
