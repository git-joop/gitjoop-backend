package com.gitjoop.web.admin.access;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties("gitjoop.admin")
public record AdminProperties(
        @Min(0) @Max(65535) @DefaultValue("9090") int port,
        @NotBlank @DefaultValue("127.0.0.1") String address) {}
