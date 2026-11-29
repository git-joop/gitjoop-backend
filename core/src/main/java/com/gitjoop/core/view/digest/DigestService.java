package com.gitjoop.core.view.digest;

import com.gitjoop.core.run.DailyRun;
import com.gitjoop.core.view.DigestView;
import jakarta.persistence.EntityManager;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 하루치 {@link DigestView} 만들기. 메일 준비(BE-013)와 웹 조회가 같은 함수를 쓴다.
 * 공개 여부는 따지지 않는다. 웹 조회는 {@code ArchiveQueryService}를 쓴다.
 */
@Service
@Transactional(readOnly = true)
public class DigestService {

    private final EntityManager em;
    private final DigestLoader loader;
    private final DigestAssembler assembler;

    public DigestService(EntityManager em, DigestLoader loader, DigestAssembler assembler) {
        this.em = em;
        this.loader = loader;
        this.assembler = assembler;
    }

    /**
     * 미리보기 여부는 그날 고정된 값(daily_run.preview)을 쓰고, 아직 없으면 false.
     *
     * <p>메일 준비(BE-013)는 {@code preview}를 먼저 고정한 뒤 이 함수를 불러 제목·미리보기 문구를 만들어야 한다
     * (02-architecture.md §2.3 단계 5). 순서가 바뀌면 미리보기 날의 {@code DigestView.preview}가 false로 나온다.
     */
    public DigestView build(DailyRun run) {
        return assembler.assemble(run.getRunDate(), Boolean.TRUE.equals(run.getPreview()), loader.load(run),
                trendingFirst(run));
    }

    /** 그날 Trending 1위 레포 이름. 수집 값이 없으면 null. */
    private String trendingFirst(DailyRun run) {
        return em.createQuery("select e.repo.fullName from TrendingEntry e where e.snapshot.run = :run"
                        + " and e.rank = 1 order by e.id", String.class)
                .setParameter("run", run)
                .setMaxResults(1)
                .getResultStream()
                .findFirst()
                .orElse(null);
    }
}
