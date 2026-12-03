package com.gitjoop.web.admin.access;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * 관리 페이지 접속 설정 (web 전용, {@code 01-backend-setup.md} §11.4, DEC-29). 키 접두어는 {@code gitjoop.admin}.
 * core의 {@code GitjoopProperties}에 넣지 않는다.
 *
 * @param port    관리 커넥터 포트. 테스트는 {@code 0}(무작위)을 쓸 수 있다.
 * @param address 관리 커넥터를 여는 주소. 컨테이너 안에서는 {@code 0.0.0.0}(Docker가 {@code 127.0.0.1:}로만 내보냄).
 */
@Validated
@ConfigurationProperties("gitjoop.admin")
public record AdminProperties(
        @Min(0) @Max(65535) @DefaultValue("9090") int port,
        @NotBlank @DefaultValue("127.0.0.1") String address) {}
