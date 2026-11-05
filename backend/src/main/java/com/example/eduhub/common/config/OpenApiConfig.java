package com.example.eduhub.common.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** OpenAPI 문서의 기본 정보. 문서는 /swagger-ui.html, 스펙은 /v3/api-docs에서 볼 수 있다. */
@Configuration
public class OpenApiConfig {

  @Bean
  public OpenAPI eduhubOpenApi() {
    return new OpenAPI()
        .info(new Info().title("EduHub API").version("v1").description("사내 교육과정 조회/수강 신청 시스템"));
  }
}
