package com.example.eduhub.facade;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.eduhub.course.SessionNotFoundException;
import com.example.eduhub.course.SessionRequest;
import com.example.eduhub.course.SessionResponse;
import com.example.eduhub.course.SessionStatus;
import com.example.eduhub.support.TestAuth;
import com.example.eduhub.support.WebMvcSecurityTestConfig;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/** 회차 수정 API(D-37)의 요청 바인딩·검증, 상태 코드, 오류 응답(ProblemDetail, code)을 확인한다. facade는 목으로 대신한다. */
@Import(WebMvcSecurityTestConfig.class)
@WebMvcTest(SessionAdminController.class)
@ActiveProfiles("test")
class SessionAdminControllerTest {

  private static final MediaType PROBLEM_JSON = MediaType.APPLICATION_PROBLEM_JSON;
  private static final String BODY =
      "{\"startDate\":\"2026-12-01\",\"place\":\"본사\",\"capacity\":20}";

  @Autowired private MockMvc mockMvc;
  @MockitoBean private SessionAdminFacade sessionAdminFacade;

  @Test
  void updateSession_returns200() throws Exception {
    given(sessionAdminFacade.updateSession(eq(10L), any()))
        .willReturn(
            new SessionResponse(
                10L, LocalDate.of(2026, 12, 1), "본사", 20, 20, SessionStatus.RECRUITING));

    mockMvc
        .perform(
            put("/api/v1/admin/sessions/10")
                .with(TestAuth.admin(1L))
                .contentType(MediaType.APPLICATION_JSON)
                .content(BODY))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.id").value(10))
        .andExpect(jsonPath("$.capacity").value(20));

    verify(sessionAdminFacade)
        .updateSession(10L, new SessionRequest(LocalDate.of(2026, 12, 1), "본사", 20));
  }

  @Test
  void updateSession_notFound_returns404() throws Exception {
    given(sessionAdminFacade.updateSession(eq(9L), any()))
        .willThrow(new SessionNotFoundException(9L));

    mockMvc
        .perform(
            put("/api/v1/admin/sessions/9")
                .with(TestAuth.admin(1L))
                .contentType(MediaType.APPLICATION_JSON)
                .content(BODY))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.detail").value(containsString("id=9")));
  }

  @Test
  void updateSession_invalidBody_returns400() throws Exception {
    mockMvc
        .perform(
            put("/api/v1/admin/sessions/10")
                .with(TestAuth.admin(1L))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"startDate\":\"2026-12-01\",\"place\":\"본사\",\"capacity\":0}"))
        .andExpect(status().isBadRequest())
        .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON));

    verifyNoInteractions(sessionAdminFacade);
  }

  @Test
  void updateSession_capacity501_returns400() throws Exception {
    mockMvc
        .perform(
            put("/api/v1/admin/sessions/10")
                .with(TestAuth.admin(1L))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"startDate\":\"2026-12-01\",\"place\":\"본사\",\"capacity\":501}"))
        .andExpect(status().isBadRequest())
        .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON));

    verifyNoInteractions(sessionAdminFacade);
  }

  @Test
  void updateSession_capacity500_returns200() throws Exception {
    given(sessionAdminFacade.updateSession(eq(10L), any()))
        .willReturn(
            new SessionResponse(
                10L, LocalDate.of(2026, 12, 1), "본사", 500, 500, SessionStatus.RECRUITING));

    mockMvc
        .perform(
            put("/api/v1/admin/sessions/10")
                .with(TestAuth.admin(1L))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"startDate\":\"2026-12-01\",\"place\":\"본사\",\"capacity\":500}"))
        .andExpect(status().isOk());
  }

  @Test
  void updateSession_capacityTooSmall_returns409WithCode() throws Exception {
    given(sessionAdminFacade.updateSession(eq(10L), any()))
        .willThrow(FacadeErrorCode.capacityTooSmall(10L, 3, 3, 4));

    mockMvc
        .perform(
            put("/api/v1/admin/sessions/10")
                .with(TestAuth.admin(1L))
                .contentType(MediaType.APPLICATION_JSON)
                .content(BODY))
        .andExpect(status().isConflict())
        .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
        .andExpect(jsonPath("$.code").value("CAPACITY_TOO_SMALL"))
        .andExpect(jsonPath("$.detail").value(containsString("id=10")));
  }

  @Test
  void updateSession_returnsRemainingSeatsFromFacade() throws Exception {
    given(sessionAdminFacade.updateSession(eq(10L), any()))
        .willReturn(
            new SessionResponse(
                10L, LocalDate.of(2026, 12, 1), "본사", 20, 3, SessionStatus.RECRUITING));

    mockMvc
        .perform(
            put("/api/v1/admin/sessions/10")
                .with(TestAuth.admin(1L))
                .contentType(MediaType.APPLICATION_JSON)
                .content(BODY))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.capacity").value(20))
        .andExpect(jsonPath("$.remainingSeats").value(3));
  }
}
