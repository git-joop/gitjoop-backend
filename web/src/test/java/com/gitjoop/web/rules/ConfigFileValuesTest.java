package com.gitjoop.web.rules;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.core.config.GitjoopProperties;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.YamlPropertiesFactoryBean;
import org.springframework.core.io.FileSystemResource;

/**
 * FE-014 C-5 ①: {@code app}의 {@code application*.yml} 주석이 말하던 설정 값을 파일을 읽어 확인한다
 * (01-backend-setup.md §3·§5.1·§8·§11.1). 운영자 주소가 한 개라는 것은 {@link GitjoopProperties.Mail} 검증으로 본다.
 */
class ConfigFileValuesTest {

    static final Path APP_RESOURCES = Path.of("../app/src/main/resources");

    static Properties yaml(String name) {
        Path file = APP_RESOURCES.resolve(name);
        assertThat(Files.isRegularFile(file)).as(name).isTrue();
        YamlPropertiesFactoryBean factory = new YamlPropertiesFactoryBean();
        factory.setResources(new FileSystemResource(file));
        Properties properties = factory.getObject();
        assertThat(properties).as(name).isNotNull();
        return properties;
    }

    @Test
    void 기본은_Docker_Compose를_끄고_local만_켠다() {
        assertThat(yaml("application.yml").getProperty("spring.docker.compose.enabled"))
                .isEqualTo("false");
        assertThat(yaml("application-local.yml").getProperty("spring.docker.compose.enabled"))
                .isEqualTo("true");
        assertThat(yaml("application-dev.yml").getProperty("spring.docker.compose.enabled"))
                .isNull();
    }

    @Test
    void local은_스케줄러와_분석_마감을_끈다() {
        Properties local = yaml("application-local.yml");
        assertThat(local.getProperty("gitjoop.schedule.enabled")).isEqualTo("false");
        assertThat(local.getProperty("gitjoop.analyze.deadline-enabled")).isEqualTo("false");
    }

    @Test
    void 운영자_주소는_한_개만_받는다() {
        Validator validator = Validation.buildDefaultValidatorFactory().getValidator();
        assertThat(validator.validate(new GitjoopProperties.Mail(true, "op@gitjoop.test", "hello@gitjoop.test")))
                .isEmpty();
        assertThat(validator.validate(
                        new GitjoopProperties.Mail(true, "op@gitjoop.test, two@gitjoop.test", "hello@gitjoop.test")))
                .isNotEmpty();
        assertThat(validator.validate(
                        new GitjoopProperties.Mail(true, "op@gitjoop.test;two@gitjoop.test", "hello@gitjoop.test")))
                .isNotEmpty();
    }
}
