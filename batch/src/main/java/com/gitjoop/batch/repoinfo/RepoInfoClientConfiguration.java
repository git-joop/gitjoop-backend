package com.gitjoop.batch.repoinfo;

import com.gitjoop.batch.support.GitHubApi;
import com.gitjoop.core.config.GitjoopProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.web.client.RestClient;

@Configuration(proxyBeanMethods = false)
@Profile("!local")
public class RepoInfoClientConfiguration {

    @Bean
    public RepoInfoClient repoInfoClient(GitjoopProperties properties, RestClient.Builder builder) {
        String token = GitHubApi.requireToken(properties.secrets().githubToken());
        return new GraphQlRepoInfoClient(builder.requestFactory(GitHubApi.requestFactory()), GitHubApi.BASE_URL, token);
    }
}
