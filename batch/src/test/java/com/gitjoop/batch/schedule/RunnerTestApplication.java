package com.gitjoop.batch.schedule;

import com.gitjoop.core.config.GitjoopProperties;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;

/**
 * {@link DailyBatchRunner} DB 테스트용 설정. 상태 전이는 실제 DB로, 단계와 운영자 알림은 가짜({@link FakeSteps})로 한다.
 * 패키지를 훑지 않고 필요한 클래스만 넣는다(스케줄 설정·관리용 명령은 넣지 않음).
 */
@SpringBootConfiguration
@EnableAutoConfiguration
@EntityScan("com.gitjoop.core")
@EnableJpaRepositories("com.gitjoop.core")
@EnableConfigurationProperties(GitjoopProperties.class)
@Import({DailyBatchRunner.class, DailyRunTransitions.class, FakeSteps.class})
class RunnerTestApplication {

    @Bean
    TestClock clock() {
        return new TestClock();
    }
}
