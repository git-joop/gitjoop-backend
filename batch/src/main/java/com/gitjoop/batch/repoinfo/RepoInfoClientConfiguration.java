package com.gitjoop.batch.repoinfo;

import com.gitjoop.batch.detail.GitHubClientConfiguration;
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
        String token =
                GitHubClientConfiguration.requireToken(properties.secrets().githubToken());
        return new GraphQlRepoInfoClient(
                builder.requestFactory(GitHubClientConfiguration.requestFactory()),
                GitHubClientConfiguration.BASE_URL,
                token);
    }
}
