package com.gitjoop.batch.repoinfo;

import com.gitjoop.core.repo.RepoInfo;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.jspecify.annotations.Nullable;

/** 메모리 가짜 GraphQL 클라이언트. 부른 묶음을 기록하고, 정한 호출 번호는 묶음 실패, 정한 레포는 null로 답한다. */
class FakeRepoInfoClient implements RepoInfoClient {

    final List<List<String>> calls = Collections.synchronizedList(new ArrayList<>());
    final Set<Integer> failingCalls = new HashSet<>();
    final Set<String> missing = new HashSet<>();
    /** 레포 이름 → {@code openGraphImageUrl}. 여기 있는 레포만 {@code usesCustomOpenGraphImage = true}로 답한다. */
    final Map<String, String> customImages = new ConcurrentHashMap<>();
    /** 옛 형식 node id → 레포 이름. 여기 있는 id로 부르면 그 레포의 새 형식 id({@link #nodeIdOf})로 답한다. */
    final Map<String, String> legacyIds = new ConcurrentHashMap<>();

    /** 포크·이슈 수를 읽지 못한 레포. */
    final Set<String> withoutStat = new HashSet<>();

    static final FetchedDailyStat DEFAULT_STAT = new FetchedDailyStat(55, 6, Instant.parse("2026-12-10T01:02:03Z"));

    volatile FetchedDailyStat dailyStat = DEFAULT_STAT;
    volatile boolean failAll;
    volatile Runnable onCall = () -> {};
    volatile int stars = 777;

    void reset() {
        calls.clear();
        failingCalls.clear();
        missing.clear();
        customImages.clear();
        legacyIds.clear();
        withoutStat.clear();
        dailyStat = DEFAULT_STAT;
        failAll = false;
        onCall = () -> {};
        stars = 777;
    }

    static String nodeIdOf(String fullName) {
        return "R_" + fullName;
    }

    RepoInfo infoOf(String fullName) {
        return new RepoInfo(stars, "MIT", "MIT License", List.of("topic-" + fullName), "Go", "about " + fullName);
    }

    @Override
    public List<@Nullable FetchedRepoInfo> fetchByIds(List<String> nodeIds) {
        return answer(
                nodeIds.stream()
                        .map(id -> legacyIds.getOrDefault(id, id.substring(2)))
                        .toList(),
                "ids");
    }

    @Override
    public List<@Nullable FetchedRepoInfo> fetchByNames(List<RepoName> names) {
        return answer(names.stream().map(n -> n.owner() + "/" + n.name()).toList(), "names");
    }

    private List<@Nullable FetchedRepoInfo> answer(List<String> fullNames, String kind) {
        List<String> call = new ArrayList<>();
        call.add(kind);
        call.addAll(fullNames);
        calls.add(call);
        int index = calls.size();
        onCall.run();
        if (failAll || failingCalls.contains(index)) {
            throw new RepoInfoClientException("테스트: 묶음 실패 (호출 " + index + ")");
        }
        List<@Nullable FetchedRepoInfo> out = new ArrayList<>();
        for (String fullName : fullNames) {
            out.add(
                    missing.contains(fullName)
                            ? null
                            : new FetchedRepoInfo(
                                    nodeIdOf(fullName),
                                    infoOf(fullName),
                                    customImages.containsKey(fullName),
                                    customImages.get(fullName),
                                    withoutStat.contains(fullName) ? null : dailyStat));
        }
        return out;
    }
}
