package com.example.eduhub.enrollment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.eduhub.common.error.ConflictException;
import com.example.eduhub.course.SessionNotFoundException;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/** 수강 신청 API(FR-04)의 헤더 바인딩, 응답 JSON, 오류 응답(ProblemDetail)을 확인한다. 서비스는 목으로 대신한다. */
@WebMvcTest(EnrollmentController.class)
@ActiveProfiles("test")
class EnrollmentControllerTest {

  private static final MediaType PROBLEM_JSON = MediaType.APPLICATION_PROBLEM_JSON;
  private static final String URL = "/api/v1/sessions/{sessionId}/enrollments";

  @Autowired private MockMvc mockMvc;
  @MockitoBean private EnrollmentService enrollmentService;

  @Test
  void applyEnrollment_returns201WithBody() throws Exception {
    given(enrollmentService.apply(5L, 77L))
        .willReturn(
            new EnrollmentResponse(
                10L, 5L, 77L, EnrollmentStatus.CONFIRMED, LocalDateTime.of(2026, 11, 12, 9, 0)));

    mockMvc
        .perform(post(URL, 5L).header("X-Employee-Id", "77"))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.id").value(10))
        .andExpect(jsonPath("$.status").value("CONFIRMED"))
        .andExpect(jsonPath("$.appliedAt").value("2026-11-12T09:00:00"));

    ArgumentCaptor<Long> sessionId = ArgumentCaptor.forClass(Long.class);
    ArgumentCaptor<Long> employeeId = ArgumentCaptor.forClass(Long.class);
    verify(enrollmentService).apply(sessionId.capture(), employeeId.capture());
    assertThat(sessionId.getValue()).isEqualTo(5L);
    assertThat(employeeId.getValue()).isEqualTo(77L);
  }

  @Test
  void applyEnrollment_withoutEmployeeHeader_returns400ProblemDetail() throws Exception {
    mockMvc
        .perform(post(URL, 5L))
        .andExpect(status().isBadRequest())
        .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
        .andExpect(jsonPath("$.status").value(400));
  }

  @Test
  void applyEnrollment_nonNumericEmployeeHeader_returns400() throws Exception {
    mockMvc
        .perform(post(URL, 5L).header("X-Employee-Id", "abc"))
        .andExpect(status().isBadRequest())
        .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON));
  }

  @ParameterizedTest
  @ValueSource(strings = {"0", "-1"})
  void applyEnrollment_nonPositiveEmployeeHeader_returns400ProblemDetailWithoutServiceCall(
      String value) throws Exception {
    mockMvc
        .perform(post(URL, 5L).header("X-Employee-Id", value))
        .andExpect(status().isBadRequest())
        .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
        .andExpect(jsonPath("$.status").value(400));

    verifyNoInteractions(enrollmentService);
  }

  @Test
  void applyEnrollment_sessionNotFound_returns404ProblemDetail() throws Exception {
    given(enrollmentService.apply(any(), any())).willThrow(new SessionNotFoundException(999L));

    mockMvc
        .perform(post(URL, 999L).header("X-Employee-Id", "77"))
        .andExpect(status().isNotFound())
        .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
        .andExpect(jsonPath("$.status").value(404));
  }

  @Test
  void applyEnrollment_sessionFull_returns409WithCode() throws Exception {
    given(enrollmentService.apply(any(), any())).willThrow(EnrollmentErrorCode.sessionFull(5L));

    mockMvc
        .perform(post(URL, 5L).header("X-Employee-Id", "77"))
        .andExpect(status().isConflict())
        .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
        .andExpect(jsonPath("$.code").value("SESSION_FULL"));
  }

  @Test
  void conflictWithoutCode_hasNoCodeProperty() throws Exception {
    given(enrollmentService.apply(any(), any())).willThrow(new ConflictException("x"));

    mockMvc
        .perform(post(URL, 5L).header("X-Employee-Id", "77"))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").doesNotExist());
  }
}
