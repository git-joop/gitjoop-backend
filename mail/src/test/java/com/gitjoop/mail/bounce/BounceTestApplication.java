package com.gitjoop.mail.bounce;

import com.gitjoop.core.config.GitjoopProperties;
import com.gitjoop.core.ops.DailyOpsStats;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;

/** bounce 패키지 DB 테스트용 설정 시작점. 엔티티·리포지토리는 core에서 읽는다. */
@SpringBootApplication
@EntityScan("com.gitjoop.core")
@EnableJpaRepositories("com.gitjoop.core")
@EnableConfigurationProperties(GitjoopProperties.class)
@Import(DailyOpsStats.class)
class BounceTestApplication {

    static final Instant NOW = Instant.parse("2026-11-30T00:00:00Z");

    @Bean
    Clock clock() {
        return Clock.fixed(NOW, ZoneId.of("Asia/Seoul"));
    }
}
