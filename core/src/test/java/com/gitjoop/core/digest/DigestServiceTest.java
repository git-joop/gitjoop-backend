package com.gitjoop.core.digest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.gitjoop.core.describe.RepoDescriptionRepository;
import com.gitjoop.core.intro.IntroductionRepository;
import com.gitjoop.core.run.DailyRun;
import com.gitjoop.core.run.DailyRunStatus;
import com.gitjoop.core.trending.TrendingEntryRepository;
import com.gitjoop.core.view.SiteView;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** BE-053(C-5 ①): digest의 미리보기 여부는 그날 고정된 {@code daily_run.preview}를 쓰고, 아직 없으면 false다. */
class DigestServiceTest {

    private final TrendingEntryRepository entries = mock(TrendingEntryRepository.class);
    private final DigestLoader loader = mock(DigestLoader.class);
    private final DigestService service = new DigestService(
            entries,
            loader,
            new DigestAssembler(new SiteView("깃줍", "https://gitjoop.test", null, "Resend, Inc.")),
            mock(IntroductionRepository.class),
            mock(RepoDescriptionRepository.class));

    private DailyRun run(Boolean preview) {
        DailyRun run = new DailyRun(LocalDate.of(2026, 11, 25), DailyRunStatus.READY, Instant.EPOCH);
        run.setPreview(preview);
        when(loader.load(run)).thenReturn(List.of());
        when(entries.findFirstRankFullName(run)).thenReturn(Optional.of("octo/cat"));
        return run;
    }

    @Test
    void 고정된_미리보기_여부를_쓰고_아직_없으면_false다() {
        assertThat(service.build(run(true)).preview()).isTrue();
        assertThat(service.build(run(false)).preview()).isFalse();
        assertThat(service.build(run(null)).preview()).isFalse();
    }

    @Test
    void 미리보기_문구는_그날_Trending_1위_이름으로_만든다() {
        assertThat(service.build(run(null)).preheader()).isEqualTo("오늘의 새 저장소: octo/cat");
    }
}
