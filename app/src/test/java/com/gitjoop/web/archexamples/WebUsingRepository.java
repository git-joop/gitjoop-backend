package com.gitjoop.web.archexamples;

import com.gitjoop.core.repo.RepoRepository;

/** B-4를 일부러 어긴 예시: web이 리포지토리를 직접 쓴다. */
public class WebUsingRepository {

    private final RepoRepository repos;

    public WebUsingRepository(RepoRepository repos) {
        this.repos = repos;
    }

    public long count() {
        return repos.count();
    }
}
