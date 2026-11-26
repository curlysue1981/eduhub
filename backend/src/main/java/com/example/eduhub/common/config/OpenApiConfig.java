package com.example.eduhub.common.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** OpenAPI 문서의 기본 정보. 문서는 /swagger-ui.html, 스펙은 /v3/api-docs에서 볼 수 있다. */
@Configuration
public class OpenApiConfig {

  /** 보안 스키마 이름. 전체 API 기본값이며 공개 API는 {@code @SecurityRequirements()}로 비운다 (NFR-03). */
  public static final String BEARER_AUTH = "bearerAuth";

  @Bean
  public OpenAPI eduhubOpenApi() {
    return new OpenAPI()
        .info(new Info().title("EduHub API").version("v1").description("사내 교육과정 조회/수강 신청 시스템"))
        .components(
            new Components()
                .addSecuritySchemes(
                    BEARER_AUTH,
                    new SecurityScheme()
                        .type(SecurityScheme.Type.HTTP)
                        .scheme("bearer")
                        .bearerFormat("JWT")))
        .addSecurityItem(new SecurityRequirement().addList(BEARER_AUTH));
  }
}
