package com.gitjoop.acceptance.support;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.springframework.boot.test.context.SpringBootTest;

/**
 * 인수 테스트를 실제 서블릿 서버로 돌린다 (TE-034). {@link AcceptanceTest}를 상속한 클래스에 붙이고, 요청은 {@link RealServerClient}로 보낸다.
 * 일반 포트와 관리 포트 모두 무작위다. 붙인 클래스끼리는 설정이 같아 앱을 한 번만 띄운다.
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"gitjoop.schedule.enabled=false", "gitjoop.admin.port=0"})
public @interface RealServerTest {}
