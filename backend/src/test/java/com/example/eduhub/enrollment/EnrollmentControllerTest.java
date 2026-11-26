package com.example.eduhub.enrollment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.eduhub.common.error.ConflictException;
import com.example.eduhub.course.SessionNotFoundException;
import com.example.eduhub.course.SessionStatus;
import com.example.eduhub.support.TestAuth;
import com.example.eduhub.support.WebMvcSecurityTestConfig;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/** 수강 신청 API(FR-04)의 토큰 사용자, 응답 JSON, 오류 응답(ProblemDetail)을 확인한다. 서비스는 목으로 대신한다. */
@Import(WebMvcSecurityTestConfig.class)
@WebMvcTest(EnrollmentController.class)
@ActiveProfiles("test")
class EnrollmentControllerTest {

  private static final MediaType PROBLEM_JSON = MediaType.APPLICATION_PROBLEM_JSON;
  private static final String URL = "/api/v1/sessions/{sessionId}/enrollments";
  private static final String GET_URL = "/api/v1/enrollments/{enrollmentId}";
  private static final String MY_URL = "/api/v1/me/enrollments";
  private static final String CANCEL_URL = "/api/v1/enrollments/{enrollmentId}/cancel";

  @Autowired private MockMvc mockMvc;
  @MockitoBean private EnrollmentService enrollmentService;
  @MockitoBean private MyEnrollmentQueryService myEnrollmentQueryService;

  @Test
  void applyEnrollment_returns201WithBody() throws Exception {
    given(enrollmentService.apply(5L, 77L))
        .willReturn(
            new EnrollmentResponse(
                10L,
                5L,
                77L,
                EnrollmentStatus.CONFIRMED,
                LocalDateTime.of(2026, 11, 12, 9, 0),
                null));

    mockMvc
        .perform(post(URL, 5L).with(TestAuth.employee(77L)))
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
  void apply_noToken_401() throws Exception {
    mockMvc
        .perform(post(URL, 5L))
        .andExpect(status().isUnauthorized())
        .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON));

