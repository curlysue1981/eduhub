package com.example.eduhub.common.error;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

/** 409 응답의 code가 OpenAPI 스키마(CodedProblemDetail)에 들어 있는지 확인한다 (FR-05 작업 5b). */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class OpenApiCodedProblemTest {

  private static final String REF = "#/components/schemas/CodedProblemDetail";

  @Autowired private MockMvc mockMvc;

  @Test
  void CodedProblemDetail_스키마에_code가_있다() throws Exception {
    mockMvc
        .perform(get("/v3/api-docs"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.components.schemas.CodedProblemDetail.properties.code").exists());
  }

  @Test
  void 수료_결과_실패_스키마는_CompletionFailure이고_일반_Failure_이름은_없다() throws Exception {
    mockMvc
        .perform(get("/v3/api-docs"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.components.schemas.CompletionFailure").exists())
        .andExpect(jsonPath("$.components.schemas.Failure").doesNotExist());
  }

  @Test
  void 신청_API_409는_CodedProblemDetail이다() throws Exception {
    mockMvc
        .perform(get("/v3/api-docs"))
        .andExpect(
            jsonPath(
                    "$.paths['/api/v1/sessions/{sessionId}/enrollments'].post.responses['409']"
                        + ".content['application/problem+json'].schema['$ref']")
                .value(REF));
  }

  @Test
  void apiDocs_noToken_200() throws Exception {
    mockMvc.perform(get("/v3/api-docs")).andExpect(status().isOk());
  }

  @Test
  void bearerAuth_보안_스키마가_등록되어_있다() throws Exception {
    mockMvc
        .perform(get("/v3/api-docs"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.components.securitySchemes.bearerAuth.type").value("http"))
        .andExpect(jsonPath("$.components.securitySchemes.bearerAuth.scheme").value("bearer"))
        .andExpect(jsonPath("$.components.securitySchemes.bearerAuth.bearerFormat").value("JWT"));
  }

  @Test
  void 로그인_API는_보안_요구가_비어_있다() throws Exception {
    mockMvc
        .perform(get("/v3/api-docs"))
        .andExpect(jsonPath("$.paths['/api/v1/auth/login'].post.security").isArray())
        .andExpect(jsonPath("$.paths['/api/v1/auth/login'].post.security").isEmpty());
  }

  @Test
  void 내_신청_내역_API는_bearerAuth를_요구한다() throws Exception {
    mockMvc
        .perform(get("/v3/api-docs"))
        .andExpect(jsonPath("$.paths['/api/v1/me/enrollments'].get").exists())
        // 보안 요구는 전체 기본값(최상위 security)을 따르고, 공개 API처럼 빈 배열로 덮어쓰지 않는다 (NFR-03)
        .andExpect(jsonPath("$.security[0].bearerAuth").exists())
        .andExpect(jsonPath("$.paths['/api/v1/me/enrollments'].get.security").doesNotExist());
  }

  @Test
  void 명단_수료_API는_관리자_경로이고_bearerAuth를_요구한다() throws Exception {
    String roster = "$.paths['/api/v1/admin/sessions/{sessionId}/roster']";
    String complete = "$.paths['/api/v1/admin/sessions/{sessionId}/completions']";
    String cancel = "$.paths['/api/v1/admin/sessions/{sessionId}/completions/cancel']";
    mockMvc
        .perform(get("/v3/api-docs"))
        .andExpect(jsonPath(roster + ".get").exists())
        .andExpect(jsonPath(complete + ".post").exists())
        .andExpect(jsonPath(cancel + ".post").exists())
        // 보안 요구는 전체 기본값을 따르고 빈 배열로 덮어쓰지 않는다 (NFR-03)
        .andExpect(jsonPath("$.security[0].bearerAuth").exists())
        .andExpect(jsonPath(roster + ".get.security").doesNotExist())
        .andExpect(jsonPath(complete + ".post.security").doesNotExist())
        .andExpect(jsonPath(cancel + ".post.security").doesNotExist())
        .andExpect(
            jsonPath(
                    complete
                        + ".post.responses['409'].content['application/problem+json'].schema['$ref']")
                .value(REF));
  }

  @Test
  void 회차_수정_API_409는_CodedProblemDetail이다() throws Exception {
    mockMvc
        .perform(get("/v3/api-docs"))
        .andExpect(
            jsonPath(
                    "$.paths['/api/v1/admin/sessions/{sessionId}'].put.responses['409']"
                        + ".content['application/problem+json'].schema['$ref']")
                .value(REF));
  }
}
