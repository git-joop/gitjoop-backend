package com.gitjoop.acceptance.support;

import com.gitjoop.batch.repoinfo.FetchedDailyStat;
import com.gitjoop.batch.repoinfo.FetchedRepoInfo;
import com.gitjoop.batch.repoinfo.RepoInfoClient;
import com.gitjoop.batch.repoinfo.RepoInfoClientException;
import com.gitjoop.batch.repoinfo.RepoName;
import com.gitjoop.core.repo.RepoInfo;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.UnaryOperator;
import org.jspecify.annotations.Nullable;

/**
 * 가짜 GitHub GraphQL 레포 정보 (BE-067 {@link RepoInfoClient}, TE-017). 레포별로 응답을 정해 둔다({@link #givenRepo}).
 *
 * <ul>
 *   <li>정하지 않은 레포는 응답 자리가 {@code null}이다(GraphQL이 삭제·비공개·접근 불가 레포에 주는 값, 02 §2.7).</li>
 *   <li>하루 기록 값은 {@link #givenDailyStat}으로 정한다. 정하지 않으면 {@link #DAILY_STAT}이다.</li>
 *   <li>{@link #failBatchesWith}이면 그 레포가 하나라도 든 묶음만 실패한다.</li>
 *   <li>{@link #failAll()}이면 묶음 요청마다 {@link RepoInfoClientException}을 던진다(연결 오류·HTTP 오류와 같은 묶음 실패).</li>
 *   <li>node id는 {@code R_fake_{owner}/{name}}. 이름으로 받은 뒤에는 앱이 이 id로 다시 묻는다({@code fetchByIds}).</li>
 * </ul>
 * 부른 기록은 {@link #calls()}로 본다. 실제 {@code api.github.com}을 부르지 않는다.
 */
public class FakeRepoInfoClient implements RepoInfoClient {

    /** 레포 1개의 응답. {@code imageUrl}이 null이면 레포 이미지를 쓰지 않는 레포({@code usesCustomOpenGraphImage = false}). */
    public record Response(RepoInfo info, @Nullable String imageUrl) {

        /** 기본 응답: 별 1,000, MIT, 토픽 없음, Go, GitHub 설명 {@code Description of {이름}}, 레포 이미지 없음. */
        public static Response of(String fullName) {
            return new Response(
                    new RepoInfo(1_000, "MIT", "MIT License", List.of(), "Go", "Description of " + fullName), null);
        }

        public Response withStars(int stars) {
            return new Response(
                    new RepoInfo(
                            stars,
                            info.licenseSpdx(),
                            info.licenseName(),
                            info.topics(),
                            info.language(),
                            info.description()),
                    imageUrl);
        }

        public Response withTopics(List<String> topics) {
            return new Response(
                    new RepoInfo(
                            info.stars(),
                            info.licenseSpdx(),
                            info.licenseName(),
                            topics,
                            info.language(),
                            info.description()),
                    imageUrl);
        }

        public Response withDescription(String description) {
            return new Response(
                    new RepoInfo(
                            info.stars(),
                            info.licenseSpdx(),
                            info.licenseName(),
                            info.topics(),
                            info.language(),
                            description),
                    imageUrl);
        }

        public Response withLanguage(String language) {
            return new Response(
                    new RepoInfo(
                            info.stars(),
                            info.licenseSpdx(),
                            info.licenseName(),
                            info.topics(),
                            language,
                            info.description()),
                    imageUrl);
        }

        public Response withImage(String imageUrl) {
            return new Response(info, imageUrl);
        }
    }

    /** 부른 메서드와 그 묶음의 레포 이름(이름 묶음) 또는 node id(id 묶음). */
    public record Call(String method, List<String> keys) {}

    /** 하루 기록 값을 정하지 않은 레포의 값(포크 100, 열린 이슈 10). */
    public static final FetchedDailyStat DAILY_STAT =
            new FetchedDailyStat(100, 10, Instant.parse("2026-11-01T00:00:00Z"));

    private final Map<String, Response> responses = new ConcurrentHashMap<>();
    private final Map<String, FetchedDailyStat> dailyStats = new ConcurrentHashMap<>();
    private final Set<String> failingRepos = ConcurrentHashMap.newKeySet();
    private final List<Call> calls = new CopyOnWriteArrayList<>();
    private volatile boolean failing;

    public static String nodeIdOf(String fullName) {
        return "R_fake_" + fullName;
    }

    public void reset() {
        responses.clear();
        dailyStats.clear();
        failingRepos.clear();
        calls.clear();
        failing = false;
    }

    /** 이 레포는 기본 응답({@link Response#of})을 돌려준다. */
    public Response givenRepo(String fullName) {
        return givenRepo(fullName, Response.of(fullName));
    }

    public Response givenRepo(String fullName, Response response) {
        responses.put(fullName, response);
        return response;
    }

    /** 이 레포는 응답 자리가 {@code null}이다(삭제·비공개). */
    public void givenMissing(String fullName) {
        responses.remove(fullName);
    }

    /** 이 레포의 하루 기록 값(포크·열린 이슈·마지막 푸시). 별 수와 토픽은 {@link #givenRepo}의 응답을 따른다. */
    public void givenDailyStat(String fullName, FetchedDailyStat stat) {
        dailyStats.put(fullName, stat);
    }

    /** 이후 이 레포들 중 하나라도 든 묶음 요청은 실패한다(이름 묶음·id 묶음 모두). 다른 묶음은 그대로 답한다. */
    public void failBatchesWith(Collection<String> fullNames) {
        failingRepos.addAll(fullNames);
    }

    /** 이후 묶음 요청은 모두 실패한다. */
    public void failAll() {
        failing = true;
    }

    public List<Call> calls() {
        return List.copyOf(calls);
    }

    @Override
    public List<@Nullable FetchedRepoInfo> fetchByIds(List<String> nodeIds) {
        calls.add(new Call("fetchByIds", List.copyOf(nodeIds)));
        failIfFailing(nodeIds, FakeRepoInfoClient::nodeIdOf);
        List<@Nullable FetchedRepoInfo> out = new ArrayList<>();
        for (String nodeId : nodeIds) {
            out.add(nodeId.startsWith("R_fake_") ? fetched(nodeId.substring("R_fake_".length())) : null);
        }
        return out;
    }

    @Override
    public List<@Nullable FetchedRepoInfo> fetchByNames(List<RepoName> names) {
        List<String> fullNames =
                names.stream().map(n -> n.owner() + "/" + n.name()).toList();
        calls.add(new Call("fetchByNames", fullNames));
        failIfFailing(fullNames, UnaryOperator.identity());
        List<@Nullable FetchedRepoInfo> out = new ArrayList<>();
        for (String fullName : fullNames) {
            out.add(fetched(fullName));
        }
        return out;
    }

    private void failIfFailing(List<String> keys, UnaryOperator<String> keyOf) {
        if (failing || failingRepos.stream().map(keyOf).anyMatch(keys::contains)) {
            throw new RepoInfoClientException("가짜 GitHub GraphQL 실패 (acceptance)");
        }
    }

    private @Nullable FetchedRepoInfo fetched(String fullName) {
        Response response = responses.get(fullName);
        if (response == null) {
            return null;
        }
        return new FetchedRepoInfo(
                nodeIdOf(fullName),
                response.info(),
                response.imageUrl() != null,
                response.imageUrl(),
                dailyStats.getOrDefault(fullName, DAILY_STAT));
    }
}
