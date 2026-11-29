package com.gitjoop.web;

import com.gitjoop.core.config.CoreConfiguration;
import com.gitjoop.core.subscription.SubscriptionService;
import com.gitjoop.core.theme.ThemeConfiguration;
import com.gitjoop.core.view.archive.ArchiveQueryService;
import com.gitjoop.mail.render.MailTemplateRenderer;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/**
 * web 화면 테스트 기본 설정: MVC 슬라이스 + 공통 모델 속성에 필요한 core 빈 + 필수 설정값.
 * {@code @WebMvcTest}는 모든 컨트롤러를 띄우므로, 컨트롤러가 쓰는 core 서비스는 목 빈으로 둔다 (gitjoop-docs#59).
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@WebMvcTest
@MockitoBean(types = SubscriptionService.class)
@MockitoBean(types = ArchiveQueryService.class)
@Import({CoreConfiguration.class, ThemeConfiguration.class, MailTemplateRenderer.class})
@TestPropertySource(properties = {
        "gitjoop.public-base-url=https://gitjoop.test",
        "gitjoop.mail.operator-address=operator@gitjoop.test",
        "gitjoop.mail.from-address=hello@gitjoop.test"})
public @interface WebSliceTest {
}
