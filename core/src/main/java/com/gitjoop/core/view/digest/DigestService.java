package com.gitjoop.core.view.digest;

import com.gitjoop.core.run.DailyRun;
import com.gitjoop.core.trending.TrendingEntryRepository;
import com.gitjoop.core.view.DigestView;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class DigestService {

    private final TrendingEntryRepository entries;
    private final DigestLoader loader;
    private final DigestAssembler assembler;

    public DigestService(TrendingEntryRepository entries, DigestLoader loader, DigestAssembler assembler) {
        this.entries = entries;
        this.loader = loader;
        this.assembler = assembler;
    }

    @Transactional(readOnly = true)
    public DigestView build(DailyRun run) {
        return assembler.assemble(
                run.getRunDate(), Boolean.TRUE.equals(run.getPreview()), loader.load(run), trendingFirst(run));
    }

    private @Nullable String trendingFirst(DailyRun run) {
        return entries.findFirstRankFullName(run).orElse(null);
    }
}