    verifyNoInteractions(enrollmentService);
  }

  @Test
  void getEnrollment_noToken_401() throws Exception {
    mockMvc
        .perform(get(GET_URL, 10L))
        .andExpect(status().isUnauthorized())
        .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON));

    verifyNoInteractions(enrollmentService);
  }

  @Test
  void cancel_noToken_401() throws Exception {
    mockMvc
        .perform(post(CANCEL_URL, 10L))
        .andExpect(status().isUnauthorized())
        .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON));

    verifyNoInteractions(enrollmentService);
  }

  @Test
  void apply_passesTokenSubjectAsEmployeeId() throws Exception {
    given(enrollmentService.apply(5L, 77L))
        .willReturn(
            new EnrollmentResponse(
                10L,
                5L,
                77L,
                EnrollmentStatus.CONFIRMED,
                LocalDateTime.of(2026, 11, 12, 9, 0),
                null));

    mockMvc.perform(post(URL, 5L).with(TestAuth.employee(77L))).andExpect(status().isCreated());

    verify(enrollmentService).apply(5L, 77L);
  }

  @Test
  void applyEnrollment_sessionNotFound_returns404ProblemDetail() throws Exception {
    given(enrollmentService.apply(any(), any())).willThrow(new SessionNotFoundException(999L));

    mockMvc
        .perform(post(URL, 999L).with(TestAuth.employee(77L)))
        .andExpect(status().isNotFound())
        .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
        .andExpect(jsonPath("$.status").value(404));
  }

  @Test
  void applyEnrollment_waitlistFull_returns409WithCode() throws Exception {
    given(enrollmentService.apply(any(), any())).willThrow(EnrollmentErrorCode.waitlistFull(5L));

    mockMvc
        .perform(post(URL, 5L).with(TestAuth.employee(77L)))
        .andExpect(status().isConflict())
        .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
        .andExpect(jsonPath("$.code").value("WAITLIST_FULL"));
  }

  @Test
  void applyEnrollment_waiting_returns201WithWaitingNumber() throws Exception {
    given(enrollmentService.apply(5L, 77L))
        .willReturn(
            new EnrollmentResponse(
                11L, 5L, 77L, EnrollmentStatus.WAITING, LocalDateTime.of(2026, 11, 12, 9, 0), 1));

    mockMvc
        .perform(post(URL, 5L).with(TestAuth.employee(77L)))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.status").value("WAITING"))
        .andExpect(jsonPath("$.waitingNumber").value(1));
  }

  @Test
  void applyEnrollment_confirmed_waitingNumberIsNull() throws Exception {
    given(enrollmentService.apply(5L, 77L))
        .willReturn(
            new EnrollmentResponse(
                10L,
                5L,
                77L,
                EnrollmentStatus.CONFIRMED,
                LocalDateTime.of(2026, 11, 12, 9, 0),
                null));

    mockMvc
        .perform(post(URL, 5L).with(TestAuth.employee(77L)))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.waitingNumber").value(org.hamcrest.Matchers.nullValue()));
  }

  @Test
  void getEnrollment_returns200() throws Exception {
    given(enrollmentService.get(10L, 77L))
        .willReturn(
            new EnrollmentResponse(
                10L, 5L, 77L, EnrollmentStatus.WAITING, LocalDateTime.of(2026, 11, 12, 9, 0), 2));

    mockMvc
        .perform(get(GET_URL, 10L).with(TestAuth.employee(77L)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.id").value(10))
        .andExpect(jsonPath("$.status").value("WAITING"))
        .andExpect(jsonPath("$.waitingNumber").value(2));

    ArgumentCaptor<Long> enrollmentId = ArgumentCaptor.forClass(Long.class);
    ArgumentCaptor<Long> employeeId = ArgumentCaptor.forClass(Long.class);
    verify(enrollmentService).get(enrollmentId.capture(), employeeId.capture());
    assertThat(enrollmentId.getValue()).isEqualTo(10L);
    assertThat(employeeId.getValue()).isEqualTo(77L);
  }

  @Test
  void getEnrollment_notFound_returns404ProblemDetail() throws Exception {
    given(enrollmentService.get(any(), any())).willThrow(new EnrollmentNotFoundException(10L));

    mockMvc
        .perform(get(GET_URL, 10L).with(TestAuth.employee(77L)))
        .andExpect(status().isNotFound())
        .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
        .andExpect(jsonPath("$.status").value(404))
        .andExpect(jsonPath("$.detail").value("신청을 찾을 수 없습니다. id=10"));
  }

  @Test
  void conflictWithoutCode_hasNoCodeProperty() throws Exception {
    given(enrollmentService.apply(any(), any())).willThrow(new ConflictException("x"));

    mockMvc
        .perform(post(URL, 5L).with(TestAuth.employee(77L)))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").doesNotExist());
  }

  @Test
  void getMyEnrollments_noToken_401() throws Exception {
    mockMvc
        .perform(get(MY_URL))
        .andExpect(status().isUnauthorized())
        .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON));

    verifyNoInteractions(myEnrollmentQueryService);
  }

  @Test
  void getMyEnrollments_passesTokenEmployeeIdAndStatus() throws Exception {
    given(myEnrollmentQueryService.find(any(), any())).willReturn(List.of());

    mockMvc
        .perform(get(MY_URL).param("status", "WAITING").with(TestAuth.employee(77L)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$").isArray())
        .andExpect(jsonPath("$").isEmpty());

    ArgumentCaptor<Long> employeeId = ArgumentCaptor.forClass(Long.class);
    ArgumentCaptor<EnrollmentStatus> statusCaptor = ArgumentCaptor.forClass(EnrollmentStatus.class);
    verify(myEnrollmentQueryService).find(employeeId.capture(), statusCaptor.capture());
    assertThat(employeeId.getValue()).isEqualTo(77L);
    assertThat(statusCaptor.getValue()).isEqualTo(EnrollmentStatus.WAITING);
  }

  @Test
  void getMyEnrollments_noStatus_passesNull() throws Exception {
    given(myEnrollmentQueryService.find(any(), any())).willReturn(List.of());

    mockMvc.perform(get(MY_URL).with(TestAuth.employee(77L))).andExpect(status().isOk());

    verify(myEnrollmentQueryService).find(77L, null);
  }

  @Test
  void getMyEnrollments_invalidStatus_400() throws Exception {
    mockMvc
        .perform(get(MY_URL).param("status", "WRONG").with(TestAuth.employee(77L)))
        .andExpect(status().isBadRequest())
        .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON));

    verifyNoInteractions(myEnrollmentQueryService);
  }

  @Test
  void getMyEnrollments_returnsJsonFields() throws Exception {
    given(myEnrollmentQueryService.find(77L, null))
        .willReturn(
            List.of(
                new MyEnrollmentResponse(
                    31L,
                    7L,
                    3L,
                    "React 입문",
                    LocalDate.of(2026, 12, 17),
                    "본사 5층",
                    SessionStatus.RECRUITING,
                    EnrollmentStatus.CONFIRMED,
                    null,
                    LocalDateTime.of(2026, 11, 12, 9, 0),
                    true)));

    mockMvc
        .perform(get(MY_URL).with(TestAuth.employee(77L)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].enrollmentId").value(31))
        .andExpect(jsonPath("$[0].sessionId").value(7))
        .andExpect(jsonPath("$[0].courseId").value(3))
        .andExpect(jsonPath("$[0].courseTitle").value("React 입문"))
        .andExpect(jsonPath("$[0].startDate").value("2026-12-17"))
        .andExpect(jsonPath("$[0].place").value("본사 5층"))
        .andExpect(jsonPath("$[0].sessionStatus").value("RECRUITING"))
        .andExpect(jsonPath("$[0].status").value("CONFIRMED"))
        .andExpect(jsonPath("$[0].waitingNumber").value(org.hamcrest.Matchers.nullValue()))
        .andExpect(jsonPath("$[0].appliedAt").value("2026-11-12T09:00:00"))
        .andExpect(jsonPath("$[0].cancellable").value(true))
        .andExpect(jsonPath("$[0].employeeId").doesNotExist());
  }

  @Test
  void cancelEnrollment_returns200WithCancelledBody() throws Exception {
    given(enrollmentService.cancel(10L, 77L))
        .willReturn(
            new EnrollmentResponse(
                10L,
                5L,
                77L,
                EnrollmentStatus.CANCELLED,
                LocalDateTime.of(2026, 11, 12, 9, 0),
                null));

    mockMvc
        .perform(post(CANCEL_URL, 10L).with(TestAuth.employee(77L)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.id").value(10))
        .andExpect(jsonPath("$.status").value("CANCELLED"))
        .andExpect(jsonPath("$.waitingNumber").value(org.hamcrest.Matchers.nullValue()));

    ArgumentCaptor<Long> enrollmentId = ArgumentCaptor.forClass(Long.class);
    ArgumentCaptor<Long> employeeId = ArgumentCaptor.forClass(Long.class);
    verify(enrollmentService).cancel(enrollmentId.capture(), employeeId.capture());
    assertThat(enrollmentId.getValue()).isEqualTo(10L);
    assertThat(employeeId.getValue()).isEqualTo(77L);
  }

  @Test
  void cancelEnrollment_notFound_returns404ProblemDetail() throws Exception {
    given(enrollmentService.cancel(any(), any())).willThrow(new EnrollmentNotFoundException(10L));

    mockMvc
        .perform(post(CANCEL_URL, 10L).with(TestAuth.employee(77L)))
        .andExpect(status().isNotFound())
        .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
        .andExpect(jsonPath("$.status").value(404));
  }

  @Test
  void cancelEnrollment_notCancellable_returns409WithCode() throws Exception {
    given(enrollmentService.cancel(any(), any()))
        .willThrow(EnrollmentErrorCode.notCancellable(10L));

    mockMvc
        .perform(post(CANCEL_URL, 10L).with(TestAuth.employee(77L)))
        .andExpect(status().isConflict())
        .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
        .andExpect(jsonPath("$.code").value("NOT_CANCELLABLE"));
  }

  @Test
  void cancelEnrollment_periodOver_returns409WithCode() throws Exception {
    given(enrollmentService.cancel(any(), any()))
        .willThrow(EnrollmentErrorCode.cancelPeriodOver(10L));

    mockMvc
        .perform(post(CANCEL_URL, 10L).with(TestAuth.employee(77L)))
        .andExpect(status().isConflict())
        .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
        .andExpect(jsonPath("$.code").value("CANCEL_PERIOD_OVER"));
  }
}
