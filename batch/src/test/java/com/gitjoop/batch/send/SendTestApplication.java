package com.gitjoop.batch.send;

import com.gitjoop.core.config.GitjoopProperties;
import com.gitjoop.core.view.SiteView;
import com.gitjoop.core.view.digest.DigestAssembler;
import com.gitjoop.core.view.digest.DigestLoader;
import com.gitjoop.core.view.digest.DigestService;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;

/**
 * send 패키지 DB 테스트용 설정 시작점. 엔티티·리포지토리·내용 조립(BE-006)은 core에서, 메일 서비스와 대기 도구는 가짜를 쓴다.
 */
@SpringBootApplication
@EntityScan("com.gitjoop.core")
@EnableJpaRepositories("com.gitjoop.core")
@EnableConfigurationProperties(GitjoopProperties.class)
@Import({DigestService.class, DigestLoader.class, DigestAssembler.class})
class SendTestApplication {

    static final Instant NOW = Instant.parse("2026-11-29T23:00:00Z");

    @Bean
    Clock clock() {
        return Clock.fixed(NOW, ZoneId.of("Asia/Seoul"));
    }

    @Bean
    SiteView siteView(GitjoopProperties properties) {
        GitjoopProperties.Site site = properties.site();
        return new SiteView(site.name(), properties.publicBaseUrl(), site.contact(), site.mailProcessor());
    }

    @Bean
    FakePauser pauser() {
        return new FakePauser();
    }

    @Bean
    FakeDailyMailService dailyMailService() {
        return new FakeDailyMailService();
    }
}
