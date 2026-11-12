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
