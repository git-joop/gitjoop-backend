package com.gitjoop.batch.collect;

import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;

/** collect 패키지 DB 테스트용 설정 시작점. core의 엔티티·리포지토리만 읽고 batch 빈은 테스트가 직접 넣는다. */
@SpringBootConfiguration
@EnableAutoConfiguration
@EntityScan("com.gitjoop.core")
@EnableJpaRepositories("com.gitjoop.core")
class CollectTestApplication {
}
