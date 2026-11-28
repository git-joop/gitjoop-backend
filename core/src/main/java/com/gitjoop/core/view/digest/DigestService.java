package com.gitjoop.core.view.digest;

import com.gitjoop.core.run.DailyRun;
import com.gitjoop.core.view.DigestView;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 하루치 {@link DigestView} 만들기. 메일 준비(BE-013)와 웹 조회가 같은 함수를 쓴다.
 * 공개 여부는 따지지 않는다. 웹 조회는 {@code ArchiveQueryService}를 쓴다.
 */
@Service
@Transactional(readOnly = true)
public class DigestService {

    private final DigestLoader loader;
    private final DigestAssembler assembler;

    public DigestService(DigestLoader loader, DigestAssembler assembler) {
        this.loader = loader;
        this.assembler = assembler;
    }

    /** 미리보기 여부는 그날 고정된 값(daily_run.preview)을 쓰고, 아직 없으면 false. */
    public DigestView build(DailyRun run) {
        return assembler.assemble(run.getRunDate(), Boolean.TRUE.equals(run.getPreview()), loader.load(run));
    }
}
