package com.gitjoop.batch.describe;

import com.gitjoop.core.config.GitjoopProperties;
import com.gitjoop.core.describe.DescriptionCallKind;
import com.gitjoop.core.describe.RepoDescriptionCall;
import java.util.Objects;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

final class ReadmeCheck {

    private static final Logger log = LoggerFactory.getLogger(ReadmeCheck.class);

    private final DescribeLookup lookup;
    private final RepoDescriber describer;
    private final GitjoopProperties properties;

    ReadmeCheck(DescribeLookup lookup, RepoDescriber describer, GitjoopProperties properties) {
        this.lookup = lookup;
        this.describer = describer;
        this.properties = properties;
    }

    void check(DescribeDay day, long repoId, DescribeSource source) {
        CurrentDescription state = lookup.current(repoId);
        ReadmeChangeJudge.Decision decision = ReadmeChangeJudge.decide(
                state.baseReadme(),
                source.readme(),
                state.noImpactHash(),
                properties.llm().maxInputChars());
        switch (decision.action()) {
            case UNCHANGED, ALREADY_SEEN -> log.debug("레포 {} README 변화 없음({})", repoId, decision.action());
            case REWRITE ->
                describer.describe(
                        day, repoId, source, DescriptionCallKind.REWRITE, Objects.requireNonNull(decision.diff()));
            case JUDGE -> describer.judge(day, repoId, source, state, decision);
        }
    }

    void checkLatest(DescribeDay day, long repoId) {
        lookup.latestSource(repoId, day.today()).ifPresent(source -> check(day, repoId, source));
    }

    void retry(DescribeDay day, long repoId) {
        Optional<DescribeSource> source = lookup.latestSource(repoId, day.today());
        if (source.isEmpty()) {
            return;
        }
        Optional<RepoDescriptionCall> last = lookup.lastScheduledCall(repoId);
        if (lookup.currentContent(repoId).isEmpty()) {
            describer.describe(day, repoId, source.get(), DescriptionCallKind.NEW, null);
            return;
        }
        DescriptionCallKind kind = last.map(RepoDescriptionCall::getKind).orElse(DescriptionCallKind.JUDGE);
        boolean judgedToRewrite = last.map(RepoDescriptionCall::getAffects).orElse(false);
        if (kind == DescriptionCallKind.REWRITE || judgedToRewrite) {
            String diff = ReadmeChangeJudge.diff(
                    lookup.baseReadme(repoId), source.get().readme());
            describer.describe(day, repoId, source.get(), DescriptionCallKind.REWRITE, diff);
        } else if (kind == DescriptionCallKind.JUDGE) {
            check(day, repoId, source.get());
        }
    }
}
