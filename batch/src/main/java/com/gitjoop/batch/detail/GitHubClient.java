package com.gitjoop.batch.detail;

import java.util.List;
import java.util.Optional;

/**
 * GitHub REST API (01-backend-setup.md §4.2). 구현은 BE-004(RestClient).
 * 커밋 메시지·라이선스·토픽·홈페이지는 가져오지 않는다.
 * 없는 파일(README·CHANGELOG)은 {@link Optional#empty()}이고 정상이다.
 * 그 밖의 실패는 {@link GitHubClientException}.
 */
public interface GitHubClient {

    GitHubRepoInfo fetchRepo(String owner, String name);

    Optional<String> fetchReadme(String owner, String name);

    /** 레포 루트의 CHANGELOG 파일. */
    Optional<String> fetchChangelog(String owner, String name);

    /** 최근 릴리스 (최신순). draft·pre-release 거르기는 부르는 쪽이 한다. */
    List<GitHubRelease> fetchReleases(String owner, String name);
}
